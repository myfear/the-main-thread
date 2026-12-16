package com.themainthread.measure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExperimentTest {
    @Test
    void dispatchRotatesEachServerThroughAllThreePositions() {
        var plan = Experiment.Plan.dispatch(17300);
        assertEquals(3, plan.rounds());
        assertEquals(3, plan.profiledRounds());
        assertEquals(692000, plan.rate() * plan.seconds());
        assertEquals(30, plan.warmup());
        assertEquals(List.of("quarkus-indexed", "quarkus-indexed-loop", "spring-indexed"), plan.order(1));
        assertEquals(List.of("quarkus-indexed-loop", "spring-indexed", "quarkus-indexed"), plan.order(2));
        assertEquals(List.of("spring-indexed", "quarkus-indexed", "quarkus-indexed-loop"), plan.order(3));
    }

    @Test
    void everyThreadAndWebStackCaseRunsInEachPositionOnce() {
        for (var plan : List.of(Experiment.Plan.virtual(17300), Experiment.Plan.reactive(17300))) {
            assertEquals(plan.cases().size(), plan.rounds());
            assertEquals(plan.rounds(), plan.profiledRounds());
            assertEquals(20, plan.warmup());
            assertEquals(519000, plan.seconds() * plan.rate());
            for (int position = 0; position < plan.cases().size(); position++) {
                var seen = new HashSet<String>();
                for (int round = 1; round <= plan.rounds(); round++) {
                    seen.add(plan.order(round).get(position));
                }
                assertEquals(new HashSet<>(plan.cases()), seen);
            }
        }
    }

    @Test
    void rejectsWrongOrMixedSpringWebStacks(@TempDir Path temp) throws IOException {
        var app = temp.resolve("test.jar");
        try (var jar = new JarOutputStream(java.nio.file.Files.newOutputStream(app))) {
            jar.putNextEntry(new JarEntry("BOOT-INF/lib/spring-webflux-7.jar"));
        }
        Experiment.checkSpring(app, true);
        assertThrows(IOException.class, () -> Experiment.checkSpring(app, false));
        try (var jar = new JarOutputStream(java.nio.file.Files.newOutputStream(app))) {
            jar.putNextEntry(new JarEntry("BOOT-INF/lib/spring-webmvc-7.jar"));
            jar.putNextEntry(new JarEntry("BOOT-INF/lib/spring-webflux-7.jar"));
        }
        assertThrows(IOException.class, () -> Experiment.checkSpring(app, true));
        assertThrows(IOException.class, () -> Experiment.checkSpring(app, false));
    }

    @Test
    void rejectsRatesOutsideThePilotRange() {
        assertThrows(IllegalArgumentException.class, () -> Experiment.Plan.dispatch(0));
        assertThrows(IllegalArgumentException.class, () -> Experiment.Plan.dispatch(20001));
        assertThrows(IllegalArgumentException.class, () -> Experiment.Plan.virtual(99));
        assertThrows(IllegalArgumentException.class, () -> Experiment.Plan.reactive(20001));
    }

    @Test
    void rejectsMissingBuildBeforeStartingTheFirstServer(@TempDir Path empty) {
        assertThrows(IOException.class, () -> Experiment.checkResource(empty.resolve("quarkus-run.jar"), true));
    }
}
