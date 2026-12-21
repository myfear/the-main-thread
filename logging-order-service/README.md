# Correlate an order with its audit entry

Companion to [The Quarkus Logging Files](https://www.the-main-thread.com/p/production-grade-logging-quarkus-java-mdc-json-async). Use JDK 25 and the included Maven wrapper. The application uses Quarkus 4.0.2.1 and simulates payment processing.

## Follow one order

From this directory, start dev mode.

```sh
./mvnw quarkus:dev
```

In another terminal in the same directory, place an order and inspect its audit entry.

```sh
curl -i http://localhost:8080/orders \
  -H 'Content-Type: application/json' \
  -H 'X-Trace-Id: my-trace-123' \
  -d '{"orderId":"ord-trace","userId":"bob","amount":123.45}'
grep -F '[my-trace-123]' target/log/order-service/audit.log
```

Expect HTTP 200 with an empty body. The console shows the payment messages with the trace ID. The file contains `[my-trace-123] AUDIT orderId=ord-trace userId=bob`. If you omit the header, the filter generates a UUID.

The `com.noir.audit` category sends records to the named file handler with parent handlers disabled. The console queue can discard records when full. The audit handler writes synchronously and rotates at 10 MB with up to five backups. Use synthetic data. The local file under `target` is temporary and provides no tamper protection.

## Verify the packaged service

Stop dev mode and run the tests.

```sh
./mvnw verify
java -jar target/quarkus-app/quarkus-run.jar
```

The tests send an order with a unique ID in the trace header and check for exactly one matching line in the file in both test and packaged modes. Repeat the request against the packaged service to see ECS JSON on the console. Look for `mdc.traceId` and compare it with the ID in the text file.
