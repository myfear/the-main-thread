package dev.example;

import java.util.concurrent.atomic.AtomicInteger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.quarkus.qute.CheckedTemplate;
import io.quarkus.qute.TemplateInstance;

@Path("/orders/42")
@ApplicationScoped
@Produces(MediaType.TEXT_HTML)
public class OrderResource {
    private final AtomicInteger quantity = new AtomicInteger(2);

    @CheckedTemplate
    static class Templates {
        static native TemplateInstance edit(int quantity, boolean saved);
    }

    @GET
    public TemplateInstance edit() {
        return Templates.edit(quantity.get(), false);
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public TemplateInstance save(@FormParam("quantity") String submitted) {
        int value;
        try {
            value = Integer.parseInt(submitted);
        } catch (NumberFormatException e) {
            throw new BadRequestException("Enter a whole quantity from 1 to 99.");
        }
        if (value < 1 || value > 99) {
            throw new BadRequestException("Enter a whole quantity from 1 to 99.");
        }
        quantity.set(value);
        return Templates.edit(value, true);
    }
}
