package com.example.api;

import java.util.Locale;

import com.example.service.AnalysisService;
import com.example.service.AnalysisService.Result;
import com.example.service.EmbeddingService;

import io.quarkus.qute.Location;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateInstance;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/")
@Produces(MediaType.TEXT_HTML)
public class IndexResource {
    private final Template index;
    private final AnalysisService service;

    public IndexResource(@Location("index") Template index, AnalysisService service) {
        this.index = index;
        this.service = service;
    }

    @GET
    public TemplateInstance get() {
        return page("", null, null);
    }

    @POST
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public TemplateInstance analyze(@FormParam("text") String text) {
        try {
            return page(text, service.analyze(text), null);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return page(text, null, e.getMessage());
        }
    }

    private TemplateInstance page(String text, Result result, String error) {
        var page = index.data("text", text == null ? "" : text).data("result", result).data("error", error)
                .data("ocean", EmbeddingService.OCEAN).data("technology", EmbeddingService.TECHNOLOGY);
        if (result != null) {
            page.data("mean", format(result.stats().meanLength()))
                    .data("spread", format(result.stats().burstiness()))
                    .data("diversity", format(result.stats().lexicalDiversity()))
                    .data("gap", format(result.referenceGap()));
        }
        return page;
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
