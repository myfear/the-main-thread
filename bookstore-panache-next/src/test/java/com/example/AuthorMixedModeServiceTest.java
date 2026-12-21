package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.vertx.RunOnVertxContext;
import io.quarkus.test.vertx.UniAsserter;
import jakarta.inject.Inject;

@QuarkusTest
class AuthorMixedModeServiceTest {

    @Inject
    AuthorMixedModeService service;

    @Inject
    AuthorService promotions;

    @Test
    void importAndUpdateWithRecordAccess() {
        var author = author("Ursula Le Guin", "United States");
        service.bulkImport(List.of(author));
        service.bulkUpdateCountry(List.of(author), "USA");
        service.renameAuthor(author.id, "Ursula K. Le Guin");
        var saved = Author_.managed().findById(author.id);
        assertEquals("USA", saved.country);
        assertEquals("Ursula K. Le Guin", saved.name);
    }

    @Test
    void generatedRepositoryTracksChanges() {
        var author = service.createAuthor("Diana Wynne Jones", "UK");
        assertEquals(1, promotions.promoteBritishAuthors());
        promotions.transferAuthors("UK", "GB");
        var saved = Author_.repo().findById(author.id);
        assertEquals("GB", saved.country);
        assertEquals("Diana Wynne Jones (Featured)", saved.name);
    }

    @Test
    @RunOnVertxContext
    void catalogReadsCommittedManagedAndRecordWrites(UniAsserter asserter) {
        asserter.execute(() -> service.createAuthorReactive("Herbert", "US")
                .chain(author -> service.renameAuthorReactive(author.id, "Frank Herbert")));
        asserter.execute(() -> service.bulkImportReactive(List.of(
                author("Octavia E. Butler", "US"), author("Isaac Asimov", "US"))));
        asserter.assertThat(() -> service.getCatalogByCountry("US"), authors ->
                assertEquals(List.of("Frank Herbert", "Isaac Asimov", "Octavia E. Butler"),
                        authors.stream().map(author -> author.name).toList()));
    }

    private static Author author(String name, String country) {
        Author author = new Author();
        author.name = name;
        author.country = country;
        return author;
    }
}
