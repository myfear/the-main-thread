# What does your Quarkus test actually prove?

An invoice risk API with tests that distinguish a correct HTTP response, a committed database row, a business-rule boundary, and an outbound HTTP request.

The `Original*Test` classes preserve the earlier, limited assertions. The other tests expose three deliberate source bugs that those assertions miss. The application starts with the correct implementation and all tests passing.

Companion for [What Does Your Quarkus Test Actually Prove?](https://www.the-main-thread.com/p/what-does-your-quarkus-test-prove).

## Prerequisites

- JDK 25.
- A running Podman engine for PostgreSQL Dev Services. Confirm that `podman info` succeeds. On macOS, start your configured machine with `podman machine start` if necessary.
- A terminal opened in this module. The included Maven wrapper downloads Maven 3.9.16 when needed.

The application uses Quarkus 3.40.1.1. Tests start a disposable PostgreSQL database through Dev Services. `FraudAdapterTest` also starts a local HTTP server through `@WithTestResource`; no external fraud service or account is required for the tests. The schema is recreated in dev and test mode; use a disposable database for these profiles.

For Podman on macOS, if automatic container discovery fails, expose the socket reported by `podman machine inspect` to Testcontainers through `DOCKER_HOST`. See the [Quarkus Podman guide](https://quarkus.io/guides/podman). The environment variable is named for the API protocol; the engine is Podman.

## Run the tests

```sh
./mvnw verify
```

The correct implementation passes 24 test invocations:

- `OriginalInvoiceRiskCalculatorTest`: two representative amounts.
- `OriginalInvoiceResourceTest`: one valid request and one request with two invalid fields.
- `InvoiceRiskCalculatorTest`: eight amount and remote-score boundary cases, without starting Quarkus.
- `InvoiceValidationTest`: ten invalid-request cases, covering a null body, blank or missing vendor, missing or nonpositive amount, decimal precision and scale, and vendor length. Each rejection must happen before the fraud port is called.
- `InvoicePersistenceTest`: a real POST followed by a separate JDBC query for the returned invoice ID. It checks committed values and the trimmed vendor sent to the mocked fraud port.
- `FraudAdapterTest`: the real injected HTTP adapter and client, calling a local server that checks the request method, path, and encoded vendor before returning JSON.

These are JVM tests. The `@QuarkusTest` classes run through Surefire against the test-mode application. This example makes no packaged-application or native-executable test claim.

## Reproduce each missed bug

Run one scenario at a time from this module. The Java source launcher changes exactly one expression and refuses to apply or reverse a change unless its expected source occurs exactly once. Each focused test command below is expected to fail while the bug is applied. Run the subsequent `revert` command even after that failure.

### Amount boundary

Change the inclusive medium-risk threshold from `>= 4000` to `> 4000`:

```sh
java scenarios/Change.java apply amount-boundary
./mvnw -Dtest=OriginalInvoiceRiskCalculatorTest test
./mvnw -Dtest=InvoiceRiskCalculatorTest test
java scenarios/Change.java revert amount-boundary
```

The original two tests pass. The parameterized case for exactly `4000.00` fails: expected `MEDIUM`, received `LOW`.

### Incorrect stored risk

Save `LOW` in PostgreSQL while returning the correctly calculated risk:

```sh
java scenarios/Change.java apply stored-risk
./mvnw -Dtest=OriginalInvoiceResourceTest test
./mvnw -Dtest=InvoicePersistenceTest test
java scenarios/Change.java revert stored-risk
```

Both original HTTP tests pass. The persistence test fails when the SQL query reads `LOW` instead of `MEDIUM`.

### Incorrect fraud path

Change the client's path from `/risk` to `/risks`:

```sh
java scenarios/Change.java apply fraud-path
./mvnw -Dtest=OriginalInvoiceResourceTest test
./mvnw -Dtest=FraudAdapterTest test
java scenarios/Change.java revert fraud-path
```

Both original HTTP tests pass because they replace `FraudScorePort`. The adapter test receives HTTP 404 from the local server and errors.

After reverting the final scenario, run `./mvnw verify` again. All 24 invocations must pass. Surefire reports are in `target/surefire-reports`.

## Run the API manually

In one terminal, start the Java demo fraud server. It binds only to the loopback interface on port 9099 and returns a score of `0.10` for `GET /risk`. Other paths and methods return `404`:

```sh
java scripts/FraudApi.java
```

In a second terminal, start Quarkus. PostgreSQL Dev Services supplies the database:

```sh
./mvnw quarkus:dev
```

Submit an invoice:

```sh
curl -i http://localhost:8080/invoices \
  -H 'Content-Type: application/json' \
  -d '{"vendor":"Acme GmbH","amount":4200.00}'
```

The response has HTTP status `201` and contains `vendor: "Acme GmbH"`, a numeric amount of `4200`, and `risk: "MEDIUM"`. The generated ID can vary. Stop both Java processes with Ctrl+C. The fraud server is a local demonstration dependency; the test server additionally checks the encoded vendor.

To build the application JAR, run `./mvnw package`. Running that JAR requires a PostgreSQL JDBC URL, username, and password through `QUARKUS_DATASOURCE_JDBC_URL`, `QUARKUS_DATASOURCE_USERNAME`, and `QUARKUS_DATASOURCE_PASSWORD`, plus the entity's table and identifier sequence. Set the fraud provider's base URL with the `quarkus.rest-client.fraud-api.url` system property when starting Java. The local fraud URL, Dev Services, and schema recreation apply only to the dev and test profiles.

## Boundaries of the example

The database assertion bypasses Hibernate's persistence context by querying through another JDBC connection after the POST returns. Its expected values are specified independently of the response. The local HTTP server checks our client's request against a contract we wrote. It cannot establish that an external provider implements that contract or behaves correctly during outages, TLS errors, or retries.

The original invalid request has both a blank vendor and a negative amount, so its `400` assertion cannot establish each validation constraint independently. The validation test checks constraints separately. Request amounts must be positive with at most 17 integer digits and two fractional digits, matching `NUMERIC(19,2)`; vendor values must be nonblank and at most 255 characters. The endpoint rejects a null body.

The calculator expects an already validated draft and a normalized remote score. Remote-score validation, upstream failure handling, authentication, and production migrations are outside this demonstration.
