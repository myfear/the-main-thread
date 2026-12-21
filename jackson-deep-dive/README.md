# Jackson 3 with Quarkus REST

Companion to [Jackson Deep Dive for Quarkus Developers](https://www.the-main-thread.com/p/jackson-serialization-quarkus-rest-tutorial). This example uses Java 25 and Quarkus 4.0.2.1. The endpoint returns a sample product on GET and echoes a submitted product on POST. It stores no data.

## Run the application

Use JDK 25. From the `jackson-deep-dive` directory, start development mode with the included Maven wrapper.

```sh
./mvnw quarkus:dev
```

In another terminal, request the sample product.

```sh
curl -sS http://localhost:8080/products
```

The response uses snake case, omits the null description and renders the local date and time without an offset.

```json
{
  "created_at" : "2024-10-15T14:30:00",
  "id" : 1,
  "name" : "Laptop",
  "price" : 999.99
}
```

Send a product with an extra field.

```sh
curl -i http://localhost:8080/products \
  -H 'Content-Type: application/json' \
  -d '{"id":2,"name":"Tablet","category":"Electronics"}'
```

Expect HTTP 200 with only `id` and `name`. To try stricter input handling, change `disable` to `enable` on the `FAIL_ON_UNKNOWN_PROPERTIES` line in [ProductionJacksonConfig](src/main/java/com/example/config/ProductionJacksonConfig.java). Repeat the POST. Expect HTTP 400 and a message identifying `category` in dev mode. Restore `disable` before running the tests. Stop the application with Ctrl+C.

## Check the contract

```sh
./mvnw verify
```

[JacksonConfigTest](src/test/java/com/example/JacksonConfigTest.java) checks the injected mapper. Jackson 3 rejects JSON null for a primitive `int` by default. A separate reader in the test shows how an older client’s null can become zero without changing the application-wide policy.

[ProductResourceIT](src/test/java/com/example/ProductResourceIT.java) checks both routes against the packaged application. [EnvironmentAwareJacksonConfig](src/main/java/com/example/config/EnvironmentAwareJacksonConfig.java) enables indentation only for the dev profile. Run the packaged application with `java -jar target/quarkus-app/quarkus-run.jar` and repeat the GET to see compact JSON.
