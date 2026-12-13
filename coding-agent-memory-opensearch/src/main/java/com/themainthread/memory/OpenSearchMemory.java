package com.themainthread.memory;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.util.Timeout;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.opensearch.client.opensearch._types.OpType;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch._types.mapping.DynamicMapping;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.search_pipeline.ScoreRankerCombinationTechnique;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5Transport;
import org.opensearch.client.transport.httpclient5.ApacheHttpClient5TransportBuilder;
import org.opensearch.client.transport.httpclient5.ResponseException;

import dev.langchain4j.model.embedding.onnx.allminilml6v2q.AllMiniLmL6V2QuantizedEmbeddingModel;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;

@Startup
@ApplicationScoped
class OpenSearchMemory {

    private static final String RANK_PIPELINE = "coding-agent-memory-rrf-v1";

    private final MemoryConfig config;
    private final AllMiniLmL6V2QuantizedEmbeddingModel embeddings;
    private final ApacheHttpClient5Transport transport;
    private final OpenSearchClient client;

    OpenSearchMemory(MemoryConfig config) {
        this.config = config;
        if (config.retention().isZero() || config.retention().isNegative()) {
            throw new IllegalArgumentException("Memory retention must be positive");
        }
        embeddings = new AllMiniLmL6V2QuantizedEmbeddingModel();
        transport = ApacheHttpClient5TransportBuilder.builder(HttpHost.create(config.opensearchUrl()))
                .setRequestConfigCallback(request -> request.setConnectionRequestTimeout(Timeout.ofSeconds(1))
                        .setResponseTimeout(Timeout.ofSeconds(4)))
                .build();
        client = new OpenSearchClient(transport);
        try {
            initialize();
        } catch (IOException | RuntimeException e) {
            try {
                transport.close();
            } catch (IOException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw new IllegalStateException("Start OpenSearch and confirm its endpoint before starting memory", e);
        }
    }

    private void initialize() throws IOException {
        client.searchPipeline().put(r -> r.id(RANK_PIPELINE)
                .phaseResultsProcessors(p -> p.scoreRankerProcessor(s -> s.combination(
                        c -> c.technique(ScoreRankerCombinationTechnique.Rrf)))));
        if (client.indices().exists(r -> r.index(config.index())).value()) {
            return;
        }
        try {
            client.indices().create(r -> r.index(config.index())
                    .settings(s -> s.knn(true).numberOfShards(1).numberOfReplicas(0))
                    .mappings(m -> m.dynamic(DynamicMapping.Strict)
                            .properties("id", p -> p.keyword(k -> k))
                            .properties("team", p -> p.keyword(k -> k))
                            .properties("project", p -> p.keyword(k -> k))
                            .properties("text", p -> p.text(t -> t.index(false)))
                            .properties("searchText", p -> p.text(t -> t))
                            .properties("startup", p -> p.boolean_(b -> b))
                            .properties("expiresAt", p -> p.date(d -> d))
                            .properties("forgotten", p -> p.boolean_(b -> b))
                            .properties("embedding", p -> p.knnVector(v -> v.dimension(384)
                                    .method(a -> a.name("hnsw").engine("lucene").spaceType("cosinesimil"))))));
        } catch (OpenSearchException e) {
            if (!"resource_already_exists_exception".equals(e.error().type())) {
                throw e;
            }
        }
    }

    boolean save(Decision decision, Instant now, Duration retention) throws IOException {
        var document = Map.of(
                "id", decision.id(),
                "team", config.team(),
                "project", config.project(),
                "text", decision.text(),
                "searchText", decision.id() + " " + decision.text(),
                "startup", decision.startup(),
                "expiresAt", now.plus(retention).toString(),
                "forgotten", false,
                "embedding", embeddings.embed(decision.text()).content().vector());
        try {
            client.index(r -> r.index(config.index()).id(storageId(decision.id()))
                    .opType(OpType.Create).refresh(Refresh.WaitFor).document(document));
            return true;
        } catch (OpenSearchException e) {
            if (e.status() == 409) {
                return false;
            }
            throw e;
        } catch (ResponseException e) {
            if (e.status() == 409) {
                return false;
            }
            throw e;
        }
    }

    List<HitNote> search(String mode, String query, boolean startup, Instant now) throws IOException {
        Query scope = Query.of(q -> q.bool(b -> {
            b.filter(term("team", FieldValue.of(config.team())), term("project", FieldValue.of(config.project())),
                    term("forgotten", FieldValue.of(false)),
                    Query.of(r -> r.range(d -> d.field("expiresAt").gt(JsonData.of(now.toString())))));
            if (startup) {
                b.filter(term("startup", FieldValue.of(true)));
            }
            return b;
        }));
        Query lexical = Query.of(q -> q.match(m -> m.field("searchText").query(FieldValue.of(query))));
        SearchRequest.Builder request = new SearchRequest.Builder().index(config.index()).size(3)
                .allowPartialSearchResults(false)
                .source(s -> s.filter(f -> f.includes("id", "text", "expiresAt")));
        switch (mode) {
            case "bm25" -> request.query(q -> q.bool(b -> b.must(lexical).filter(scope)));
            case "knn" -> request.query(knn(query, scope));
            default -> request.searchPipeline(RANK_PIPELINE)
                    .query(q -> q.hybrid(h -> h.queries(lexical, knn(query, null)).filter(scope)));
        }
        var result = client.search(request.build(), HitNote.class);
        if (result.timedOut() || result.shards().failed() > 0) {
            throw new IOException("Incomplete search");
        }
        return result.hits().hits().stream().map(hit -> hit.source()).toList();
    }

    private Query knn(String text, Query filter) {
        float[] vector = embeddings.embed(text).content().vector();
        var values = new ArrayList<Float>(vector.length);
        for (float component : vector) {
            values.add(component);
        }
        return Query.of(q -> q.knn(k -> k.field("embedding").vector(values).k(8).filter(filter)));
    }

    private static Query term(String field, FieldValue value) {
        return Query.of(q -> q.term(t -> t.field(field).value(value)));
    }

    void forget(String id) throws IOException {
        // Replace the stored text and vector. The ID stays occupied so a late create cannot revive it.
        client.index(r -> r.index(config.index()).id(storageId(id)).refresh(Refresh.WaitFor)
                .document(Map.of("id", id, "team", config.team(), "project", config.project(), "forgotten", true)));
    }

    private String storageId(String id) {
        return Decision.digest(config.team() + "\n" + config.project() + "\n" + id);
    }

    @PreDestroy
    void close() throws IOException {
        transport.close();
    }

    public record HitNote(String id, String text, String expiresAt) {
    }
}
