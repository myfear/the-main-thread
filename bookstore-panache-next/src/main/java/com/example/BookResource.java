package com.example;

import java.util.List;

import io.smallrye.common.annotation.NonBlocking;
import io.smallrye.mutiny.Uni;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/books")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@NonBlocking
@Transactional
public class BookResource {

    private final Book.Repo repo;

    public BookResource(Book.Repo repo) {
        this.repo = repo;
    }

    @GET
    public Uni<List<Book>> list() {
        return repo.listAll();
    }

    @GET
    @Path("/since/{year}")
    public Uni<List<Book>> since(@PathParam("year") int year) {
        return repo.findPublishedSince(year);
    }

    @POST
    public Uni<Response> create(Book book) {
        return repo.insert(book)
                .map(ignored -> Response.status(Response.Status.CREATED).entity(book).build());
    }

    @PUT
    @Path("/{id}")
    public Uni<Book> update(@PathParam("id") Long id, Book patch) {
        return repo.findById(id)
                .onItem().ifNull().failWith(NotFoundException::new)
                .invoke(book -> {
                    book.title = patch.title;
                    book.year = patch.year;
                })
                .call(repo::update);
    }

    @DELETE
    @Path("/older-than/{year}")
    public Uni<Integer> cleanup(@PathParam("year") int year) {
        return repo.deleteOlderThan(year);
    }
}
