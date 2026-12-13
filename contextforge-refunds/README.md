# Preview a refund with ContextForge and Quarkus

Companion to [How ContextForge Validates MCP Tool Inputs](https://www.the-main-thread.com/p/contextforge-mcp-tool-preview).

Can a refund pass a tool preview and still fail when an agent issues it? This lab compares the
gateway response with two records from Quarkus. The HTTP log shows which requests
reached the service. The ledger shows which requests changed the balance.

The [Quarkus 4.0.2 application](refund-service/README.md) exposes three REST
operations and a read-only evidence endpoint. It uses in-memory H2 and has no
MCP dependencies. [ContextForge 1.1.3](https://github.com/IBM/mcp-context-forge/releases/tag/v1.1.3)
owns the [tool schemas and REST mappings](tools.json). The separate
[Java client test](checks/src/test/java/com/themainthread/refunds/RefundGatewayTest.java)
uses the gateway's HTTP preview API and MCP over Streamable HTTP.

| Registered name | MCP name from `tools/list` | HTTP request on execution |
| --- | --- | --- |
| `getOrder` | `getorder` | `GET /orders/{orderId}` |
| `calculateRefund` | `calculaterefund` | `POST /refunds/calculate` |
| `issueRefund` | `issuerefund` | `POST /refunds/issue` |

## Run the lab

Use JDK 25, Bash, Podman, `podman-compose`, OpenSSL, curl and jq. Start Podman
and check that ports 4455 and 8096 are free. Run these commands from this directory.

```bash
./start.sh
./verify.sh
```

The start script verifies the REST service with the included Maven wrapper,
starts two containers, creates two demo accounts and registers the three tools.
It generates random passwords in a private, ignored `.env` file. No model or
payment provider is involved.

**Each verification restarts the refund service and resets its in-memory data.**
Avoid sending other requests to the order and refund endpoints during the run.
The test records the response to each operation and the corresponding changes to
the two H2 tables in `checks/target/refund-run.json`.

A successful run has 22 preview requests, 20 MCP `tools/call` attempts, 11 HTTP
requests to the business endpoints and one simulated refund. Check the ledger directly.

```bash
curl -fsS http://127.0.0.1:8096/evidence | jq
```

The receipt for `rf-001` shows 1,200 cents issued and 3,800 cents remaining on
`ORD-100`. Both the initial call and its retry reached Quarkus. They returned
the same receipt. Reusing the ID with a different amount returned HTTP 409.

## Try a preview

The reviewer sends a JSON body containing `arguments` to
`POST /v1/tools/preview/issuerefund`. Try a zero amount and a refund larger than
the original 5,000-cent balance.

```bash
./preview.sh '{"orderId":"ORD-100","amountCents":0,"requestId":"check-1"}'
./preview.sh '{"orderId":"ORD-100","amountCents":6000,"requestId":"check-2"}'
```

Both requests return HTTP 200. The first returns `validated: false` with
`invalid_arguments` because the schema requires at least one cent. The second
returns `validated: true`. The available balance lives in Quarkus, and neither
preview changes the evidence. The live `calculaterefund` tool can check the
current balance without issuing a refund. Its result reserves no funds.

To reproduce the offline check, stop only the refund container, preview a call,
then start it again. Restarting clears the ledger.

```bash
podman-compose stop refunds
./preview.sh '{"orderId":"ORD-100","amountCents":1200,"requestId":"rf-001"}'
podman-compose start refunds
```

## Understand the permissions

The [local gateway](http://127.0.0.1:4455/admin/login) uses the administrator
account only for setup. The test signs in separately as each user and checks
effective permissions and both denied operations.

| Account | Preview API | MCP `tools/call` at `/mcp/` |
| --- | --- | --- |
| `reviewer@example.com` | Allowed | JSON-RPC access error over HTTP 200 |
| `operator@example.com` | HTTP 403 | Allowed, subject to input validation |

The gateway disables automatic personal teams to avoid additional inherited
permissions. The two users can list the tools. ContextForge does not require
a reviewer to authorize the operator's next call. See the [preview API](https://ibm.github.io/mcp-context-forge/latest/manage/api-usage/#preview-a-tool-call-dry-run)
and [role permissions](https://ibm.github.io/mcp-context-forge/latest/manage/rbac/).

**Local use only.** The gateway enforces those permissions on its own endpoints.
The direct REST service and `/evidence` are unauthenticated. Host ports bind to
loopback. If the demo subnet overlaps an existing network, update both the subnet
and `SSRF_ALLOWED_NETWORKS` in [compose.yaml](compose.yaml).

Stop both containers and discard the gateway registry with `podman-compose down`.
The next start reuses `.env` and registers the tools again.
