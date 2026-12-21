package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;
import io.smallrye.mutiny.Uni;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@QuarkusTest
class BookRepositoryTest {

    @Inject
    Book.Repo repo;

    @Test
    @RunOnVertxContext
    void shouldInsertAndFindBook(UniAsserter asserter) {
        var book = new Book();
        book.title = "Kindred";
        book.year = 1979;

        asserter.assertThat(() -> insertAndFind(book), books -> {
            assertNotNull(book.id);
            assertEquals(1, books.size());
            assertEquals(book.id, books.getFirst().id);
            assertEquals(1979, books.getFirst().year);
        });
    }

    @Transactional
    Uni<List<Book>> insertAndFind(Book book) {
        return repo.insert(book)
                .chain(() -> repo.findByTitle(book.title))
                .call(() -> repo.delete(book));
    }
}
