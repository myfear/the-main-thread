package com.themainthread.jeveration;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import org.jboss.logging.Logger;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.NotFoundException;

@ApplicationScoped
class JobQueue {
    private static final Logger LOG = Logger.getLogger(JobQueue.class);
    private static final int FINISHED_LIMIT = 16;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("jeveration-job").factory());
    private final Map<UUID, Job> jobs = new HashMap<>();
    private final ArrayDeque<UUID> finished = new ArrayDeque<>();
    private final WorkerClient client;
    private final ResultArtifacts artifacts;
    private int outstanding;

    JobQueue(WorkerClient client, ResultArtifacts artifacts) {
        this.client = client;
        this.artifacts = artifacts;
    }

    synchronized JobView submit(JobRequest request) {
        // Reserve both slots here, even if the worker has not picked up the first request yet.
        if (outstanding == 2) {
            throw new RejectedExecutionException("Both job slots are occupied");
        }
        var job = new Job(UUID.randomUUID(), request.operation());
        executor.execute(() -> run(job, request));
        outstanding++;
        jobs.put(job.id, job);
        return job.view();
    }

    private void run(Job job, JobRequest request) {
        synchronized (this) {
            job.status = "running";
        }
        try {
            var reply = client.infer(request);
            var files = artifacts.inspect(job.id, job.operation, reply.png());
            synchronized (this) {
                job.files = files;
                job.worker = reply.worker();
                job.status = "succeeded";
                retain(job);
            }
        } catch (Exception failure) {
            if (failure instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            LOG.warnf(failure, "Job %s failed during %s", job.id, job.operation.path);
            synchronized (this) {
                job.error = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                job.status = "failed";
                retain(job);
            }
        }
    }

    // Called with this queue's monitor held so the terminal snapshot and its artifacts appear together.
    private void retain(Job job) {
        outstanding--;
        finished.addLast(job.id);
        if (finished.size() > FINISHED_LIMIT) {
            jobs.remove(finished.removeFirst());
        }
    }

    synchronized JobView status(UUID id) {
        return find(id).view();
    }

    synchronized ResultArtifacts.Artifact artifact(UUID id, String name) {
        return find(id).files.stream().filter(file -> file.info().name().equals(name)).findFirst()
                .orElseThrow(NotFoundException::new);
    }

    private Job find(UUID id) {
        var job = jobs.get(id);
        if (job == null) {
            throw new NotFoundException();
        }
        return job;
    }

    @PreDestroy
    void close() {
        executor.shutdownNow();
    }

    record JobView(UUID id, String operation, String status, WorkerClient.Identity worker,
            List<ResultArtifacts.Info> artifacts, String error) {
    }

    private static final class Job {
        final UUID id;
        final JobRequest.Operation operation;
        String status = "queued";
        WorkerClient.Identity worker;
        List<ResultArtifacts.Artifact> files = List.of();
        String error;

        Job(UUID id, JobRequest.Operation operation) {
            this.id = id;
            this.operation = operation;
        }

        JobView view() {
            return new JobView(id, operation.path, status, worker, files.stream().map(ResultArtifacts.Artifact::info).toList(), error);
        }
    }
}
