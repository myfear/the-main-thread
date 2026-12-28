# Flyway migrations on PostgreSQL with Quarkus

Run the person example from [Mastering Database Migrations in Java: A Hands-On Guide with Quarkus and Flyway](https://www.the-main-thread.com/p/quarkus-flyway-database-migrations-java). Flyway creates the table and sequence in V1 and adds `registered_at` in V2. PostgreSQL supplies the timestamp. Hibernate reads it back when you create a person.

## Run the application

Use JDK 25, [Podman](https://podman.io/docs/installation), and curl. The Maven wrapper downloads Maven 3.9.16. The project uses Quarkus 4.0.2.1, Flyway 13.12.2, and the PostgreSQL 18 Alpine image. You can run the companion without a Quarkus CLI or a local PostgreSQL installation.

1. On macOS, start your initialized Podman machine with `podman machine start` if it's stopped. Check `podman info` and `java -version`.
2. Run the following commands from `flyway-adventure/`. Leave the JDBC URL and credentials unset so [Dev Services](https://quarkus.io/guides/databases-dev-services/) can start a disposable database. Use an isolated environment without datasource overrides. Flyway migrates the configured database on startup.

```bash
./mvnw clean verify
./mvnw quarkus:dev -Ddebug=false -Dquarkus.http.port=8281 \
  -Dquarkus.datasource.devservices.reuse=false
```

The build produces `target/quarkus-app/quarkus-run.jar`. The dev command starts the API on port 8281 with a fresh database. Flyway applies both files in [db/migration](src/main/resources/db/migration/) in order. Wait for the log to report version v2. Copy the container ID from the line that says `Dev Services for default datasource (postgresql) started`.

## Check the API and SQL

In a second terminal, check the empty list, then create Alice and list the rows.

```bash
curl -fsS http://localhost:8281/people
curl -i http://localhost:8281/people \
  -H 'Content-Type: application/json' \
  -d '{"name":"Alice","email":"alice@example.com"}'
curl -fsS http://localhost:8281/people
```

Expect `[]`, then `201 Created` with a generated `id` and `registeredAt`, then a list containing the same person. Use a different email for each additional POST. The database enforces uniqueness. This example assumes valid input and doesn't translate constraint failures to client errors.

Set `PG` to the container ID you copied. Use the container's own `psql` to compare the values with the JSON.

```bash
PG=YOUR_CONTAINER_ID
podman exec -i "$PG" psql -U quarkus -d flyway_adventure <<'SQL'
SELECT version, script, success FROM flyway_schema_history
ORDER BY installed_rank;
SELECT id, name, registered_at FROM person ORDER BY id;
SQL
```

Expect one successful entry each for V1 and V2. On an empty installation Alice has ID 1. Her SQL timestamp and the JSON value show the same local date and time. The column has no time zone. Stop dev mode with Ctrl+C. This command disables database reuse, so Dev Services removes the database on shutdown.

## Check the upgrade separately

The article starts with V1 alone. This checkout already includes V2 and the Java mapping that depends on it. Run the populated upgrade independently with the following command while dev mode is stopped.

```bash
./mvnw test -Dtest=PersonMigrationTest
```

[PersonMigrationTest](src/test/java/org/acme/PersonMigrationTest.java) creates an isolated schema, migrates it to V1, inserts Grace and Ada, then checks the V2 timestamps, IDs, and a second migration attempt. [PersonResourceTest](src/test/java/org/acme/PersonResourceTest.java) checks a fresh database, Flyway history, two POSTs, the list, and the stored IDs and timestamps. Both run during `./mvnw clean verify`.

## Troubleshooting

- If Testcontainers can't connect on macOS, check the socket reported by `podman machine inspect --format '{{.ConnectionInfo.PodmanSocket.Path}}'`. Set `DOCKER_HOST` to `unix://` followed by that absolute path if automatic detection fails. For rootless Podman, follow the [Testcontainers Podman instructions](https://java.testcontainers.org/supported_docker_environment/#podman). If you run with `TESTCONTAINERS_RYUK_DISABLED=true`, check `podman ps -a` after an interrupted run and remove only this example's temporary containers.
- To see the PostgreSQL module that Quarkus adds conditionally, run `./mvnw quarkus:dependency-tree -DruntimeOnly=true` and look for `flyway-database-postgresql:13.12.2`. Plain Maven dependency output can omit it.
- Start with a new database. The [original example](https://github.com/myfear/ejq_substack_articles/tree/main/flyway-adventure) used a different V2. Keep applied scripts intact and write a new migration for a deployed schema. See the [Quarkus Flyway guide](https://quarkus.io/guides/flyway/) for configuration.
