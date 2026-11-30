# Quarkus Extensions and Technologies - Style Guide

## Purpose
This guide ensures consistent naming, capitalization, and formatting of Quarkus extensions, related technologies, and technical terms used throughout the documentation.

## Quarkus Core

### Product Names
- **Quarkus**: Always capitalize (not "quarkus")
- **Quarkus CLI**: All caps for CLI
- **Dev Mode**: Capitalize both words when referring to Quarkus development mode
- **Dev Services**: Capitalize both words
- **Dev UI**: Capitalize both words

### Quarkus Concepts
- **extension**: lowercase when used generically
- **Quarkus extension**: capitalize Quarkus, lowercase extension
- **build time**: two words (not "buildtime")
- **runtime**: one word (noun/adjective)
- **native image**: lowercase both words
- **native compilation**: lowercase both words
- **GraalVM**: capitalize as shown (not "Graal VM" or "graalvm")

## Quarkus Extensions

### Format Convention
- Extension names in prose: lowercase with hyphens (e.g., `quarkus-rest`)
- Extension names in code/Maven: `Constant width` format
- Extension display names: Follow official Quarkus documentation capitalization

### Core Extensions
- `quarkus-rest`: Quarkus REST extension
- `quarkus-rest-jackson`: Quarkus REST with Jackson
- `quarkus-hibernate-orm`: Hibernate ORM extension
- `quarkus-hibernate-orm-panache`: Hibernate ORM with Panache
- `quarkus-jdbc-postgresql`: PostgreSQL JDBC driver
- `quarkus-smallrye-openapi`: SmallRye OpenAPI extension
- `quarkus-smallrye-health`: SmallRye Health extension
- `quarkus-oidc`: OpenID Connect extension
- `quarkus-keycloak-authorization`: Keycloak Authorization extension
- `quarkus-container-image-podman`: Podman container image extension
- `quarkus-container-image-jib`: Jib container image extension
- `quarkus-kubernetes`: Kubernetes extension
- `quarkus-kubernetes-config`: Kubernetes Config extension

### Extension Naming in Text
When referring to extensions in prose:
- First mention: "the Quarkus REST extension (`quarkus-rest`)"
- Subsequent mentions: "REST" or "the extension"
- Avoid: "the quarkus-rest extension" (redundant)

## Related Technologies

### Java Ecosystem
- **Java**: Always capitalize
- **Java 21**: Use specific version numbers (this book uses Java 21 LTS)
- **Java 17**: Also supported (previous LTS version)
- **JDK**: All caps (Java Development Kit)
- **JVM**: All caps (Java Virtual Machine)
- **Maven**: Capitalize
- **Gradle**: Capitalize
- **pom.xml**: lowercase, `constant width`
- **build.gradle**: lowercase, `constant width`

### Jakarta EE / MicroProfile
- **Jakarta EE**: Capitalize both, space between
- **Jakarta EE 10**: Include version when relevant
- **JAX-RS**: All caps with hyphen
- **CDI**: All caps (Contexts and Dependency Injection)
- **JPA**: All caps (Jakarta Persistence API)
- **Bean Validation**: Capitalize both words
- **MicroProfile**: One word, capitalize M and P
- **MicroProfile Config**: Capitalize Config
- **MicroProfile Health**: Capitalize Health
- **MicroProfile Metrics**: Capitalize Metrics

### Hibernate & Panache
- **Hibernate ORM**: Capitalize both, ORM in caps
- **Hibernate**: Capitalize (not "hibernate")
- **Panache**: Capitalize (not "panache")
- **PanacheEntity**: `Constant width`, capitalize both parts
- **PanacheRepository**: `Constant width`, capitalize both parts
- **Active Record pattern**: Capitalize first letters
- **Repository pattern**: Capitalize first letters

### REST & API
- **REST**: All caps (Representational State Transfer)
- **RESTful**: Capitalize REST, lowercase ful
- **REST API**: All caps REST, caps API
- **Quarkus REST**: Capitalize as shown (not "QREST" or any other accronyms)
- **JAX-RS**: All caps with hyphen
- **JSON**: All caps (JavaScript Object Notation)
- **OpenAPI**: One word, capitalize O and A
- **OpenAPI 3.0**: Include version when relevant
- **Swagger UI**: Capitalize both words

### Security
- **Keycloak**: Capitalize (not "KeyCloak" or "keycloak")
- **OAuth 2.0**: Capitalize O, include version
- **OpenID Connect**: Capitalize all three words (can abbreviate as OIDC after first use)
- **OIDC**: All caps (after expanding on first use)
- **JWT**: All caps (JSON Web Token)
- **RBAC**: All caps (Role-Based Access Control)
- **role-based access control**: lowercase when spelled out

### Database
- **PostgreSQL**: Capitalize as shown (not "Postgres" or "postgres")
- **JDBC**: All caps (Java Database Connectivity)
- **SQL**: All caps (Structured Query Language)
- **database**: lowercase when used generically
- **datasource**: one word, lowercase

### Container Technologies
- **Podman**: Capitalize (not "podman")
- **Docker**: Capitalize (not "docker")
- **container**: lowercase when used generically
- **container image**: lowercase both words
- **Dockerfile**: One word, capitalize D
- **Containerfile**: One word, capitalize C
- **OCI**: All caps (Open Container Initiative)
- **OCI image**: OCI in caps, image lowercase

### Kubernetes
- **Kubernetes**: Capitalize (not "kubernetes")
- **K8s**: Acceptable abbreviation after first use
- **Minikube**: Capitalize (not "minikube")
- **kubectl**: lowercase, `constant width` when referring to command
- **Pod**: Capitalize when referring to Kubernetes resource
- **Deployment**: Capitalize when referring to Kubernetes resource
- **Service**: Capitalize when referring to Kubernetes resource
- **ConfigMap**: One word, capitalize C and M
- **Secret**: Capitalize when referring to Kubernetes resource
- **Ingress**: Capitalize when referring to Kubernetes resource
- **namespace**: lowercase when used generically
- **YAML**: All caps (YAML Ain't Markup Language)

### Cloud & DevOps
- **cloud-native**: lowercase, hyphenated (adjective)
- **cloud native**: lowercase, two words (noun phrase)
- **DevOps**: Capitalize D and O (not "Devops" or "devops")
- **CI/CD**: All caps with slash
- **microservices**: lowercase, one word
- **microservice architecture**: lowercase

### Observability
- **health check**: lowercase, two words
- **liveness probe**: lowercase both words
- **readiness probe**: lowercase both words
- **startup probe**: lowercase both words
- **metrics**: lowercase
- **Prometheus**: Capitalize
- **Grafana**: Capitalize

## Code Elements

### Annotations
Always use `constant width` with @ symbol:
- `@Path`
- `@GET`, `@POST`, `@PUT`, `@DELETE`
- `@Produces`, `@Consumes`
- `@Inject`
- `@ApplicationScoped`, `@RequestScoped`
- `@Entity`
- `@Transactional`
- `@ConfigProperty`
- `@RolesAllowed`

### Configuration Properties
Always use `constant width`:
- `quarkus.datasource.db-kind`
- `quarkus.http.port`
- `quarkus.oidc.auth-server-url`
- `application.properties`

### Java Classes & Interfaces
Always use `constant width`:
- `String`, `List`, `Map`, `Optional`
- `Response`, `MediaType`
- `EntityManager`, `Session`

## Command-Line Tools

### Format
- Commands in prose: `constant width bold` for user input
- Command names: `constant width` when referring to the tool
- Examples: **`mvn quarkus:dev`**, **`podman build`**, **`kubectl apply`**

### Common Commands
- **`mvn`**: Maven command
- **`./mvnw`**: Maven wrapper
- **`gradle`**: Gradle command
- **`./gradlew`**: Gradle wrapper
- **`quarkus`**: Quarkus CLI command
- **`podman`**: Podman command
- **`kubectl`**: Kubernetes command
- **`minikube`**: Minikube command

## File Extensions & Paths

### Format
Always use *italic* for filenames and paths:
- *pom.xml*
- *application.properties*
- *Dockerfile*
- */src/main/java*
- *target/*

### Common Files
- *pom.xml*: Maven project file
- *build.gradle*: Gradle build file
- *application.properties*: Quarkus configuration
- *application.yml*: Alternative Quarkus configuration
- *Dockerfile*: Container build instructions
- *Containerfile*: Podman-specific container build file

## Version Numbers

### Format
- Include version numbers when first introducing a technology
- Use specific versions for reproducibility
- Format: "Technology X.Y" or "Technology X.Y.Z"

### Examples
- Quarkus 3.30.5 (or later)
- Java 21 (LTS version used in this book)
- Java 17 (also supported)
- Jakarta EE 10
- OpenAPI 3.0
- Kubernetes 1.28

## Acronyms & Abbreviations

### First Use Rule
- Expand acronyms on first use in each chapter
- Exception: Very common terms (API, HTTP, URL, JSON) don't need expansion
- Format: "Full Name (ACRONYM)" then use ACRONYM thereafter

### Common Acronyms (No Expansion Needed)
- API, REST, HTTP, HTTPS, URL, JSON, XML, HTML, CSS
- JVM, JDK, JRE
- SQL, JDBC
- CLI, UI, UX

### Expand on First Use
- CDI (Contexts and Dependency Injection)
- JPA (Jakarta Persistence API)
- OIDC (OpenID Connect)
- RBAC (Role-Based Access Control)
- ORM (Object-Relational Mapping)
- DTO (Data Transfer Object)

## Common Mistakes to Avoid

### Incorrect → Correct
- "quarkus" → "Quarkus"
- "postgres" → "PostgreSQL"
- "kubernetes" → "Kubernetes"
- "docker" → "Docker" (when referring to the product)
- "KeyCloak" → "Keycloak"
- "buildtime" → "build time"
- "ConfigMaps" → "ConfigMaps" (already correct, but note the capital M)
- "Graal VM" → "GraalVM"
- "micro-services" → "microservices"

## Usage Examples

### Good Examples
✅ "We'll use the Quarkus REST extension (`quarkus-rest`) to build our REST API."

✅ "Quarkus integrates with Keycloak for OpenID Connect (OIDC) authentication."

✅ "Add the `quarkus-hibernate-orm-panache` extension to your *pom.xml* file."

✅ "Run **`mvn quarkus:dev`** to start Dev Mode."

✅ "The `@Transactional` annotation ensures database consistency."

### Poor Examples
❌ "We'll use the quarkus-rest extension to build our rest api."

❌ "Quarkus integrates with KeyCloak for OIDC authentication." (expand OIDC first)

❌ "Add the Quarkus Hibernate ORM Panache extension to your pom.xml file." (use code format)

❌ "Run mvn quarkus:dev to start dev mode." (use bold for commands, capitalize Dev Mode)

❌ "The @Transactional annotation ensures database consistency." (use code format)

## When in Doubt

1. Check the official Quarkus documentation: https://quarkus.io/guides/
2. Check the official project website for the technology
3. Use the capitalization shown in Maven coordinates
4. Prefer the format used in official documentation over common usage
5. Be consistent within the document

## Updates

This guide should be updated when:
- New Quarkus extensions are introduced in the documentation
- Official naming conventions change
- New technologies are added to the project