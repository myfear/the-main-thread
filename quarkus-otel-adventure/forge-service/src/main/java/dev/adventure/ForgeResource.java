package dev.adventure;

import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.instrumentation.annotations.WithSpan;

@Path("/forge")
public class ForgeResource {

    @POST
    @Produces(MediaType.TEXT_PLAIN)
    public String craftSword() throws InterruptedException {
        workTheBellows();
        Thread.sleep(250);
        Span.current().addEvent("Sword is quenched.");
        return "Legendary Sword forged!";
    }

    @WithSpan("heating-the-metal")
    void workTheBellows() throws InterruptedException {
        Span.current().setAttribute("forge.temperature", "1315°C");
        Thread.sleep(150);
    }
}
