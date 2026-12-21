package org.acme.logging;

import org.jboss.logging.Logger;
import org.jboss.logging.MDC;

import io.smallrye.mutiny.Uni;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/logging")
public class LoggingResource {
    private static final Logger LOG = Logger.getLogger(LoggingResource.class);

    @GET
    @Path("/test")
    @Produces(MediaType.TEXT_PLAIN)
    public Uni<String> testLogging() {
        LOG.debug("Starting the logging example");
        return Uni.createFrom().item(() -> {
            LOG.info("Logs generated");
            return MDC.get("requestId").toString();
        });
    }
}
