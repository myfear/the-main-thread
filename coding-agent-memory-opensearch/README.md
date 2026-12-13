# Persistent memory for coding agents

Save a project decision in OpenSearch and retrieve it in a fresh coding-agent session. The Java service runs BM25 keyword search and k-NN vector search over the same notes. The IBM Bob Shell integration consists of four JBang hooks.

Companion to [Build Persistent Memory for Coding Agents with Java and OpenSearch](https://www.the-main-thread.com/p/persistent-memory-coding-agents-java-opensearch).

## Start the local service

Use Java 25, JBang, and Podman on macOS or Linux. On macOS, start your Podman machine first. For the live agent demo, install [IBM Bob Shell](https://bob.ibm.com/docs/shell/getting-started/install-and-setup) and obtain a Bob Inference API key. The local search demonstration runs without a Bob account.

From the companion directory, start OpenSearch 3.10.1. The security plugin is disabled for this local lab. Keep both services bound to loopback.

```bash
podman run --rm --detach --name coding-agent-memory-search \
  --publish 127.0.0.1:9287:9200 \
  --env discovery.type=single-node \
  --env DISABLE_INSTALL_DEMO_CONFIG=true \
  --env DISABLE_SECURITY_PLUGIN=true \
  --env 'OPENSEARCH_JAVA_OPTS=-Xms512m -Xmx512m' \
  docker.io/opensearchproject/opensearch:3.10.1

curl -fsS 'http://127.0.0.1:9287/_cluster/health?wait_for_status=yellow&timeout=30s'
./mvnw package
java --enable-native-access=ALL-UNNAMED -jar target/quarkus-app/quarkus-run.jar
```

If the first health check fails while the container starts, repeat it. The Java service initializes the index and search pipeline, then listens on port 8187. Its in-process MiniLM model creates embeddings on the CPU.

## Run the demo

Open a second terminal in the companion directory.

```bash
jbang --quiet scripts/Demo.java local
jbang --quiet scripts/CheckGovernance.java
```

The first command captures a synthetic note, checks exact and paraphrased search, and verifies deletion after a late capture retry. The second uses the demo's default service and index to check redaction, deduplication, scope, expiry, and the deletion marker.

For the two-session Bob demo, review the commands in `.bob/settings.json` and the hook source in `.bob/hooks/`. Set `BOB_API_KEY` through your local secret manager or enter it at a hidden prompt in Bash.

```bash
read -r -s -p 'Bob Inference API key: ' BOB_API_KEY
printf '\n'
export BOB_API_KEY
jbang --quiet scripts/Demo.java bob
unset BOB_API_KEY
```

The driver copies the hook files into a temporary directory, warms JBang, and launches two fresh `bob run` processes with tool groups disabled. If Bob reports an authentication or license error, follow IBM's [non-interactive setup instructions](https://bob.ibm.com/docs/shell/getting-started/start-bobshell-non-interactive). Keep credentials in the environment. Only use synthetic project decisions for the demo.

## Call the memory service from another agent

- `POST /memory/capture` takes JSON with `sessionId`, `stage`, and `text`. Send the developer's prompt as `mark` when its first line uses `DECISION <id> | <fact>`. Use `DECISION <id> STARTUP | <fact>` to allow session-start recall. IDs use 3–48 lowercase ASCII letters, digits, or hyphens and start with a letter. On compaction or completion, send the agent's text as `compact` or `stop`. The service only saves a line that matches the mark for that session after redaction.
- `POST /memory/recall` takes `mode` and `query`. Use `hybrid` for normal search and `bm25` or `knn` to inspect a branch. Use `startup` with an empty query to search notes marked for startup. Responses include up to three notes with their IDs, text, and expiry.
- `DELETE /memory/<id>` replaces the note and embedding with a deletion marker. Use a new ID for a new decision.

One service instance represents one team and project. Set `MEMORY_TEAM`, `MEMORY_PROJECT`, and `MEMORY_RETENTION` before starting it to change the defaults of `demo-team`, `checkout`, and seven days. Search excludes expired notes. For physical removal in this lab, use the forget operation or dispose of the container. The local service trusts the local caller, so a shared deployment needs caller authentication and server-side authorization for each scope.

## Stop the lab

Stop the Java service with Ctrl+C and run `podman stop coding-agent-memory-search`. The `--rm` option removes the demo container and its local index when it stops.
