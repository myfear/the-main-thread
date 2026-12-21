package com.example;

import java.util.List;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.Uni;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.NotFoundException;

@ApplicationScoped
public class AuthorMixedModeService {

    private final Author.Repo repo;
    private final Author.ReadRepo readRepo;

    public AuthorMixedModeService(Author.Repo repo, Author.ReadRepo readRepo) {
        this.repo = repo;
        this.readRepo = readRepo;
    }

    @Transactional
    public Author createAuthor(String name, String country) {
        Author author = new Author();
        author.name = name;
        author.country = country;
        repo.persist(author);
        return author;
    }

    @Transactional
    public void renameAuthor(Long id, String newName) {
        Author author = repo.findById(id);
        if (author == null) {
            throw new NotFoundException();
        }
        author.name = newName;
    }

    @Transactional
    public void bulkImport(List<Author> authors) {
        authors.forEach(author -> author.record().insert());
    }

    @Transactional
    public void bulkUpdateCountry(List<Author> authors, String country) {
        authors.forEach(author -> {
            author.country = country;
            author.record().update();
        });
    }

    @Transactional
    public Uni<Author> createAuthorReactive(String name, String country) {
        Author author = new Author();
        author.name = name;
        author.country = country;
        return author.managedReactive().persist().replaceWith(author);
    }

    @Transactional
    public Uni<Void> renameAuthorReactive(Long id, String newName) {
        return repo.managedReactive().findById(id)
                .onItem().ifNull().failWith(NotFoundException::new)
                .invoke(author -> author.name = newName)
                .replaceWithVoid();
    }

    @Transactional
    public Uni<List<Author>> getCatalogByCountry(String country) {
        return readRepo.catalog(country);
    }

    @Transactional
    public Uni<Void> bulkImportReactive(List<Author> authors) {
        return Multi.createFrom().iterable(authors)
                .onItem().call(author -> author.recordReactive().insert())
                .collect().asList().replaceWithVoid();
    }
}
