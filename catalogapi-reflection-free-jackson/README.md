# CatalogAPI JSON contract tests

Compare two builds of the same Quarkus 4.0.2.1 REST application with the responses saved from Quarkus 3.35.2. Follow [Quarkus Reflection-Free Jackson Serializers: Migrate with Contract Tests](https://www.the-main-thread.com/p/quarkus-reflection-free-jackson) for the migration.

## Verify both builds

Use JDK 25 with `JAVA_HOME` and `PATH` pointing to it. Run the Maven wrapper from this directory. The wrapper downloads Maven 3.9.16 and the build resolves dependencies from Maven Central. Tests and measurements use an in-memory H2 database and require no containers.

```bash
./mvnw --version
./mvnw clean verify -Dcatalog.mode=baseline -Dquarkus.http.test-port=8382
./mvnw clean verify -Dcatalog.mode=reflection-free -Dquarkus.http.test-port=8382
```

Each command runs seven tests in Quarkus and six against the packaged JVM application. Look for zero failures, errors and skips in both summaries. The Maven profile activated by `catalog.mode` pairs the requested mode with `test` for Surefire and `benchmark` for packaging and Failsafe. Stop any running application before cleaning. Run the commands sequentially because each replaces `target/`.

The first build disables generation. The second enables it at build time. Check the serializer names printed by `ProductResourceTest`. With generation enabled, `Product`, `ProductSummary` and `Page` use classes ending in `$quarkusjacksonserializer`. Both modes select `MoneySerializer`. The class names and Jackson lookup are specific to these versions.

The tests compare JSON trees with [the original responses](src/test/resources/contracts). Object member order can change. Array order, field names, value types, missing fields and extra fields count. The tests then create a lamp, update its price and check for the number `2405` and the string `USD 24.05`. Each JVM starts with a fresh database.

## Inspect the responses

After the second build, start its runner with the matching profiles. For the first build, use `benchmark,baseline` instead. Changing only the runtime profile cannot regenerate classes.

```bash
java -Dquarkus.profile=benchmark,reflection-free -Dquarkus.http.port=8381 \
  -jar target/quarkus-app/quarkus-run.jar
```

In another terminal, use curl to inspect the four products, the keyboard, the summaries, the generic page and the two products plus a bundle.

```bash
curl -fsS http://127.0.0.1:8381/products
curl -fsS http://127.0.0.1:8381/products/1
curl -fsS http://127.0.0.1:8381/products/summaries
curl -fsS http://127.0.0.1:8381/products/page
curl -fsS http://127.0.0.1:8381/catalog/payloads/demo
```

The keyboard has `priceCents` on the entity and a nested `price` with `display` equal to `USD 129.99` on the summary. The bundle has `type` equal to `bundle` and `totalPrice.display` equal to `USD 529.98`. Stop the application with Ctrl+C.

## Compare JVM runs

Install [hey](https://github.com/rakyll/hey) (tested with 0.1.5) and use Bash. Leave port 8381 free or set `PORT` to a free port for both invocations.

```bash
./scripts/compare-json-serialization.sh baseline
./scripts/compare-json-serialization.sh reflection-free
```

Each invocation makes a clean JVM package, checks for the expected generated summary serializer and starts a fresh process on loopback. The Java helper measures time to the first successful `GET /products` and checks two JSON bodies. It warms up `/products/summaries` for five seconds and prints three five-second samples with eight concurrent clients. It stops its server on exit. Compare the samples separately from the warmup and the Quarkus startup log.

The resource consumes JSON. Use `hey -T application/json` when repeating the requests manually. The default `text/html` can produce HTTP 415. The helper rejects non-200 responses and client errors. These measurements include the database query, mapping, HTTP and the client on the same machine.

## Use PostgreSQL in development

For optional development with PostgreSQL, start Podman and expose its API to Testcontainers. With no JDBC URL configured, Quarkus Dev Services starts a disposable database. Use only a disposable database because the dev profile drops and recreates the schema and loads `data.sql`.

```bash
./mvnw quarkus:dev -Ddebug=false -Dquarkus.http.port=8381 -Dquarkus.http.test-port=8382 \
  -Dquarkus.datasource.devservices.image-name=docker.io/library/postgres:18-alpine \
  -Dquarkus.datasource.devservices.reuse=false
```

Visit the same endpoints. Stop dev mode with Ctrl+C before the next clean build. If you only need the JSON comparison, use the H2 commands above.
