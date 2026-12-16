# Build and measure a shipping quote service in Quarkus and Spring Boot

How much CPU time does it take to tell a customer that shipping a parcel to Munich costs 549 cents? Build a single Java calculator, put it behind two HTTP endpoints and check both the answer and how each server got there. Then follow one request through the load generator and inspect the server threads with JDK Flight Recorder (JFR).

This is the hands-on companion to [How to Fail a Benchmark With 300,001 Correct Answers](https://www.the-main-thread.com/p/quarkus-spring-boot-java-framework-cpu).

- To build both applications from scratch, keep the directory containing this guide. You’ll copy the load generator from it later.
- To use the finished applications, open a terminal in the directory containing this guide, run `./mvnw verify` and skip to [Check both servers under load](#check-both-servers-under-load). The [README](README.md) also has the commands to run the services individually.

## Check the prerequisites

Use JDK 25, a POSIX shell, `tar` and `curl`. The optional spacing exercise uses `awk`. For the build from scratch, install the [Quarkus CLI](https://quarkus.io/guides/cli-tooling). The example uses Quarkus 4.0.2 and Spring Boot 4.2.0. The CLI supplies the Maven wrapper. Allow access to Maven repositories for the first build.

You can build both services and try the endpoints on your machine without containers. For the measurements, use [Podman](https://podman.io/docs/installation) on Linux with cgroup v2, CPUs 0 through 7 available for assignment and more than 2 GiB of free memory. On macOS, start an eight-vCPU Podman machine first. The launcher pulls a pinned Temurin 25 image on first use.

## How much to send a parcel to Munich?

A customer wants to send a 1.8 kg parcel to 80331 in Munich. It has to get there within two days, and the shop has negotiated rates with five carriers. We need the cheapest service that gets the parcel there on time.

Here’s what the shop sends in a `POST` to `/quotes`.

```json
{"postalCode":"80331","weightGrams":1800,"maxDeliveryDays":2}
```

Two carriers happen to offer the same price for this parcel. To make sure the customer gets the same answer every time, we’ll take the one that delivers sooner. When that’s a tie too, we’ll sort by carrier and then by service name. Both applications return this quote.

```json
{"carrier":"SwiftShip","service":"STANDARD","priceCents":549,"deliveryDays":2}
```

We’ll keep all the rates in memory so we can ask for a few million quotes without making a single call to a shipping company.

## Start with an empty directory

Open a terminal in the directory containing this guide. Save its path in `companion` and create a fresh sibling directory for the two applications. Keep this terminal open for the build and the measurements.

```sh
companion=$(pwd)
mkdir ../quote-lab && cd ../quote-lab
```

Check that you’re in the new `quote-lab` directory. The Quarkus CLI creates the first application. Move the wrapper up one directory so Maven can build the calculator and both applications together.

```sh
quarkus create app com.themainthread:quarkus-app:1.0.0-SNAPSHOT \
  -P=io.quarkus.platform:quarkus-bom:4.0.2 --java=25 \
  --no-code --no-dockerfiles -x=rest-jackson
mv quarkus-app/.mvn quarkus-app/mvnw quarkus-app/mvnw.cmd .
mkdir -p quote-core/src/main/java/com/themainthread/quote
mkdir -p quarkus-app/src/main/java/com/themainthread/quarkus
mkdir -p spring-app/src/main/java/com/themainthread/spring
```

Create `pom.xml` in that directory. The only job of this project is to tell Maven which modules to build together. Maven builds the shared JAR once, and Quarkus and Spring Boot each manage their own dependencies.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.themainthread</groupId>
    <artifactId>framework-cpu</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>
    <modules>
        <module>quote-core</module>
        <module>quarkus-app</module>
        <module>spring-app</module>
    </modules>
</project>
```

Create `quote-core/pom.xml`. The calculator needs only the JDK.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.themainthread</groupId>
    <artifactId>quote-core</artifactId>
    <version>1.0.0-SNAPSHOT</version>

    <properties>
        <maven.compiler.release>25</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    </properties>

    <build>
        <plugins>
            <plugin>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.16.0</version>
            </plugin>
        </plugins>
    </build>
</project>
```

## Pick the cheapest rate

Put the next three files in `quote-core/src/main/java/com/themainthread/quote`. Use a string for the postal code. With 80331 it makes no difference, but converting 01067 to a number loses the leading zero.

**QuoteRequest.java**

```java
package com.themainthread.quote;

public record QuoteRequest(String postalCode, int weightGrams, int maxDeliveryDays) {
}
```

**Quote.java**

```java
package com.themainthread.quote;

public record Quote(String carrier, String service, int priceCents, int deliveryDays) {
}
```

For the rate calculation we only need the first two digits of the postal code. That gives us 100 regions. Multiply those by five carriers, four services per carrier and five weight limits per service and we end up with 10,000 rates. The carriers and their prices are made up. The formula in `buildRates()` makes sure we start with exactly the same list every time.

Have a look at the first check inside the loop in `quote()`. For a parcel going to Munich, it lets us skip 9,900 rates as soon as we see that the region isn’t 80. Of course, the only way we find those 100 rates is by looking at all 10,000 of them.

**Pricing.java**

```java
package com.themainthread.quote;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class Pricing {
    private static final Pattern POSTAL_CODE = Pattern.compile("[0-9]{5}");
    private static final Comparator<Rate> CHEAPEST = Comparator.comparingInt(Rate::baseCents)
            .thenComparingInt(rate -> rate.service().days())
            .thenComparing(Rate::carrier)
            .thenComparing(rate -> rate.service().name());

    private final List<Rate> rates = buildRates();

    public Pricing(String strategy) {
        if (!"scan".equals(strategy)) {
            throw new IllegalArgumentException("Unknown pricing strategy: " + strategy);
        }
    }

    public Optional<Quote> quote(QuoteRequest request) {
        if (request == null || request.postalCode() == null || !POSTAL_CODE.matcher(request.postalCode()).matches()
                || request.weightGrams() < 1 || request.maxDeliveryDays() < 1 || request.maxDeliveryDays() > 5) {
            throw new IllegalArgumentException("Expected a five-digit postal code, positive weight and 1 to 5 days");
        }

        int prefix = Integer.parseInt(request.postalCode(), 0, 2, 10);
        List<Rate> candidates = rates;
        Rate best = null;
        for (Rate rate : candidates) {
            if (rate.prefix() != prefix || request.weightGrams() > rate.maxGrams()
                    || rate.service().days() > request.maxDeliveryDays()) {
                continue;
            }
            if (best == null || CHEAPEST.compare(rate, best) < 0) {
                best = rate;
            }
        }
        if (best == null) {
            return Optional.empty();
        }

        // All carriers charge the same surcharge per started kilogram.
        int surcharge = 25 * Math.ceilDiv(request.weightGrams(), 1_000);
        return Optional.of(new Quote(best.carrier(), best.service().name(), best.baseCents() + surcharge,
                best.service().days()));
    }

    private static List<Rate> buildRates() {
        List<String> carriers = List.of("ZipPost", "ParcelHop", "RoadRunner", "BoxLine", "SwiftShip");
        List<Service> services = List.of(new Service("EXPRESS", 1, 300), new Service("STANDARD", 2, 0),
                new Service("ECONOMY", 3, -50), new Service("SAVER", 5, -75));
        List<Integer> weightLimits = List.of(500, 2_000, 5_000, 10_000, 20_000);
        List<Rate> rates = new ArrayList<>();
        for (int prefix = 0; prefix < 100; prefix++) {
            for (int carrier = 0; carrier < carriers.size(); carrier++) {
                int zoneFee = 40 * ((prefix + carrier) % 4);
                for (Service service : services) {
                    for (int limit : weightLimits) {
                        int base = 399 + zoneFee + service.feeCents() + limit / 20;
                        rates.add(new Rate(prefix, carriers.get(carrier), service, limit, base));
                    }
                }
            }
        }
        return List.copyOf(rates);
    }

    private record Service(String name, int days, int feeCents) {
    }

    private record Rate(int prefix, String carrier, Service service, int maxGrams, int baseCents) {
    }
}
```

Let’s do the calculation once by hand. Our 1,800 grams put the parcel in the weight band that ends at 2,000 grams. For standard delivery to region 80, both ZipPost and SwiftShip start at 399 cents and add 100 cents for that weight band. We pay another 25 cents for each kilogram or part of one, so that’s 50 cents on top. That gets us to 549 cents, and SwiftShip comes first alphabetically.

Change the deadline to one day and standard delivery drops out. That’s why we check the delivery time before we start comparing prices.

## Expose the calculator with Quarkus

Add the following dependency inside the project’s `<dependencies>` in `quarkus-app/pom.xml`. There’s a second list inside `<dependencyManagement>` that imports the Quarkus platform. Leave that one alone.

```xml
<dependency>
    <groupId>com.themainthread</groupId>
    <artifactId>quote-core</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

In `quarkus-app/src/main/java/com/themainthread/quarkus`, add three files. Both applications read the same system property to select the pricing algorithm. For now the only choice is `scan`, the loop we just wrote.

**PricingConfig.java**

```java
package com.themainthread.quarkus;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "pricing")
public interface PricingConfig {
    @WithDefault("scan")
    String strategy();
}
```

**PricingBeans.java**

```java
package com.themainthread.quarkus;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import com.themainthread.quote.Pricing;

import io.quarkus.runtime.Startup;

class PricingBeans {
    @Produces
    @Singleton
    @Startup
    Pricing pricing(PricingConfig config) {
        return new Pricing(config.strategy());
    }
}
```

The producer gives us a place to read the configuration and construct a `Pricing` instance without introducing any CDI annotations into the calculator. With `@Startup`, Quarkus calls the producer when it starts up, so the first customer doesn’t have to wait for us to build the list of rates.

**QuoteResource.java**

```java
package com.themainthread.quarkus;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jboss.resteasy.reactive.RestResponse;

import com.themainthread.quote.Pricing;
import com.themainthread.quote.Quote;
import com.themainthread.quote.QuoteRequest;

@Path("/quotes")
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class QuoteResource {
    private final Pricing pricing;

    public QuoteResource(Pricing pricing) {
        this.pricing = pricing;
    }

    @POST
    public RestResponse<Quote> quote(QuoteRequest request) {
        try {
            return pricing.quote(request).map(RestResponse::ok).orElseGet(RestResponse::notFound);
        } catch (IllegalArgumentException invalid) {
            return RestResponse.status(RestResponse.Status.BAD_REQUEST);
        }
    }
}
```

There are two different ways to come away without a quote. A weight of zero makes the request invalid, so we return a 400. A parcel weighing 20,001 grams is a perfectly reasonable thing to ship, but none of our carriers offers a rate for it. In that case we return a 404.

## Use the same JAR from Spring Boot

Create `spring-app/pom.xml`. The [Spring MVC starter](https://docs.spring.io/spring-boot/tutorial/first-application/index.html) brings in the embedded Tomcat server. The Spring Boot Maven plugin packages the application so you can start it with `java -jar`.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>4.2.0</version>
        <relativePath/>
    </parent>
    <groupId>com.themainthread</groupId>
    <artifactId>spring-app</artifactId>
    <version>1.0.0-SNAPSHOT</version>

    <properties>
        <java.version>25</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>com.themainthread</groupId>
            <artifactId>quote-core</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webmvc</artifactId>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

Add the next two files in `spring-app/src/main/java/com/themainthread/spring`. Look at the `@Bean` method in the first one. It does the same job as the CDI producer, right down to the default value for `pricing.strategy`.

**QuoteApplication.java**

```java
package com.themainthread.spring;

import com.themainthread.quote.Pricing;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class QuoteApplication {
    public static void main(String[] args) {
        SpringApplication.run(QuoteApplication.class, args);
    }

    @Bean
    Pricing pricing(@Value("${pricing.strategy:scan}") String strategy) {
        return new Pricing(strategy);
    }
}
```

**QuoteController.java**

```java
package com.themainthread.spring;

import com.themainthread.quote.Pricing;
import com.themainthread.quote.Quote;
import com.themainthread.quote.QuoteRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
class QuoteController {
    private final Pricing pricing;

    QuoteController(Pricing pricing) {
        this.pricing = pricing;
    }

    @PostMapping("/quotes")
    ResponseEntity<Quote> quote(@RequestBody QuoteRequest request) {
        return ResponseEntity.of(pricing.quote(request));
    }

    @ExceptionHandler({ IllegalArgumentException.class, HttpMessageNotReadableException.class })
    ResponseEntity<Void> invalidRequest() {
        return ResponseEntity.badRequest().build();
    }
}
```

The controller calls the same `pricing.quote(request)` we used in Quarkus. `ResponseEntity.of` turns an empty `Optional` into the 404 we need for the overweight parcel. The exception handler takes care of the 400, including the case where Spring can’t read the request body.

## Send the same parcel twice

Build all three modules and start Quarkus.

```sh
./mvnw package
java -jar quarkus-app/target/quarkus-app/quarkus-run.jar
```

Open a second terminal in `quote-lab` and start Spring Boot on port 8081. Leave both servers running for the next check.

```sh
java -Dserver.port=8081 -jar spring-app/target/spring-app-1.0.0-SNAPSHOT.jar
```

Use a third terminal for the client.

```sh
for port in 8080 8081; do
  curl -fsS -w '\n' "http://localhost:$port/quotes" \
    -H 'Content-Type: application/json' \
    -d '{"postalCode":"80331","weightGrams":1800,"maxDeliveryDays":2}'
done
```

Check that both responses show the same 549-cent quote. Now try the two ways to leave without a price. The following requests print the HTTP status code and the size of the response body.

```sh
for port in 8080 8081; do
  for grams in 0 20001; do
    curl -sS -o /dev/null -w "$port $grams %{http_code} %{size_download}\n" \
      "http://localhost:$port/quotes" \
      -H 'Content-Type: application/json' \
      -d "{\"postalCode\":\"80331\",\"weightGrams\":$grams,\"maxDeliveryDays\":2}"
  done
done
```

Expect an empty response in each case.

```text
8080 0 400 0
8080 20001 404 0
8081 0 400 0
8081 20001 404 0
```

Stop both servers with Ctrl+C. Return to the first terminal in `quote-lab`. From here on, the launcher starts one server at a time.

## Index the rates by postal region

Before we start the longer run, let’s do something about those 9,900 rates we keep discarding. We already know which region a rate belongs to when we build the list. Group the rates by region at startup and the first two digits of 80331 take us straight to the 100 rates we need for Munich.

In `Pricing.java`, add two imports.

```java
import java.util.Map;
import java.util.stream.Collectors;
```

Keep the `rates` field. Add the map immediately after it and replace the constructor.

```java
private final Map<Integer, List<Rate>> byPrefix;

public Pricing(String strategy) {
    byPrefix = switch (strategy) {
        case "scan" -> Map.of();
        case "indexed" -> rates.stream().collect(Collectors.groupingBy(Rate::prefix));
        default -> throw new IllegalArgumentException("Unknown pricing strategy: " + strategy);
    };
}
```

Inside `quote()`, replace `List<Rate> candidates = rates;` with this line.

```java
List<Rate> candidates = byPrefix.getOrDefault(prefix, rates);
```

Pass `-Dpricing.strategy=indexed` before `-jar` to select the index. Leave it out and the empty map sends us back to the full list. Either way, we go through exactly the same loop and apply the same rules for choosing a carrier.

We’ve moved some of the calculation to startup and we’re keeping an extra map and lists of references in memory for the life of the application. We’ll start measuring after warmup, so the numbers we’re about to compare leave out the cost of building that index.

## Add the measurement module

Copy just the measurement sources, configuration and launchers from the companion. If you opened a new shell, first set `companion` to the absolute path of the directory containing this guide.

```sh
(cd "$companion" && tar cf - measure measure-open measure-suite \
  measurement/pom.xml measurement/src measurement/cpu.jfc \
  measurement/client.jfc measurement/Containerfile.observer) | tar xf -
chmod +x measure measure-open measure-suite
```

In `quote-lab/pom.xml`, add `<module>measurement</module>` immediately after `<module>spring-app</module>`. Build the four modules together.

```sh
./mvnw verify
```

Maven now builds the two applications with both search strategies, runs the measurement module’s tests and copies Hyperfoil and its runtime dependencies into `measurement/target/hyperfoil-0.30.0`. The complete project also includes tests for the calculator and the application endpoints. To run those tests, use `./mvnw verify` in the original companion directory.

## Check both servers under load

Run every remaining command from the root of the project you built. Use a fresh output directory for each experiment. Leave the machine awake and otherwise idle. Run the suites one at a time.

```sh
./measure check results/check
cat results/check/report.md
```

Look for two rows marked `ok`. The check runs the indexed Quarkus worker and Spring MVC at 1,000 requests per second for five measured seconds each.

Before warmup, `Traffic.java` sends the Munich example and another 1,023 requests generated with a fixed seed. It also checks the empty 400 and 404 responses. During the run the client cycles through the valid requests and checks every response byte for byte against the answer from the original scan. A bug in the surcharge calculation can give you the same wrong answer on both sides. That’s why we calculated the 549 cents by hand.

Look at `measure-open` before starting a longer test. It gives each JVM a fixed 512 MiB heap and G1. The server and client run in separate containers. The server has no external network interface. Hyperfoil joins its network namespace and connects to `127.0.0.1:8080`. It also shares the PID namespace so it can read the CPU time of the server process.

The server gets CPU 0, CPUs 0–1 or CPUs 0–3. Hyperfoil gets CPUs 4–7. Inside a virtual machine these assignments keep the processes on separate guest CPUs. Other processes and host scheduling can still affect your results.

## Build the three additional variants

Keep the original packages. The next three builds use separate directories under `target` so you can switch between variants without rebuilding. Running `./mvnw clean` at the project root deletes those copies, including edits to the source files in them.

### Keep the quote on the Quarkus event loop

[Quarkus REST](https://quarkus.io/guides/rest/#execution-model-blocking-non-blocking) reads the request on an I/O thread and, with the method signature we’ve used, hands the call to `quote()` to a worker thread.

Our resource returns a `RestResponse<Quote>` directly. A blocking call to a database fits behind that method signature just as easily as the lookup we wrote. A worker frees the I/O thread to look after other connections while such a call waits. Our indexed search, however, checks at most 100 rates in memory. Give the thread that already has the request a chance to finish the job.

```sh
mkdir -p target/event-loop
tar cf - pom.xml */pom.xml quote-core/src quarkus-app/src | (cd target/event-loop && tar xf -)
```

Open `target/event-loop/quarkus-app/src/main/java/com/themainthread/quarkus/QuoteResource.java`. Import `io.smallrye.common.annotation.NonBlocking` and add `@NonBlocking` directly below `@POST` on `quote()`. Leave the return type and the method body alone.

With that annotation we’re telling [Quarkus REST to run the method on the I/O thread](https://quarkus.io/guides/rest/#execution-model-blocking-non-blocking). We’ve followed the call all the way down to the list of rates and we know how little there is to do. Keep blocking JDBC calls off that thread. Adding `@NonBlocking` to a method that calls a blocking driver just moves the wait onto the event loop.

Build the copy. Keep the original application for the comparison.

```sh
./mvnw -f target/event-loop/pom.xml -pl quarkus-app -am verify
```

### Try virtual threads in both applications

Consider what changes when you make a synchronous call to a shipping company. Once we’ve sent the postal code and the weight, we have to wait for the other end to send us a price. While a [virtual thread waits for that socket read](https://docs.oracle.com/en/java/javase/25/core/virtual-threads.html), the JVM can take it off the platform thread it’s running on. That frees up the platform thread to serve another customer. The shipping company doesn’t get back to us any sooner, but we can have a lot of requests waiting for an answer at the same time.

Our index has already taken 9,900 rates out of the calculation. A virtual thread has to go through the remaining 100 just like any other thread. And in Quarkus we’re handing the request to another thread again. Go back to the original resource and change just the kind of thread we hand it to.

[Quarkus REST makes this choice at build time](https://quarkus.io/guides/rest-virtual-threads/). Make a fresh copy from the original application. Leave `@NonBlocking` in the event-loop copy, because it takes precedence over the setting we’re about to use.

```sh
mkdir -p target/virtual
tar cf - pom.xml */pom.xml quote-core/src quarkus-app/src | (cd target/virtual && tar xf -)
./mvnw -f target/virtual/pom.xml -pl quarkus-app -am \
  -Dquarkus.rest.blocking.signatures.execution.mode=virtual-thread verify
```

For [Spring Boot](https://docs.spring.io/spring-boot/reference/features/spring-application.html#features.spring-application.virtual-threads) the launcher adds `-Dspring.threads.virtual.enabled=true` before `-jar` for the virtual-thread runs. We get to keep the same Spring MVC application and the same Tomcat server.

### Run the Spring controller on WebFlux

Make a copy of the Spring Boot application and keep the original MVC build. Compare this variant with the Quarkus resource that runs on the event loop.

```sh
mkdir -p target/webflux
tar cf - pom.xml */pom.xml quote-core/src spring-app/src | (cd target/webflux && tar xf -)
```

In `target/webflux/spring-app/pom.xml` replace `spring-boot-starter-webmvc` with `spring-boot-starter-webflux`. That brings in [Reactor Netty in place of Tomcat](https://docs.spring.io/spring-boot/how-to/webserver.html). Now open `QuoteController.java` in the copy. Leave `quote()` alone. [Spring WebFlux supports annotated controllers](https://docs.spring.io/spring-framework/reference/web/webflux/new-framework.html), and we already have the answer by the time we return the `ResponseEntity`. The method we need to change is the one that handles a broken JSON document.

Replace the import of `HttpMessageNotReadableException` with `import org.springframework.web.server.ServerWebInputException;` and use `ServerWebInputException.class` in the `@ExceptionHandler`. A customer who sends us `"heavy"` as the weight gets the same empty 400 response from both applications.

```sh
./mvnw -f target/webflux/pom.xml -pl spring-app -am verify
```

Switching to WebFlux changes both the web framework and the HTTP server. Treat that combination as one variant when you compare the results.

## Check the spacing between requests (optional)

At 10,000 requests per second, the scheduled interval is 100 microseconds. A count of 10,000 for the whole second also permits groups of ten requests arriving every millisecond. To see the spacing, capture consecutive POSTs on Linux loopback.

Build the observer and run the indexed Quarkus event loop and Spring MVC separately. In each call to `measure-open` the last four arguments specify two server CPUs, 10,000 requests per second, 15 seconds of warmup at that rate and ten seconds of measurement. An initial five seconds at 2,000 requests per second precede that warmup.

```sh
podman build -t localhost/quote-observer:1 -f measurement/Containerfile.observer measurement
for app in quarkus-indexed-loop spring-indexed; do
  dir=results/spacing/$app
  TRACE_ARRIVALS=1 ./measure-open "$dir" "$app" 2 10000 15 10
  java -cp measurement/target/classes com.themainthread.measure.Loopback "$dir"
  java -cp measurement/target/classes com.themainthread.measure.ClientProfile "$dir"
  cat "$dir/loopback.properties"
done
```

The observer runs on CPU 3 in the same network namespace as the server. It uses `NET_RAW` to run `tcpdump` on `lo`. The filter looks for TCP payloads that start with `POST /quotes`. Keep `requests.pcap` local. It contains the first 128 bytes of each matching packet and can include part of the HTTP request.

1. In `loopback.properties`, require `verified=true`. The POST count must agree with Hyperfoil’s request count and the number of validated quotes. The reader also checks for duplicate starts and kernel drops.
2. Compare `p10Us`, `p50Us`, `p90Us` and `maxUs` with the scheduled 100 µs. A median close to 100 µs can hide long gaps. Open `loopback-histogram.csv` to see how often gaps of different lengths occurred.
3. Match `maxGapStart` and `maxGapEnd` against `client-events.csv` in the same directory. Check for pauses and compilation during the gap. Overlap gives you a lead to investigate. The packet timestamps only show when a request passed the capture point on loopback. They don’t tell you when the controller began executing.

### Count the requests in each millisecond

The capture is an example of [active benchmarking](https://www.brendangregg.com/activebenchmarking.html). You’ve set the rate in the client. Check the traffic independently while the test runs. The reader writes `loopback-dots.csv` with the offset of every POST in the same eight-millisecond interval, beginning one second into the measurement. Each offset is in nanoseconds from the start of that interval.

```sh
file=results/spacing/spring-indexed/loopback-dots.csv
awk 'NR > 1 { count[int($1 / 1000000)]++ }
     END { for (i = 0; i < 8; i++) printf "%d%s", count[i], (i == 7 ? "\n" : " ") }' "$file"
```

To reproduce the article’s figures, set `file` to the path of `spacing/runs/027-spring-indexed/loopback-dots.csv` in the extracted results and rerun the `awk` command. Repeat with `030-spring-indexed`. The two captures give `0 20 10 10 10 10 0 20` and `10 10 10 10 10 10 10 10`. Both add up to 80. On your own runs, check the counts and the distribution of gaps even when the total matches.

Leave `TRACE_ARRIVALS` unset for the remaining suites. The inline assignment in the loop enables capture for that invocation only.

## Make sure the client can keep up

Hyperfoil 0.30.0 uses a [constant-rate phase](https://hyperfoil.io/docs/user-guide/benchmark/phases/) with variance disabled. Each arrival starts its own session with one POST. A slow response to one customer leaves the client free to send the next parcel, provided it has an available connection.

In `measurement/src/main/java/com/themainthread/measure/OpenLoad.java`, three event loops share a pool of 768 HTTP/1.1 connections with at most one outstanding request per connection. Reaching the limit of 2,048 sessions fails a phase. The launcher sets `-Dserver.tomcat.max-keep-alive-requests=-1` for both MVC modes to allow connection reuse throughout the run.

Try twice the rate planned for the comparison.

```sh
./measure probe results/probe
cat results/probe/report.md
```

Look for two rows marked `ok`. One uses the indexed Quarkus worker on one vCPU, the other the event loop on four. Each schedules 20,000 quotes per second for ten measured seconds. Check the request counts, connection waits, pacing, client CPU and server CPU before continuing. A successful probe tells you the client sustained this rate on those two paths. Finding the maximum rate for any of the applications requires a separate experiment.

## Measure server CPU per validated quote

Allow about 36 minutes for the comparison. Every trial starts fresh JVMs, verifies the responses, runs for five seconds at 2,000 requests per second and another 20 at 10,000. The client waits for the warmup replies, then schedules 10,000 requests per second for 30 seconds. The client records its own JVM activity throughout. Server profiling is off.

```sh
./measure comparison results/comparison
cat results/comparison/report.md
```

`measure-suite` varies the order across three rounds. Each round tests the two scans and six indexed configurations on two server vCPUs. It also compares the indexed Quarkus worker and event loop on one and four vCPUs. That’s 36 trials. Compare the same round and CPU allocation in `results/comparison/summary.csv`.

A flagged suite exits with a nonzero status. Read `report.md` and `runs.csv` anyway. Each group needs all three accepted rounds for a median. Keep the failed rows so you can explain what happened. Check the [acceptance criteria in the README](README.md#read-the-results) before drawing conclusions.

### Check the resource limits

Look at a single trial. The directory name identifies round one, two server vCPUs and the indexed Quarkus worker.

```sh
dir=results/comparison/runs/1-2-quarkus-indexed
cat "$dir/run.properties"
cat "$dir/cpu-before.properties" "$dir/cpu-after.properties"
```

Use the [USE Method](https://www.brendangregg.com/usemethod.html) to check utilization, saturation and errors for each resource on both sides. These files cover part of that investigation. Record an unavailable measurement as unknown.

- Check CPU utilization for each JVM against the number of vCPUs it can use. Inspect the effective CPU sets and the changes in pressure and throttling counters for signs of contention.
- For the HTTP connection pool, `peakSessions` counts sessions and cannot tell you how many connections were busy. Check `blockedNanos` for time spent waiting for a connection. It sums waits across requests, so overlapping waits can add up to more than the elapsed time. The comparison requires zero connection wait during measurement.
- Check session limits, timeouts, connection errors and invalid responses. A client with plenty of CPU to spare can run out of connections. Correct responses alone won’t tell you how long the client queued them.

### Recalculate one row

Here are five properties from one accepted trial. Use your own counts for the calculation.

```properties
planned=300000
successes=300003
processNanos=14350000000
clientNanos=8060000000
elapsedNanos=30002065029
```

The client reads [server process CPU time](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.Info.html#totalCpuDuration()) on either side of the measured phase, including the time to drain outstanding responses. The phase ends on a timer, so the final request count can differ slightly from the plan.

Divide `processNanos` by 1,000 and then by `successes`. In this example, 14.35 CPU seconds divided by 300,003 quotes gives **47.8 microseconds of server CPU per validated quote**. Check your answer against `totalMicros` in `runs.csv`. Divide the same server CPU time by `elapsedNanos` and the number of server vCPUs to get the fraction of available CPU used. The client consumed 8.06 CPU seconds on its own CPUs. Keep those separate.

### Inspect a delay in the generator

The HTTP request is the first step of each session. In `OpenLoad.java`, `plugin.ergonomics().compensateInternalLatency(true)` starts Hyperfoil’s response timer at the scheduled session start. The status handler verifies that timestamp. A late start therefore contributes to the latency percentiles. Keep those percentiles out of a server ranking.

The client also measures the delay between each session’s own deadline and the start of request body preparation. On three event loops, a later parcel can overtake an earlier one. This individual delay and the gap between consecutive POSTs answer different questions.

```sh
grep -E '^(pacing99Ms|pacingMaxMs|latestDue|latestPrepared|clockMismatches)=' "$dir/run.properties"
cat "$dir/client-metrics.properties"
head "$dir/client-events.csv"
```

For an accepted trial, `clockMismatches` is zero. Compare `latestDue` and `latestPrepared` with the events in `client-events.csv`. `clientLateGcPauseMs`, `clientLateSafepointMs` and `clientLateCompilationMs` summarize the overlaps with the largest delay. A garbage collection pause can fall inside a safepoint. The compiler can run alongside application threads. Adding all three durations together overstates the evidence for a pause.

If `runs.csv` flags a `clock-step`, the wall clock and monotonic clock disagreed by more than 100 ms. The analyzer skips the timeline for that trial. Inspect `start`, `end` and `elapsedNanos` in `run.properties`.

## Find the threads that priced the parcel

Set aside about six minutes for the separate server profiles. JDK 25 provides an [experimental CPU-time sampler on Linux](https://docs.oracle.com/en/java/javase/25/migrate/significant-changes-jdk-25.html). The launcher passes `-XX:StartFlightRecording=name=quotes,settings=measurement/cpu.jfc,filename=/results/recording.jfr,dumponexit=true` to each server JVM in this suite. Inspect the supplied `measurement/cpu.jfc`.

```xml
<?xml version="1.0" encoding="UTF-8"?>
<configuration version="2.0" label="Framework CPU" description="Sample Java thread CPU time" provider="The Main Thread">
    <event name="jdk.CPUTimeSample">
        <setting name="enabled">true</setting>
        <setting name="throttle">10ms</setting>
        <setting name="stackTrace">true</setting>
    </event>
    <event name="jdk.CPUTimeSamplesLost">
        <setting name="enabled">true</setting>
    </event>
    <event name="jdk.DataLoss">
        <setting name="enabled">true</setting>
    </event>
</configuration>
```

`10ms` refers to CPU time on a thread. A single thread can handle many requests between two samples. Start the eight two-vCPU configurations with both recorders on.

```sh
./measure profiles results/profiles
cat results/profiles/report.md
```

Each configuration runs once, with five seconds at 2,000 requests per second, 15 seconds at 10,000 and 20 measured seconds at 10,000. Keep these profiles separate from the comparison.

Inspect `exampleThread`, `quotePlatform`, `quoteVirtual` and `quoteMissing` in `results/profiles/runs.csv`. For every sampled stack containing the resource, controller or calculator’s `quote` method, the analyzer asks [whether the recorded thread is virtual](https://docs.oracle.com/en/java/javase/25/docs/api/jdk.jfr/jdk/jfr/consumer/RecordedThread.html#isVirtual()). A contradictory thread type fails the check. If no sample identifies a thread, the result is inconclusive.

For platform threads, compare the names and stacks. Look for an executor thread on the original Quarkus resource and a Vert.x event-loop thread in the annotated copy. Compare Tomcat workers on MVC with Reactor Netty threads on WebFlux.

## Read one sample before adding them up

Start with the Quarkus recording for the full scan. The `jfr` command comes with the JDK. You can inspect the resulting Linux recording on macOS, too.

```sh
run=results/profiles/runs/1-2-quarkus-scan
jfr summary "$run/recording.jfr"
jfr print --events jdk.CPUTimeSample --stack-depth 6 "$run/recording.jfr" | less
```

Search for `Pricing.quote`. Here’s one example with a shortened stack. Your thread name, line numbers and sampling period can differ.

```text
jdk.CPUTimeSample {
  startTime = 09:10:38.703 (2026-12-16)
  failed = false
  samplingPeriod = 10.0 ms
  biased = false
  eventThread = "executor-thread-65" (javaThreadId = 100)
  stackTrace = [
    com.themainthread.quote.Pricing.quote(QuoteRequest) line: 39
    com.themainthread.quarkus.QuoteResource.quote(QuoteRequest) line: 28
    com.themainthread.quarkus.QuoteResource$quarkusrestinvoker$quote_…
    org.jboss.resteasy.reactive.server.handlers.InvocationHandler.handle(…)
    …
  ]
}
```

We caught `executor-thread-65` running our pricing loop, so we count this sample as application CPU time. The `10.0 ms` next to `samplingPeriod` tells us how much CPU time the sample represents. The recording doesn’t tell us when this particular call to `quote()` started or when it finished.

The server starts recording as soon as we launch it, which explains why `jfr summary` includes samples from startup and warmup. We want to count only the samples taken while the client was asking for the quotes we measured.

When Podman stops the JVM, JFR writes the recording to disk. The analyzer takes `start` and `end` from `run.properties` so we can restrict the calculation to the same interval we used to measure process CPU.

Before we start deciding which packages belong to which framework, let’s see how much of that CPU time we can account for in a single method. Save this as `PriceCpu.java` in the project directory. A Java 25 compact source file [imports `java.base` for you](https://docs.oracle.com/en/java/javase/25/language/module-import-declarations.html), so we only have to import the JFR reader.

```java
import jdk.jfr.consumer.RecordingFile;

void main(String[] args) throws IOException {
    var run = Path.of(args[0]);
    var info = new Properties();
    try (var input = Files.newInputStream(run.resolve("run.properties"))) {
        info.load(input);
    }
    var start = Instant.parse(info.getProperty("start"));
    var end = Instant.parse(info.getProperty("end"));
    long quotes = Long.parseLong(info.getProperty("successes"));
    long nanos = 0;
    try (var file = new RecordingFile(run.resolve("recording.jfr"))) {
        while (file.hasMoreEvents()) {
            var event = file.readEvent();
            var time = event.getStartTime();
            if (!event.getEventType().getName().equals("jdk.CPUTimeSample")
                    || time.isBefore(start) || !time.isBefore(end) || event.getBoolean("failed")) {
                continue;
            }
            var trace = event.getStackTrace();
            if (trace == null || trace.getFrames().isEmpty()) {
                continue;
            }
            var method = trace.getFrames().getFirst().getMethod();
            if (method != null && method.getType().getName().equals("com.themainthread.quote.Pricing")
                    && method.getName().equals("quote")) {
                nanos += event.getDuration("samplingPeriod").toNanos();
            }
        }
    }
    IO.println(nanos / 1_000.0 / quotes + " microseconds per quote");
}
```

Run the reader on the full scan and the indexed worker. Use accepted server profiles from your own run.

```sh
java PriceCpu.java "$run"
java PriceCpu.java results/profiles/runs/1-2-quarkus-indexed
```

Check `methods.csv` in each trial directory for `com.themainthread.quote.Pricing.quote`. The program adds up the [`samplingPeriod` of each event](https://github.com/openjdk/jdk25u/blob/master/src/hotspot/share/jfr/metadata/metadata.xml#L834-L847) with that method at the top. A delayed sample can represent multiple periods. For example, 23 samples in one scan accounted for 280 milliseconds of CPU time. Dividing by 200,003 validated quotes gave an estimate of 1.4 µs each. The indexed version had just one sample representing 30 milliseconds. That makes a very weak basis for estimating a saving. If you see zero matching samples, you have no estimate for the CPU time spent in that method.

## Estimate the framework share and check coverage

The idea is to look at the threads while they’re using the CPU and ask which method is executing each time we take a sample. We give that sample to the method at the top of the stack, once.

For example, in a Spring MVC recording, `Pricing.quote` is at the top of one stack. Right underneath it is `QuoteController.quote` and further down there’s `DispatcherServlet.doDispatch`. Spring got us into our code, but at the instant we took the sample we were going through our own list of rates. Counting every stack that contains a Spring class charges Spring for that entire search.

The companion’s `Analyzer.java` in `measurement/src/main/java/com/themainthread/measure` assigns each sample to one category. It separates generated code, native methods, HTTP libraries and JSON processing. The direct framework group includes `io.quarkus.` and `org.jboss.resteasy.reactive.` for Quarkus and `org.springframework.` for Spring. The `stackMicros` column also includes generated code and the HTTP implementation.

Inspect the aggregate and the methods behind it. To try your own package boundaries, change `Analyzer.category()` and run `./mvnw package` first. The following command recalculates the reports from the same recordings without generating traffic.

```sh
./measure analyze results/profiles
head "$run/methods.csv"
cat "$run/categories.csv"
```

Use the `FRAMEWORK` row of `categories.csv` and the counters in `run.properties` and `metrics.properties`. Keep the units consistent. Here’s how three different questions use the same recording.

- **What share of sampled CPU time went to framework methods?** Divide the framework’s `nanos` by `sampledNanos`. In one Quarkus scan, 0.35 seconds divided by 5.65 sampled seconds gave 6.2%.
- **How much framework CPU time did we observe per quote?** Divide the framework’s `nanos` by 1,000 and then by `successes`. The same 0.35 seconds over 200,003 quotes gave about 1.75 µs per quote.
- **How much of the process CPU did we sample?** Divide `sampledNanos` by `processNanos` in this profiled run. The server used 10.68 seconds of CPU time, so 5.65 seconds of samples covered about 53%. Check `coveragePct` before comparing two framework shares.

Review `lost`, `failed`, `dataLoss`, `unknownSamples` and `biased` in `runs.csv`. A lost sample has no stack to attribute. A failed stack walk contributes to the unknown category. Check `unflaggedFrameworkPct` and the last two columns of `categories.csv` to see which categories lose weight when you exclude biased samples. An entire category can disappear.

Use the recording to decide where to look next. For the CPU cost of returning the shop’s quote, go back to the process counters from the comparison. Keep the raw run directories if you plan to [repeat the analysis or diagnose a failure](README.md#repeat-the-analysis-or-diagnose-a-failure).
