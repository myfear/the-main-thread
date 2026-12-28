package org.acme;

import java.util.List;

import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import io.quarkus.panache.common.Sort;

@Path("/people")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class PersonResource {
    public record NewPerson(String name, String email) {
    }

    @POST
    @Transactional
    public Response create(NewPerson input) {
        Person person = new Person();
        person.name = input.name();
        person.email = input.email();
        person.persistAndFlush();
        return Response.status(Response.Status.CREATED).entity(person).build();
    }

    @GET
    public List<Person> list() {
        return Person.listAll(Sort.by("id"));
    }
}
