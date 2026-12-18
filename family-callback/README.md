# Family callback

Practise a change of pickup plans or an urgent request for money. The page shows the same six digits beside two messages. Choose an answer, compare what the code establishes with what you would do, then swap roles.

This is the companion to [We Have a Family Password. Call Dad Back Anyway.](https://www.the-main-thread.com/p/family-password-totp-java-quarkus).

The web app uses a **public test key**. Anyone can reproduce every code. It accepts no passwords, phone numbers, or authenticator entries. The optional [desktop pairing tool](tools/Pair.java) runs separately. Keep real credentials out of the exercise.

## Run the exercise locally

Use JDK 25. Run all commands from the directory containing this README. The Maven wrapper downloads the build dependencies on first use.

```sh
./mvnw verify
java -Dquarkus.http.port=8194 -jar target/quarkus-app/quarkus-run.jar
```

Expect 10 unit and application tests plus 3 packaged application tests, followed by `BUILD SUCCESS`. Open [Family callback](http://127.0.0.1:8194/) on the same machine. Choose **After practice** or **Urgent payment**, then try **I can’t tell**. The answers stay in your browser. Stop Java with Ctrl+C before using the same port for a container.

The [Quarkus REST](https://quarkus.io/guides/rest) endpoint uses Jackson to return one sample. In a second terminal, request the sample.

```sh
curl -i http://127.0.0.1:8194/api/practice
```

Expect HTTP 200, `Cache-Control: no-store`, and a JSON object like this one.

```json
{"epochSecond":1797312175,"periodSeconds":30,"code":"827486"}
```

[PracticeCode](src/main/java/com/themainthread/callback/PracticeCode.java) uses the SHA-1 example key from [RFC 6238, Appendix B](https://datatracker.ietf.org/doc/html/rfc6238#appendix-B). The code is a string so it keeps leading zeros. Refreshing within one 30-second window gives the same digits. Changing the situation leaves the sample frozen until you select **Refresh code**. The app has no user accounts, verification endpoint, or replay tracking.

## Run the container on a Raspberry Pi

Use a Pi with a 64-bit ARM operating system and [Podman](https://podman.io/docs/installation). Check that `uname -m` reports `aarch64`. The image is a Linux ARM64 JVM image. Choose either way to get it onto the Pi.

### Build on the Pi

With JDK 25 installed, run the following in the project directory.

```sh
./mvnw verify
podman build -f src/main/docker/Dockerfile.jvm -t localhost/family-callback:preview .
```

### Transfer an image from another machine

On a machine with JDK 25 and Podman, build for ARM64 and check the architecture. The Dockerfile only copies the packaged Java application into a Java 25 runtime.

```sh
./mvnw verify
podman build --platform linux/arm64 -f src/main/docker/Dockerfile.jvm -t localhost/family-callback:preview .
podman image inspect --format '{{.Os}}/{{.Architecture}}' localhost/family-callback:preview
podman save --format docker-archive --output target/family-callback-linux-arm64.tar localhost/family-callback:preview
gzip -1 target/family-callback-linux-arm64.tar
```

Expect `linux/arm64`. Copy the compressed archive to the Pi using your usual file transfer method. If you plan to use the optional tunnel, also copy [practice-policy.yml](practice-policy.yml). From the directory containing the archive on the Pi, run the following. This option needs no JDK on the Pi.

```sh
podman load -i family-callback-linux-arm64.tar.gz
```

### Start and check the container

Run these commands on the host with the image. Only the host can reach the published port directly.

```sh
podman run --rm -d --name family-callback-preview --read-only \
  --cap-drop=all --security-opt=no-new-privileges \
  -p 127.0.0.1:8194:8080 localhost/family-callback:preview
podman logs family-callback-preview
curl --retry 5 --retry-all-errors -fsS http://127.0.0.1:8194/api/practice
```

If the port is busy, stop the other copy first. To use the page from your computer without a public URL, forward the port through your existing SSH connection. Replace `user@your-pi` with your own destination. Run this on your computer, then open [the forwarded page](http://127.0.0.1:8194/).

```sh
ssh -N -L 127.0.0.1:8194:127.0.0.1:8194 user@your-pi
```

Stop the SSH forward with Ctrl+C.

## Share the practice page temporarily with ngrok

This step makes the exercise public. Use the packaged container on its own port. Never point a tunnel at Quarkus dev mode or a service containing private keys. Anyone with the URL can use the exercise. [ngrok terminates HTTPS](https://ngrok.com/docs/gateway/security-dev-productivity/what-data-ngrok-can-see) and can see the traffic even with local inspection disabled.

1. Install the [ngrok agent for your host](https://ngrok.com/download) and follow its account setup instructions. Keep the agent credential in private configuration outside this project. The policy file contains no credentials.
2. On the container host, confirm that the local sample endpoint responds. From the directory containing `practice-policy.yml`, run the agent in the foreground.

   ```sh
   ngrok http http://127.0.0.1:8194 --inspect=false \
     --traffic-policy-file practice-policy.yml
   ```

3. Open the HTTPS forwarding URL printed by the agent. The [traffic policy](https://ngrok.com/docs/gateway/traffic-policy/examples/block-unwanted-requests) permits GET requests for the page, its four assets, and the sample endpoint. In another terminal, set `PUBLIC_URL` to that HTTPS origin without a trailing slash. Check for HTTP 200, 404, and 404 respectively.

   ```sh
   curl -i "$PUBLIC_URL/api/practice"
   curl -i "$PUBLIC_URL/private"
   curl -i -X POST "$PUBLIC_URL/api/practice"
   ```

4. If you see [ERR_NGROK_4018](https://ngrok.com/docs/errors/err_ngrok_4018), configure your agent credential before trying again. Stop the agent with Ctrl+C when finished. To stop and remove the temporary container, run `podman stop family-callback-preview`.

## Pair two authenticator apps in private

This optional experiment requires a trusted desktop with a display, JDK 25, [JBang](https://www.jbang.dev/), and two authenticator apps that support TOTP. The desktop tool has no dependency on the web server or container.

1. Review [Pair.java](tools/Pair.java). While online, cache ZXing and verify that the generated QR codes decode correctly with distinct keys.

   ```sh
   jbang run tools/Pair.java --self-test
   jbang run --offline tools/Pair.java --self-test
   ```

   Both commands should print `Pairing QR self-test passed.` without showing a QR code.

2. Disconnect the computer if you wish. Stop screen sharing and run the tool once.

   ```sh
   jbang run --offline tools/Pair.java
   ```

3. Scan the same QR code on both phones in person. The `Family:Callback` entry uses a fresh 160-bit key, SHA-1, six digits, and a 30-second period. Compare the numbers side by side through a change. If they differ, check automatic time and confirm both phones scanned the same image. Each run creates a separate key.
4. Close the window. It closes automatically after two minutes. Closing it does **not** invalidate the key. Anyone with a copy can generate future codes. Avoid screenshots, check authenticator backup and sync settings, and delete both entries after the experiment. If the key leaks, discard the entry everywhere and pair again.

Matching digits cannot identify a speaker or confirm a request. Call back using a number you already trust. Never share login or banking codes with callers.
