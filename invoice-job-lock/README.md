# A distributed lock for a scheduled Java invoice job

Companion for [Can a Distributed Lock Stop a Java Job From Running Twice?](https://www.the-main-thread.com/p/java-distributed-lock-scheduled-job-postgresql)

Run two Quarkus JVMs against one PostgreSQL database. Both process customer 42 for November 2026. Compare the lock attempts, the order of commits, and the invoices that a separate database connection can read.

## Run the experiment

Use JDK 25 and [Podman](https://podman.io/docs/installation) with a socket that [Testcontainers can access](https://java.testcontainers.org/supported_docker_environment/#podman). On macOS, start your Podman machine if it's stopped. The first run downloads Maven, dependencies, and container images. The project includes Maven Wrapper 3.3.4 for Maven 3.9.16, Quarkus 4.0.2, and a [Dev Services configuration](src/main/resources/application.properties) for PostgreSQL 18.4.

Leave Quarkus datasource overrides and `BILLING_REPLICA` unset. The tests use disposable databases and reset the experiment tables between cases. Run the following commands in the directory containing this README.

```sh
./mvnw verify
cat target/invoice-runs.txt
```

Check for `BUILD SUCCESS` and two test summaries with no failures, errors, or skipped tests.

- `InvoiceWriterTest` runs three tests in Quarkus. They cover the customer and month boundaries, a retry after rollback, and a plain SQL insert that violates the unique constraint.
- `InvoiceJobIT` runs eight cases against the packaged application. [`@QuarkusIntegrationTest`](https://quarkus.io/guides/getting-started-testing) starts replica A. The test starts `target/quarkus-app/quarkus-run.jar` again with `-Dbilling.replica=B` and the same Dev Services connection settings. It checks the JVM and database process IDs, waits for committed results, and queries the invoice rows independently.

The test run stops both replicas and releases the disposable containers. Rerun `./mvnw verify` to repeat the experiment. To run only the three writer tests, use `./mvnw test`.

## Read the results

The report lists each attempt as `replica lock-result outcome` followed by the Java and PostgreSQL process IDs. The invoice rows contain `id customer_id billing_month replica`. IDs restart for each case. The A and B summaries are in replica order. Use the events above them for commit order.

| Mode | B during A's transaction | Rows with overlap | B after A commits | Rows with late start |
| --- | --- | ---: | --- | ---: |
| `NONE` | `OFF INSERTED` | 2 | `OFF INSERTED` | 2 |
| `LOCK` | `BUSY SKIPPED` | 1 | `ACQUIRED INSERTED` | 2 |
| `BOTH` | `BUSY SKIPPED` | 1 | `ACQUIRED DUPLICATE` | 1 |
| `UNIQUE` | `OFF DUPLICATE` after waiting | 1 | `OFF DUPLICATE` | 1 |

A inserts in every case. `OFF` means the writer made no advisory lock request. `SKIPPED` means B failed to acquire the lock and returned before issuing an insert. `DUPLICATE` means B executed the insert and PostgreSQL inserted zero rows. The three cases that produce two invoices pass only if the duplicate is reproduced.

## Follow one transaction

1. [`MonthEndJob`](src/main/java/com/themainthread/billing/MonthEndJob.java) polls once a second. Each `job_tick` row represents a scheduled invocation for one replica. The test supplies two separate rows with the same customer and month. The scheduler's [concurrency setting](https://quarkus.io/guides/scheduler-reference#concurrent_execution) applies within each JVM.
2. [`InvoiceWriter`](src/main/java/com/themainthread/billing/InvoiceWriter.java) joins the job's transaction. In `LOCK` and `BOTH` it calls `pg_try_advisory_xact_lock(42, 202611)`. PostgreSQL releases this lock when the transaction ends.
3. [`schema.sql`](src/main/resources/schema.sql) defines two invoice tables. `NONE` and `LOCK` write to `invoice_unchecked`. `UNIQUE` and `BOTH` write to `invoice`, which enforces `UNIQUE (customer_id, billing_month)`. The writer uses `ON CONFLICT (customer_id, billing_month) DO NOTHING` on that table. Every month is stored as its first day.
4. The job updates its own `job_result` row. Consuming the tick, writing the invoice, and recording the outcome commit or roll back together.

## Inspect the timing

Open [`InvoiceJobIT`](src/test/java/com/themainthread/billing/InvoiceJobIT.java). In `overlap`, a separate transaction locks A's result row with `FOR UPDATE`. A inserts the invoice and blocks on its final result update. The test checks the blocker with `pg_blocking_pids()`, looks for the advisory key in `pg_locks`, and verifies that A's invoice is invisible to the observer. Only then does it submit B's tick.

In `UNIQUE overlap`, the test waits until PostgreSQL reports B's insert blocked by A, then releases A. In the other overlap cases it waits for B to commit before releasing A. In `late`, it checks that A's invoice is visible and the advisory lock is absent before submitting B's tick. Each wait polls a database condition with a 20-second deadline.

The unique key limits stored invoices to one per customer and billing month while the row exists. A busy lock doesn't establish that the holder will commit. The [rollback test](src/test/java/com/themainthread/billing/InvoiceWriterTest.java) retries explicitly after the holder fails. In the scheduled job, a rollback restores the tick so the scheduler can pick it up again. This example doesn't send mail, charge a card, or guarantee that a scheduled method runs exactly once.

## Troubleshoot a run

- If PostgreSQL fails to start, check `podman info` and the Testcontainers socket settings. Remove any `QUARKUS_DATASOURCE_JDBC_URL` override so Dev Services can provide the database.
- If the report is missing, run `./mvnw verify` without `-DskipTests` or `-DskipITs`. A failed run can leave a partial report. Check `target/surefire-reports/` for the writer tests and `target/failsafe-reports/` for the two-replica tests.
- If a wait times out, check the last event in the failure message, Maven's output for A, and `target/replica-b.log` for B. Run the cases sequentially so they don't reset each other's data.
