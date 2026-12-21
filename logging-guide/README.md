# Follow a request through Quarkus logs

Companion to the [Quarkus Logging Guide](https://www.the-main-thread.com/p/logging-reloaded-quarkus-edition). Use JDK 25 and the included Maven wrapper. The example uses Quarkus 4.0.2.1 with Quarkus REST and JSON logging.

## Read the text log

From this directory, start dev mode.

```sh
./mvnw quarkus:dev
```

In a second terminal, send a request.

```sh
curl -sS -H 'X-Request-ID: guide-123' http://localhost:8080/logging/test
```

The endpoint returns `guide-123`. The console includes `[requestId:guide-123]` and the message `Logs generated`. The request filter generates a UUID if the header is absent or invalid and removes its MDC entry when sending the response.

## Compare the JSON logs

Stop dev mode. Run the tests and start the packaged application.

```sh
./mvnw verify
java -jar target/quarkus-app/quarkus-run.jar
```

Repeat the request in the second terminal. The production profile writes JSON to the console and to a rotating file. Both handlers use asynchronous queues. From the project directory, check the file after the queue drains.

```sh
grep -F 'guide-123' logs/app.log
```

Look for `"requestId":"guide-123"` inside `mdc`. The tests check request IDs and the packaged application's JSON file. Quarkus redirects that file to a test directory during integration tests.

The [profile configuration](src/main/resources/application.properties) combines the guide’s examples. The JSON logging extension is already installed. See the [Quarkus logging reference](https://quarkus.io/guides/logging/) for handler options.
