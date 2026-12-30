package org.acme;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import org.jboss.logging.Logger;

import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;

@QuarkusMain
@ApplicationScoped
public class Workflow implements QuarkusApplication {
    private static final Logger LOG = Logger.getLogger(Workflow.class);
    private final Publisher publisher;
    private final Repository repository;

    Workflow(Publisher publisher, Repository repository) {
        this.publisher = publisher;
        this.repository = repository;
    }

    @Produces
    @Singleton
    static Clock liveClock() {
        return Clock.systemUTC();
    }

    @Override
    public int run(String... args) {
        if (args.length != 2) {
            LOG.error("usage: workflow SCENARIO OUTPUT_DIR");
            return 2;
        }
        String source;
        try {
            source = Files.readString(Path.of(args[0]));
        } catch (IOException e) {
            LOG.errorf("cannot read UTF-8 scenario: %s (%s)", args[0], e.getMessage());
            return 2;
        }

        Path output = Path.of(args[1]);
        Document doc = Document.draft();
        StringBuilder trace = new StringBuilder();
        int step = 0;
        for (String line : source.lines().toList()) {
            step++;
            Action action;
            try {
                action = Action.parse(line);
            } catch (IllegalArgumentException e) {
                LOG.errorf("invalid action at line %d. %s", step, e.getMessage());
                return 2;
            }
            var next = doc.apply(action);
            if (next.isPresent() && action.kind() == Action.Kind.PUBLISH) {
                try {
                    publisher.saveNote(output.resolve("published.txt"), next.get().body());
                } catch (IOException e) {
                    return writeError(output.resolve("published.txt"), e);
                }
            }
            doc = next.orElse(doc);
            trace.append("%d %s %s %s %d %s\n".formatted(step, action.kind(),
                    next.isPresent() ? "OK" : "REJECTED", doc.status(), doc.revision(),
                    doc.approvedRevision() == null ? "-" : doc.approvedRevision()));
        }
        try {
            repository.replace(output.resolve("trace.txt"), trace.toString());
        } catch (IOException e) {
            return writeError(output.resolve("trace.txt"), e);
        }
        return 0;
    }

    private static int writeError(Path target, IOException error) {
        LOG.errorf("cannot save %s (%s)", target, error.getMessage());
        return 1;
    }
}
