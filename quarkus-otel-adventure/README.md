# Quarkus OpenTelemetry Adventure

Follow a single request through two Quarkus services in [The Distributed Dragon Forge: A Hands-On OpenTelemetry Adventure with Quarkus](https://www.the-main-thread.com/p/quarkus-opentelemetry-microservices-tracing). Quest accepts `GET /quests/start` on port 8080. Its REST client calls `POST /forge` on port 8081. Both applications send spans to one local Jaeger instance.

## Prerequisites

- JDK 25 for this Quarkus 4.0.2.1 example. The [original Quarkus 3.23.3 project](https://github.com/myfear/ejq_substack_articles/tree/6bffdcc7f3fdd40cbd76f006a02c4f51c9fb035a/quarkus-otel-adventure) targets Java 21.
- Podman with a running engine and a Compose provider such as `podman-compose`.
- curl 7.71 or later and a browser.
- Free local ports 8080, 8081, 4317 and 16686.

## Build and test

Start each terminal in the directory containing this README. Use the root wrapper for both modules. It supplies Maven 3.9.16.

```shell
./mvnw -version
podman compose version
./mvnw verify
```

Check that Maven reports Java 25. The Forge test calls its HTTP endpoint. The Quest test starts a local HTTP stub on a random port and checks that the REST client passes the incoming trace ID to `POST /forge`. Neither test requires a separate Forge process or Jaeger.

## Run the services

In the first terminal, start Jaeger 2.23.0. Wait for the query API to return a JSON object with a `services` list.

```shell
podman compose -f docker-compose.yml up -d
curl -fsS --retry 10 --retry-all-errors --retry-delay 1 http://localhost:16686/api/v3/services
```

In the second terminal, start Forge. Wait for the startup message on port 8081.

```shell
./mvnw -f forge-service/pom.xml quarkus:dev -Ddebug=false
```

In the third terminal, start Quest. Wait for port 8080. Both commands disable the debug listener to avoid a port conflict.

```shell
./mvnw -f quest-service/pom.xml quarkus:dev -Ddebug=false
```

## Verify the trace

In the first terminal, start a quest.

```shell
curl -fsS http://localhost:8080/quests/start
```

Expect HTTP 200 with this body.

```text
Quest Started! Acquired: Legendary Sword forged!
```

Wait a few seconds for export. In [Jaeger](http://localhost:16686), select `quest-service` under **Service**, click **Find Traces**, and open the latest `GET /quests/start` result. Check that one trace ID contains the following four nested spans.

```text
quest-service  GET /quests/start           SERVER
└─ quest-service  POST /forge              CLIENT
   └─ forge-service  POST /forge           SERVER
      └─ forge-service  heating-the-metal  INTERNAL
```

- Under **Attributes** on `heating-the-metal`, look for `forge.temperature` set to `1315°C`.
- Under **Events** on the Forge server span, look for `Sword is quenched.` The child span has already ended when Forge adds the event.

## Troubleshoot

- **Quest returns an error.** Check that Forge is listening on 8081 and that `quarkus.rest-client.forge-api.url` points to `http://localhost:8081`. The client adds `/forge`.
- **The HTTP request succeeds but Jaeger shows no services from the example.** Refresh the page after a few seconds and check both terminals for export errors. [Quarkus 4 defaults to OTLP over HTTP/protobuf on 4318](https://github.com/quarkusio/quarkus/wiki/Migration-Guide-4.0#opentelemetry). This Compose file publishes OTLP over gRPC on 4317. Both services set `quarkus.otel.exporter.otlp.traces.protocol=grpc` and `quarkus.otel.exporter.otlp.traces.endpoint=http://localhost:4317`. OpenTelemetry logs and metrics are disabled.
- **The two services appear in separate traces for one request.** Check propagation of the W3C `traceparent` header from the Quest client to the Forge server.

## Stop the example

Press Ctrl+C in both service terminals. Stop Jaeger from the first terminal after inspecting the trace. Its in-memory data is discarded on shutdown.

```shell
podman compose -f docker-compose.yml down
```
