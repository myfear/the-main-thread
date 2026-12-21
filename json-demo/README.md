# JSON-B, JSON-P and Jackson 3 in Quarkus

Companion to [JSON in Quarkus Explained: JSON-B, JSON-P, or Jackson?](https://www.the-main-thread.com/p/quarkus-jsonb-vs-jsonp-vs-jackson-guide).

Use JDK 25 with the included Maven wrapper. This example runs on Quarkus 4.0.2.1. Jackson handles Java objects at the REST boundary. Two endpoints return JSON strings that the application builds explicitly with Jakarta JSON Binding or JSON Processing.

## Run the application

From the `json-demo` directory, start dev mode.

```sh
./mvnw quarkus:dev
```

In another terminal, compare the product representations.

```sh
curl http://localhost:8080/api/json/jsonb/product
curl http://localhost:8080/api/json/jsonp/product
curl http://localhost:8080/api/products/1
```

- JSON-B maps `Product.stockQuantity` to `stock_quantity` and formats `releaseDate` as `2024-01-15`.
- JSON-P builds a nested `metadata` object with a `featured` flag and a `tags` array.
- Jackson maps `ProductJ.price` to `unit_price`, formats `createdAt` and omits `internalCode`. [JacksonConfig](src/main/java/com/example/config/JacksonConfig.java) configures indentation and unknown properties before Quarkus builds the mapper. Jackson 3 includes Java time support in databind.

## Change a JSON document

```sh
curl 'http://localhost:8080/api/json/jsonp/discount?percent=20' \
  -H 'Content-Type: application/json' \
  -d '{"id":1,"name":"Laptop","price":100,"metadata":{"featured":true}}'
```

The price drops to 80 and `discount_applied` is 20. The response retains `metadata.featured`. This example reads the entire document and uses unrounded arithmetic to show how a JSON-P builder copies and replaces fields.

## Send an extra property to Jackson

```sh
curl http://localhost:8080/api/products \
  -H 'Content-Type: application/json' \
  -d '{"name":"Mouse","unit_price":29.99,"colour":"grey"}'
```

The response includes `name` and `price`. Jackson ignores `colour`. Replace `unit_price` in the request with `price` and the endpoint returns HTTP 400 because the required value is missing. This example echoes the submitted values without persisting products.

## Verify the example

Stop dev mode with Ctrl+C and run the test suite.

```sh
./mvnw verify
```

The tests check the injected services and HTTP responses. The HTTP tests run again against the packaged application.
