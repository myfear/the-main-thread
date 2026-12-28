package dev.mainthread;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.mainthread.BookstoreResource.BookCount;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;

@QuarkusTest
class QueryCountTest {

    @Inject
    BookstoreResource bookstore;

    @Inject
    SessionFactory factory;

    private Statistics stats;

    @BeforeEach
    void reset() {
        stats = factory.getStatistics();
        assertThat(stats.isStatisticsEnabled()).isTrue();
        stats.clear();
    }

    @Test
    void lazyLoadingPreparesOneStatementPerAuthorAfterTheFirstSelect() {
        assertBooks(bookstore.authorsWithBooksN1());
        assertThat(stats.getQueryExecutionCount()).isEqualTo(1);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(3);
        assertThat(stats.getCollectionFetchCount()).isEqualTo(2);
    }

    @Test
    void joinFetchPreparesOneStatement() {
        assertBooks(bookstore.authorsWithBooks());
        assertThat(stats.getQueryExecutionCount()).isEqualTo(1);
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1);
        assertThat(stats.getCollectionFetchCount()).isZero();
    }

    private void assertBooks(List<BookCount> books) {
        assertThat(books).containsExactlyInAnyOrder(
                new BookCount("Ursula K. Le Guin", 2),
                new BookCount("Octavia Butler", 2));
    }
}
