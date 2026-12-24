# Testing Async Java with Awaitility

A Java 25 and JUnit example of polling for the completion of a report-generation job with Awaitility 4.4.1.

The scripted endpoint returns HTTP-style responses in memory. Submitting a job yields its ID. Reading the status of that known job can return `202` (pending), `200` (report ready), or an unexpected error. An unknown job returns `404`.

Companion for [Testing Async Java with Awaitility: Wait for the Result, Not the Clock](https://www.the-main-thread.com/p/testing-async-java-awaitility).

## Run the tests

Install a JDK 25 and open a terminal in this directory. The Maven wrapper uses Maven 3.9.16. An initial build needs access to Maven Central to download Maven and the test dependencies.

```bash
./mvnw test
```

On Windows, run `mvnw.cmd test`. With Maven 3.9.16 installed, you can also run `mvn test`.

The suite runs three tests in `ReportJobTest`.

- `pendingThenSuccess` observes two pending responses followed by a successful response.
- `pendingUntilTimeout` catches the timeout and checks the await alias, the expected status and the last observed status.
- `unexpected500StopsPolling` checks that the original HTTP status and error body reach the test and that polling stops after the second status read.

The timeout and server-error scenarios intentionally trigger exceptions. JUnit verifies those exceptions, so all three tests should pass.

```text
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```

The endpoint fixture and tests are under `src/test/java/dev/mainthread/awaitility/`. The project has no application process to launch.
