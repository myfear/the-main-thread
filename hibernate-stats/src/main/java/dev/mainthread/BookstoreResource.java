package dev.mainthread;

import java.util.List;
import java.util.Map;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;

import io.quarkus.arc.profile.IfBuildProfile;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/bookstore")
@ApplicationScoped
@IfBuildProfile(anyOf = { "dev", "test" })
@Produces(MediaType.APPLICATION_JSON)
public class BookstoreResource {

    public record BookCount(String author, int bookCount) {
    }

    private final EntityManager em;
    private final SessionFactory factory;

    public BookstoreResource(EntityManager em, SessionFactory factory) {
        this.em = em;
        this.factory = factory;
    }

    @GET
    @Path("/authors-with-books-n1")
    @Transactional
    public List<BookCount> authorsWithBooksN1() {
        return bookCounts("FROM Author a");
    }

    @GET
    @Path("/authors-with-books")
    @Transactional
    public List<BookCount> authorsWithBooks() {
        return bookCounts("SELECT a FROM Author a LEFT JOIN FETCH a.books");
    }

    private List<BookCount> bookCounts(String hql) {
        List<Author> authors = em.createQuery(hql, Author.class).getResultList();
        return authors.stream()
                .map(a -> new BookCount(a.name, a.books.size()))
                .toList();
    }

    @GET
    @Path("/stats")
    public Map<String, Object> statsEndpoint() {
        Statistics s = factory.getStatistics();
        String slowest = s.getQueryExecutionMaxTimeQueryString();
        return Map.of(
                "queriesExecuted", s.getQueryExecutionCount(),
                "entitiesLoaded", s.getEntityLoadCount(),
                "collectionsFetched", s.getCollectionFetchCount(),
                "preparedStatements", s.getPrepareStatementCount(),
                "slowestQuery", slowest == null ? "none recorded" : slowest,
                "slowestQueryMs", s.getQueryExecutionMaxTime());
    }

    @POST
    @Path("/stats/reset")
    public void resetStats() {
        factory.getStatistics().clear();
    }
}
