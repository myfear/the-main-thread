# A bookstore with Quarkus Data Hibernate

Follow [Fixing Panache](https://www.the-main-thread.com/p/quarkus-panache-next-jakarta-data-hibernate) to compare a blocking, managed author repository with a reactive, stateless book repository. The directory keeps its original Panache Next name. The code targets **Quarkus 4.0.2.1** and uses the experimental [Quarkus Data Hibernate API](https://quarkus.io/guides/quarkus-data-hibernate/).

## Run the bookstore

Use JDK 25, a running Podman engine and the included Maven wrapper. The examples below use curl and jq. Run the commands from this directory. On macOS, start your Podman machine first.

```sh
./mvnw quarkus:dev
```

With no datasource URLs configured, Dev Services starts PostgreSQL for both the JDBC driver and the reactive client. Use a disposable database. The dev and test profiles drop and recreate the schema.

In another terminal, create an author and use the returned ID for the book.

```sh
author_id=$(curl -fsS http://localhost:8080/authors \
  -H 'Content-Type: application/json' \
  -d '{"name":"Ursula K. Le Guin","country":"USA"}' | jq -er .id)
curl -fsS http://localhost:8080/authors | jq

curl -fsS http://localhost:8080/books \
  -H 'Content-Type: application/json' \
  -d "{\"title\":\"The Left Hand of Darkness\",\"year\":1969,\"author\":{\"id\":$author_id}}" | jq
curl -fsS http://localhost:8080/books/since/1969 | jq
curl -fsS http://localhost:8080/books/since/1970 | jq
curl -fsS -X DELETE http://localhost:8080/books/older-than/1970
```

On an empty database, the first book query includes the author and the second returns `[]`. The delete removes all books published before 1970 and returns `1`. Stop dev mode with Ctrl+C.

## Verify the example

```sh
./mvnw verify
```

The repository and service tests cover all four combinations of managed or stateless sessions and blocking or reactive I/O. `BookstoreIT` starts the packaged application with the test profile and checks HTTP writes with separate reads. It also checks the year boundary and a missing book.

## Follow an update

- [AuthorResource](src/main/java/com/example/AuthorResource.java) changes fields on a managed author. Hibernate flushes the changes when the transaction commits.
- [BookResource](src/main/java/com/example/BookResource.java) uses a stateless session. Its PUT method calls `repo.update` explicitly. Mutiny's `call` waits for the update and passes the book on to the response.
- [AuthorMixedModeService](src/main/java/com/example/AuthorMixedModeService.java) uses the same entity in all four modes. Each transaction uses one session model. Reactive inserts run in sequence.

If your IDE cannot resolve `Author_`, run the Maven build and check that annotation processing is enabled. The `quarkus-data-processor` processor generates the metamodel and repository implementations in `target/generated-sources/annotations`. The generated reactive queries use the session support in `quarkus-hibernate-reactive-panache-common`.
