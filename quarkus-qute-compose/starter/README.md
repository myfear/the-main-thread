# Qute order form starter

This project serves a plain HTML form for order 42. Follow [Add a Compose HTML quantity picker to a Quarkus Qute form](https://www.the-main-thread.com/p/quarkus-qute-compose-html) to connect the shared Kotlin picker to the form. Compare your changes with the [finished application](../README.md) in the parent directory.

Use JDK 25. Clone the repository, enter the starter directory, and build the application.

```sh
git clone https://github.com/myfear/the-main-thread.git
cd the-main-thread/quarkus-qute-compose/starter
./gradlew build
java -jar build/quarkus-app/quarkus-run.jar
```

Open [order 42](http://localhost:8080/orders/42), change the quantity, and select **Save quantity**. The server confirms the submitted value. Press Ctrl+C in the terminal to stop the server.

The build runs the Java tests for rendering, saving, and validating the form. After you add the JVM renderer, Qute extension, and browser hydration, rebuild and start the application. In a second terminal, run the browser tests from this starter directory with Node.js 20 or later and npm.

```sh
cd e2e
npm ci
npx playwright install chromium
npm test
```
