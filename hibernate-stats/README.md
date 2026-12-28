# Catch an N+1 with Hibernate Statistics

This companion to [Hibernate Statistics in Quarkus: Catch N+1 Before Production](https://www.the-main-thread.com/p/hibernate-statistics-quarkus-n-plus-one-detection-java) serves the same two authors and book counts with two fetch plans. Both execute one HQL query. Compare the prepared statements and collection fetches to see the difference.

## Run the bookstore

Use JDK 25, Podman with a running API socket accessible to Dev Services, `curl`, and `jq`. The Maven wrapper uses Quarkus 4.0.2.1 and Hibernate ORM 8.0.0.CR2. On macOS, check `podman machine list` and start your machine if needed.

Use only the disposable PostgreSQL 18 Alpine database started by Dev Services. Leave the JDBC URL unset, including `QUARKUS_DATASOURCE_JDBC_URL` and any profile-specific overrides. Dev and test mode drop and recreate mapped tables and load `src/main/resources/data.sql`. An external connection could lose data.

Run these commands from `hibernate-stats/`.

```bash
./mvnw test -Dtest=QueryCountTest
./mvnw quarkus:dev -Ddebug=false
```

Both tests should pass. They call the transactional resource methods and check the returned authors, book counts, query executions, statement preparations, and collection fetches. Keep tests sharing this session factory sequential.

## Compare the two requests

Open another terminal. Use the same `base` for both examples. To change the ports, set `QUARKUS_HTTP_PORT=8190` and `QUARKUS_HTTP_TEST_PORT=8191` in the first terminal with `export` before running Maven, then use `base=http://localhost:8190` in the second.

```bash
base=http://localhost:8080
curl -fsS -X POST "$base/bookstore/stats/reset"
curl -fsS "$base/bookstore/authors-with-books-n1" | jq .
curl -fsS "$base/bookstore/stats" | jq .
curl -fsS "$base/q/metrics" | grep -E '^hibernate_(query_executions|statements|collections_fetches|entities_loads)_total'
```

Reset before the second call. The counters cover all sessions using this factory. Keep other traffic out of the comparison.

```bash
curl -fsS -X POST "$base/bookstore/stats/reset"
curl -fsS "$base/bookstore/authors-with-books" | jq .
curl -fsS "$base/bookstore/stats" | jq .
curl -fsS "$base/q/metrics" | grep -E '^hibernate_(query_executions|statements|collections_fetches|entities_loads)_total'
```

| Fetch plan | `queriesExecuted` | `preparedStatements` | `collectionsFetched` | `entitiesLoaded` |
| --- | ---: | ---: | ---: | ---: |
| Lazy, batch fetching disabled | 1 | 3 | 2 | 6 |
| `LEFT JOIN FETCH` | 1 | 1 | 0 | 6 |

Each response contains Ursula K. Le Guin and Octavia Butler with two books each. Look for `status="prepared"` on `hibernate_statements_total`. The `closed` series counts a different event. A fast query can show `slowestQueryMs` of zero and `slowestQuery` of `"none recorded"`.

## Check the log independently

In `src/main/resources/application.properties`, change only `%dev.quarkus.log.category."org.hibernate.session.metrics".level` to `INFO`. Repeat the lazy example, starting with the reset. The `HHH000401` summary disappears. The counters, Hibernate meters, and separately enabled SQL log remain available. Restore `DEBUG` to see summaries again. The build-time `min-level` allows DEBUG messages.

Press Ctrl+C to stop dev mode. Dev Services reuse is disabled for this demo. The packaged production build excludes the bookstore resource, including the statistics and reset endpoints. The sample schema recreation, data loading, and diagnostic logging are limited to local profiles.

## If you have the original companion

The [original revision](https://github.com/myfear/the-main-thread/tree/220f5e6bef436da3aa3a7acdc59e4df345c6281d/hibernate-stats) pins Java 21, Quarkus 3.32.3, and Hibernate ORM 7.2.6.Final. Use its own wrapper, source, and `import.sql` together with JDK 21. Run the same commands and requests against a disposable database only. That version sets `drop-and-create` globally. Its tests run their own HQL and its inner fetch join omits authors without books.

Keep `import.sql` out of the Quarkus 4 project that uses `data.sql`. The [Quarkus 4 migration guide](https://github.com/quarkusio/quarkus/wiki/Migration-Guide-4.0#session-metrics-logging) explains why the old `quarkus.hibernate-orm.log-session-metrics` property is absent. The logger controls the summaries on the versions used here.
