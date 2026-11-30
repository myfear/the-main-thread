# A Quarkus dashboard for the Divoom Pixoo 64

Watch a running Quarkus service on a 64×64 LED display. A separate Java monitor reads readiness and HTTP counters every two seconds and writes a PNG. Supply a Pixoo host to send the same frame to the original Divoom Pixoo 64 over your LAN. The included orders service lets you reproduce three failed requests while the app stays ready. [Companion article on The Main Thread](https://www.the-main-thread.com/p/quarkus-dashboard-divoom-pixoo-64)

## Build on JDK 25

Use JDK 25 and Git. The examples use curl and a POSIX shell. Run these commands from the directory containing this README. Install the pinned jixoo Java library once, then build and test the companion.

```bash
git clone --depth 1 --branch v0.4.0 https://github.com/glaforge/jixoo.git ../jixoo-v0.4.0
./mvnw -f ../jixoo-v0.4.0/pom.xml compile jar:jar install:install
./mvnw verify
```

The explicit Maven goals install the library and its original dependency metadata. The upstream release's default packaging also builds a CLI and produces a reduced POM. [jixoo v0.4.0](https://github.com/glaforge/jixoo/tree/v0.4.0)

## Start the service and monitor

In one terminal, start the orders service.

```bash
java -jar demo/target/quarkus-app/quarkus-run.jar
```

In another terminal, start the monitor from the same directory. It writes each frame to `target/dashboard.png`. Open that file at a high zoom level and reload it to see a new frame.

```bash
java -jar monitor/target/pixoo-monitor.jar
```

For a physical display, add `--pixoo` to the monitor command. Replace the example address with the LAN address shown for your Pixoo. The monitor sends frames with a ten-second lifetime so the clock channel can resume when updates stop.

```bash
java -jar monitor/target/pixoo-monitor.jar --pixoo 192.168.1.100
```

## Send traffic and read the frame

Wait for the monitor to report `READY   5xx/1m 0`. From a third terminal, send one successful request and three failing requests.

```bash
curl -sS http://localhost:8080/orders
for attempt in 1 2 3; do
  curl -sS -o /dev/null -w '%{http_code}\n' http://localhost:8080/orders/failing
done
```

- **READY** means the readiness endpoint returned `UP`. The failure route returns HTTP 503 and leaves the demo's readiness check healthy.
- **REQ/S** counts completed requests to the selected route and its children. Each column represents one sample, with the newest at the right. The guides mark 10 and 20 requests per second. A white cap marks a value above the chart range. The number above the graph gives the current rate.
- **5XX/1M** should reach 3 and fall back to zero about a minute later. It counts increases observed since the monitor started, up to the last minute. Two successful scrapes establish the initial rate. A missed scrape produces a gap and an unknown count (`--`).

Press Ctrl+C in the service terminal while leaving the monitor running. The display changes to **STALE** when readiness can no longer be read. Restart the service with order acceptance paused to see **DOWN**.

```bash
java -Dorders.accepting-traffic=false -jar demo/target/quarkus-app/quarkus-run.jar
```

Press Ctrl+C in both terminals to stop the demo.

## Monitor another Quarkus app

The monitor reads `/q/health/ready` and `/q/metrics` from the supplied base URL. Point it at one running instance with SmallRye Health and the Micrometer Prometheus registry enabled. If the app uses a separate management port, supply that port in `--app`. Select a business route from the `uri` labels in its HTTP request counters. [Quarkus health](https://quarkus.io/guides/smallrye-health) · [Quarkus HTTP metrics](https://quarkus.io/guides/telemetry-micrometer)

```bash
java -jar monitor/target/pixoo-monitor.jar \
  --app http://localhost:9000 --route /catalog --pixoo 192.168.1.100
```

Use `--png PATH` to select the preview file and `--samples N` for a bounded run. If the Pixoo disconnects, the monitor keeps updating the PNG and retries the display on the next poll.
