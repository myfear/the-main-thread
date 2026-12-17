package com.example.resource;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.example.entity.Content;
import com.example.json.Views;

import io.quarkus.panache.common.Sort;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Path("/api/content")
@Produces(MediaType.APPLICATION_JSON)
public class ContentResource {
    private static final TypeReference<List<Content>> FEED = new TypeReference<>() {
    };

    private final JsonMapper mapper;

    public ContentResource(JsonMapper mapper) {
        this.mapper = mapper;
    }

    @GET
    public String listContent(@QueryParam("role") String role) {
        List<Content> posts = Content.listAll(Sort.by("id"));
        return mapper.writerWithView(viewFor(role))
                .forType(FEED)
                .writeValueAsString(posts);
    }

    @GET
    @Path("/{id}")
    public Response getContent(@PathParam("id") Long id, @QueryParam("role") String role) {
        Content post = Content.findById(id);
        if (post == null) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(Map.of("error", "Content not found"))
                    .build();
        }
        String json = mapper.writerWithView(viewFor(role))
                .forType(Content.class)
                .writeValueAsString(post);
        return Response.ok(json).build();
    }

    // Local demo only. Any caller can choose any view.
    private static Class<?> viewFor(String role) {
        return switch (role == null ? "" : role.toLowerCase(Locale.ROOT)) {
            case "subscriber" -> Views.Subscriber.class;
            case "admin" -> Views.Admin.class;
            default -> Views.Public.class;
        };
    }
}
