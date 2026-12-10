# Compose HTML inside a Quarkus Qute form

Edit order 42 with an ordinary HTML form. Quarkus renders the page with Qute and renders the quantity picker with Compose HTML on the JVM. The same Kotlin component runs in the browser so you can step the quantity up or down. You can also type a quantity and submit it with JavaScript disabled.

Read the companion article, [Add a Compose HTML quantity picker to a Quarkus Qute form](https://www.the-main-thread.com/p/quarkus-qute-compose-html).

This directory contains the finished application. To build the picker one step at a time, download the [plain-form starter ZIP](https://raw.githubusercontent.com/myfear/the-main-thread/main/quarkus-qute-compose/starter/quarkus-qute-compose-starter.zip) and unpack it in a separate directory.

## Build and run

Use JDK 25 and run the following commands in the directory containing `gradlew`. On Windows, use `gradlew.bat`. The first build needs internet access to download Gradle, JVM dependencies, and the Kotlin/JS toolchain and packages.

```sh
./gradlew build
java -jar build/quarkus-app/quarkus-run.jar
```

Open [order 42](http://localhost:8080/orders/42). On a fresh start the quantity is **2**. Select **+** (Increase quantity), then **Save quantity**. The response displays **Saved quantity: 3**. To try the plain form, disable JavaScript, enter the order URL in the address bar again, and press Enter. You can edit the number directly and submit it to the same URL. The server accepts integers from 1 to 99 and keeps this single order in memory until the process exits.

Press Ctrl+C to stop the server. Keep the entire `build/quarkus-app/` directory together if you move the packaged application.

## Follow a request through the code

- [OrderResource.java](src/main/java/dev/example/OrderResource.java) handles GET and POST and passes the quantity and save status to a checked [Qute template](src/main/resources/templates/OrderResource/edit.html).
- [ComposeExtensions.java](src/main/java/dev/example/ComposeExtensions.java) exposes `{compose:quantityPicker(quantity)}` to Qute. The [JVM renderer](ui/src/jvmMain/kotlin/dev/example/ui/QuantityHtml.kt) produces the HTML that goes inside the form.
- [QuantityPicker.kt](ui/src/commonMain/kotlin/dev/example/ui/QuantityPicker.kt) defines the label, input, and step buttons for both targets. The [browser entry point](ui/src/jsMain/kotlin/dev/example/ui/Main.kt) reads the live input before hydrating the wrapper's children, preserving edits made during the download.
- [ui/build.gradle.kts](ui/build.gradle.kts) compiles the component for the JVM and Kotlin/JS. The [application build](build.gradle) includes the JVM project dependency and packages the production JavaScript bundle under `META-INF/resources/assets/`.

The project pins Quarkus 4.0.2, Kotlin 2.4.21, and Compose HTML EAP `0.0.2+dev8`. For the full-document approach that inspired this example, see [Sébastien Deleuze’s Spring article](https://spring.io/blog/2026/12/08/fullstack-rendering-with-spring-and-compose-html/). For the original proposal to render Compose HTML on the JVM, see [Frederik Pietzko’s design exploration at JetBrains](https://blog.jetbrains.com/kotlin/2026/08/exploring-compose-html-for-server-side-rendering/).

## Run the browser checks

`./gradlew build` runs the Java tests for rendering, the browser asset, and form validation. To exercise the packaged application in a browser, leave it running and open a second terminal in the project directory. Use Node.js 20 or newer with npm.

```sh
cd e2e
npm ci
npx playwright install chromium
npm test
```

If Google Chrome is already installed, you can skip the Chromium download and run `PLAYWRIGHT_CHANNEL=chrome npm test` in a POSIX shell. Set `BASE_URL` if you start the server on a different port.

One test saves a quantity with JavaScript disabled. The other delays the script, types **4** in the server-rendered input, and checks that hydration keeps the same DOM node and value. It then uses both step buttons and saves **5**. The suite resets the demo quantity to **2**.
