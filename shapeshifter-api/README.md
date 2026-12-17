# One feed, three Jackson views

This is the companion to [How to Build a Multi-Role, Multi-Content API in Quarkus (Without DTOs)](https://www.the-main-thread.com/p/quarkus-zero-dto-polymorphic-api-tutorial).

A text post and a video share one PostgreSQL table. Quarkus REST returns the same posts in three JSON views. Compare the video in the feed with the response for that video alone. Both include `"type":"video"` and the same fields for the selected view.

**Use local sample data only.** Anyone can supply `?role=admin`. The parameter lets you compare JSON responses. For a service with real users, authorize access to each record and choose the view from the authenticated identity on the server.

## Run locally

Use JDK 25, a running Podman engine accessible to Testcontainers and curl. The Maven wrapper downloads Maven 3.9.16. The project pins Quarkus 4.0.2.1.

From this directory, start dev mode.

```sh
./mvnw quarkus:dev
```

With no datasource URL configured, Dev Services starts PostgreSQL. Leave the URL unset. The `dev` and `test` profiles drop and recreate the schema and load the two posts from [data.sql](src/main/resources/data.sql). Never point either profile at a database you want to keep.

In another terminal, try each view.

```sh
curl -sS 'http://localhost:8080/api/content'
curl -sS 'http://localhost:8080/api/content?role=subscriber'
curl -sS 'http://localhost:8080/api/content?role=admin'
curl -sS 'http://localhost:8080/api/content/2?role=admin'
curl -i 'http://localhost:8080/api/content/999'
```

- **Public** returns a text post with ID 1 and a video with ID 2. A missing or unknown role selects this view.
- **Subscriber** adds `views` and `adRevenue` to both posts. The video also has `bitrate` and an illustrative `fileSize` of `3000 MB`.
- **Admin** adds `"fsk":"12"` to the subscriber view of the video.

Role names are case-insensitive. An unknown ID returns HTTP 404 with `{"error":"Content not found"}`. Press Ctrl+C to stop dev mode.

## Build and test

Keep Podman running and run the following command from this directory.

```sh
./mvnw verify
```

Maven builds the JVM application and runs three HTTP tests in Quarkus test mode and the same three against the packaged application using the test profile. The tests compare complete JSON objects, so an extra field in the public view also fails the build.

## How the API chooses fields

[Views.java](src/main/java/com/example/json/Views.java) defines which interfaces each view extends. [Content.java](src/main/java/com/example/entity/Content.java) explicitly includes the ID in the public view. [ContentResource.java](src/main/java/com/example/resource/ContentResource.java) gives the Jackson 3 writer a `TypeReference<List<Content>>` for the feed. That element type lets Jackson apply the same subtype information it uses for a single post.
