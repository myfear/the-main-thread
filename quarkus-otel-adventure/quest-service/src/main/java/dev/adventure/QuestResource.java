package dev.adventure;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.jboss.logging.Logger;

@Path("/quests")
public class QuestResource {

    private static final Logger LOG = Logger.getLogger(QuestResource.class);

    private final ForgeClient forgeClient;

    public QuestResource(@RestClient ForgeClient forgeClient) {
        this.forgeClient = forgeClient;
    }

    @GET
    @Path("/start")
    @Produces(MediaType.TEXT_PLAIN)
    public String startQuest() {
        LOG.info("Quest starting! We need a sword.");
        String result = forgeClient.craftSword();
        LOG.infof("Quest update: %s", result);
        return "Quest Started! Acquired: " + result;
    }
}
