# Refund service

This is the REST service for [How ContextForge Validates MCP Tool Inputs](https://www.the-main-thread.com/p/contextforge-mcp-tool-preview).
See the [full example](../README.md) to run the gateway checks.

This Quarkus 4.0.2 REST service simulates refunds in integer cents. One H2
table records HTTP outcomes and another records issued refunds. Restarting
the service resets both tables and the order balances. The application
has no payment provider or external database.

## Run locally

Use JDK 25 and the included Maven wrapper from this directory. The verification
step runs four REST tests, then repeats them against the packaged application.

```bash
./mvnw verify
java -Dquarkus.http.host=127.0.0.1 -jar target/quarkus-app/quarkus-run.jar
```

The demo has no authentication. Keep the listener on loopback when running
it on your machine.

## Compare requests with refunds

In a second terminal, check the balance, calculate a refund, issue it and
inspect the two tables.

```bash
base=http://127.0.0.1:8080
curl -sS "$base/orders/ORD-100"
curl -sS "$base/refunds/calculate" -H 'Content-Type: application/json' \
  -d '{"orderId":"ORD-100","amountCents":1200}'
curl -sS "$base/refunds/issue" -H 'Content-Type: application/json' \
  -d '{"orderId":"ORD-100","amountCents":1200,"requestId":"example-1"}'
curl -sS "$base/evidence"
```

On a fresh run, expect three entries in `requests` and one in `refunds`.
Reading `/evidence` leaves both lists unchanged. Calculation reports a
projected `remainingCents` of 3800. Only issuing the refund reduces the
order balance.

Repeat the issue call with the same order, request ID and amount. The
service returns the original receipt, records a fourth HTTP request and
keeps one refund. Reusing the same request ID for a different amount on
that order returns HTTP 409. A row lock protects the balance and the
idempotency check within one transaction.

Both `ORD-100` and `ORD-300` start paid with 5000 cents. `ORD-200` is unpaid.
Unknown orders return HTTP 404. Unpaid orders and requests above the
available balance return HTTP 409. Supply a positive integer amount and
a nonblank request ID when issuing a refund.

For implementation details, see the Quarkus guides to
[REST services](https://quarkus.io/guides/rest) and
[transactions](https://quarkus.io/guides/transaction).
