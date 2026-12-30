# Global New Year Orchestrator

Schedule a greeting for the next January 1 in the recipient's time zone. Quartz records the one-shot trigger in PostgreSQL. At delivery time, the application marks the greeting as delivered and notifies connected browsers over a WebSocket. The globe displays the message in its live feed. No email or SMS leaves the application.

Follow the article [Quarkus + Quartz + WebSockets: Create a Real-Time Worldwide Event Engine in Java](https://www.the-main-thread.com/p/quarkus-global-new-year-orchestrator-tutorial).

## Build and test

Use JDK 25, Podman with a running machine and a socket accessible to Testcontainers, curl and a WebGL-capable browser. The globe loads Three.js, globe.gl and textures from public CDNs. The restart example uses a POSIX shell and OpenSSL. Run commands from `countdown-orchestrator`. Keep ports 8080, 8081 and 55432 free.

```sh
./mvnw clean verify
```

The Maven wrapper uses Maven 3.9.16. The project pins Quarkus 4.0.2.1, with Quartz 2.5.2 and Flyway 13.12.2. Tests use PostgreSQL 18 Alpine through Dev Services. They cover Tokyo and New York across the year boundary, bad zones, test delays, HTTP requests and WebSocket delivery in both the Quarkus test environment and the packaged application.

## Try a five-second greeting

```sh
./mvnw quarkus:dev
```

Open [the globe](http://127.0.0.1:8080/) and wait for the Earth to appear. In another terminal, submit a greeting. Use synthetic data only. Anyone with access to this local demo can list all greetings.

```sh
curl -i http://127.0.0.1:8080/api/greetings \
  -H 'Content-Type: application/json' \
  -d '{"senderName":"Alice","recipientName":"Bob","recipientTimezone":"Asia/Tokyo","message":"Happy New Year!","testMode":true}'
```

Expect HTTP 201, a greeting ID, a `quartzJobId` and `delivered: false`. After about five seconds, look for Bob in the feed. Check the persisted status.

```sh
curl -sS http://127.0.0.1:8080/api/greetings
```

The matching entry now has `delivered` set to `true` and a `deliveredAt` timestamp. The feed receives events only while the page is connected. Tokyo, New York, London and Sydney have coordinates for fireworks. Other named zones appear in the feed.

The sender, recipient and a valid Java time zone ID are required. An invalid zone such as `Unknown/City` returns HTTP 400. In test mode, `testDelaySeconds` accepts 1 through 300 and defaults to 5. Omit `testMode` to schedule the next local New Year. The optional channel and contact fields are stored only.

Stop dev mode with Ctrl+C before the restart check.

## Restart the application with PostgreSQL running

Start a fresh, disposable database in the first terminal. Keep this shell open. The container ID and the generated database password live in this shell. Use a dedicated test database, never an existing application database.

```sh
export POSTGRES_PASSWORD="$(openssl rand -hex 18)"
db=$(podman run --rm -d -p 127.0.0.1:55432:5432 \
  -e POSTGRES_DB=greetings -e POSTGRES_USER=demo -e POSTGRES_PASSWORD \
  docker.io/library/postgres:18-alpine)
podman exec "$db" pg_isready -h 127.0.0.1 -U demo -d greetings
```

Repeat the last command until PostgreSQL accepts connections. In the same terminal, start the packaged application.

```sh
export QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://127.0.0.1:55432/greetings
export QUARKUS_DATASOURCE_USERNAME=demo
export QUARKUS_DATASOURCE_PASSWORD="$POSTGRES_PASSWORD"
java -jar target/quarkus-app/quarkus-run.jar
```

Flyway applies [the greeting schema](src/main/resources/db/migration/V1__greetings.sql) and [the Quartz schema](src/main/resources/db/migration/V2__quartz.sql). Hibernate validates the entity mapping. In the second terminal, submit a greeting with a 60-second delay.

```sh
curl -i http://127.0.0.1:8080/api/greetings \
  -H 'Content-Type: application/json' \
  -d '{"senderName":"Alice","recipientName":"Bob","recipientTimezone":"Asia/Tokyo","message":"Happy New Year!","testMode":true,"testDelaySeconds":60}'
```

Note the ID and `targetDeliveryTime`. Press Ctrl+C in the first terminal to stop **only Java**. While the process is down, use the same terminal to check the rows and restart before the due time.

```sh
podman exec "$db" psql -U demo -d greetings -c \
  "SELECT g.id, g.delivered, j.job_name, t.trigger_name, t.trigger_state
   FROM scheduled_greetings g
   JOIN qrtz_job_details j ON j.job_name = g.quartz_job_id AND j.job_group = 'greetings'
   JOIN qrtz_triggers t USING (sched_name, job_name, job_group)"
java -jar target/quarkus-app/quarkus-run.jar
```

Look for `greeting-1` and `trigger-greeting-1` in state `WAITING` on a fresh database. On restart Flyway reports the schema is up to date. Reload the globe to reconnect its WebSocket. Repeat the GET request before and after the due time. The same ID changes from pending to delivered.

This checks a planned application restart with PostgreSQL available. Clustering coordinates acquisition of triggers. External delivery would need its own idempotency strategy. The WebSocket feed is local to each JVM and does not replay missed events.

## Clean up

Stop Java with Ctrl+C. In the first shell, stop the disposable container. The `--rm` flag removes it and its temporary data. The next run starts empty.

```sh
podman stop "$db"
unset db POSTGRES_PASSWORD QUARKUS_DATASOURCE_JDBC_URL QUARKUS_DATASOURCE_USERNAME QUARKUS_DATASOURCE_PASSWORD
```

The [2025 example](https://github.com/myfear/ejq_substack_articles/tree/c5eb8e85c98e9eae18d0e840f1b417cf97a0025b/countdown-orchestrator) uses Java 21 and Quarkus 3.30.2 and resets its schema during initialization. Keep its database separate. The second migration adapts the PostgreSQL DDL from the Quartz 2.5.2 JAR under the [Apache License 2.0](https://github.com/myfear/the-main-thread/blob/main/LICENSE), omitting the resets and final commit.
