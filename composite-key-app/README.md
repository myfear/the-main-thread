# Composite keys with Hibernate ORM and Panache

Two students take CS101. One of them also takes MA201. Use the REST API to change a grade or remove an enrollment by passing both the student ID and the course code.

Read [Composite Keys in Quarkus: Building Smarter IDs with Hibernate and Panache](https://www.the-main-thread.com/p/quarkus-composite-keys-hibernate-panache).

## Build and test

Use JDK 25 and a shell with `curl` for the HTTP examples. Run the commands from `composite-key-app/`. The Maven wrapper downloads Maven 3.9.16 on first use. The project imports the Quarkus 4.0.2.1 platform BOM.

```bash
./mvnw -version
./mvnw clean verify
```

Check that Maven reports Java 25. The eight tests use port 8182 and an in-memory H2 database. They check record equality, the two primary key columns in JDBC metadata, a duplicate SQL insert, and the HTTP operations below. Each HTTP test starts with the same three rows.

## Run in dev mode

```bash
./mvnw quarkus:dev -Ddebug=false
```

Quarkus listens on port 8181. Hibernate creates the table and loads `src/main/resources/data.sql`. Dev and test each use a separate in-memory database. You don't need a database server or a container runtime.

In a second terminal, run the requests in order. The first list contains S001/CS101 (85), S001/MA201 (92), and S002/CS101 (78).

```bash
base=http://localhost:8181/enrollments
curl -i "$base"
curl -i "$base/S001/CS101"
```

Send flat JSON with `studentId`, `courseCode`, and an integer `grade`. Responses group the two identifiers under `id`. The first POST returns 201. Reusing an existing pair returns 409 and leaves the grade at 85.

```bash
curl -i -X POST "$base" -H 'Content-Type: application/json' \
  -d '{"studentId":"S003","courseCode":"PH301","grade":95}'
curl -i "$base/S003/PH301"
curl -i -X POST "$base" -H 'Content-Type: application/json' \
  -d '{"studentId":"S001","courseCode":"CS101","grade":70}'
curl -i "$base/S001/CS101"
```

A PUT requires both identifiers to match the URL. Each mismatch returns 400 and leaves all four rows unchanged.

```bash
curl -i -X PUT "$base/S001/CS101" -H 'Content-Type: application/json' \
  -d '{"studentId":"S001","courseCode":"MA201","grade":60}'
curl -i -X PUT "$base/S001/CS101" -H 'Content-Type: application/json' \
  -d '{"studentId":"S002","courseCode":"CS101","grade":60}'
curl -i "$base"
```

The matching PUT returns 200 with grade 90. The other course and the other student keep grades 92 and 78.

```bash
curl -i -X PUT "$base/S001/CS101" -H 'Content-Type: application/json' \
  -d '{"studentId":"S001","courseCode":"CS101","grade":90}'
curl -i "$base/S001/MA201"
curl -i "$base/S002/CS101"
```

The DELETE returns 204 with an empty body. Reading the deleted pair returns 404. S001/CS101 returns 90. A repeated DELETE or a matching PUT on a missing pair also returns 404.

```bash
curl -i -X DELETE "$base/S002/CS101"
curl -i "$base/S002/CS101"
curl -i "$base/S001/CS101"
curl -i "$base"
```

## Reset the example

Press Ctrl+C in the dev terminal and start dev mode again to restore the three rows. If the first POST returns 409 on a second run, the previous run already added S003/PH301. Stop dev mode before running a clean build.

The primary key enforces one enrollment per student and course. The POST check returns 409 for an existing row. Concurrent requests can both pass the check before either commits. H2 enforces uniqueness, but this example doesn't translate a race at commit into a 409.

The database URLs and destructive schema creation apply only to dev and test. SQL logging applies only to dev. Running the packaged application in production would require a datasource and a provisioned schema.
