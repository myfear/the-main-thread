# Paint pixels with IPv6 pings on macOS

Send one ICMPv6 Echo Request to a temporary address on `lo0`. Quarkus decodes the destination and updates a 128 × 64 canvas in every connected browser. Click a pixel or use the arrow keys to inspect its full IPv6 address and ARGB value.

Read [Painting Pixels With IPv6 Pings: Java and Quarkus on macOS](https://www.the-main-thread.com/p/ipv6-pixel-canvas-java-quarkus-macos) in The Main Thread. [Freifunk München’s Pixelpings](https://pixelpings.ffmuc.net/) inspired this local experiment. The two address formats differ.

## Build and test

Use JDK 25 with `JAVA_HOME` set to that JDK. From this directory, run the Maven wrapper. The first build needs internet access to resolve dependencies.

```sh
java -version
./mvnw verify
```

Tests exercise the codec, generated pcap records, bounded queue, two WebSocket viewers, slow clients and the packaged application. They need free loopback ports. No capture privileges, live traffic, containers or external services are required.

## Try a real ping

Allow about 15 minutes. The native path was tested on Apple Silicon with macOS 27.3.1, Temurin 25.0.4.1 (aarch64), Quarkus 4.0.2.1, Pcap4J 1.8.2, JNA 5.8.0 and the system libpcap 1.10.1. Use two terminals in this directory and a browser. Use a regular account with permission to run `sudo`. Keep Java unprivileged.

1. Check that `fd42:7069:7865:1::/64` is unused on this Mac, including VPNs. Stop if that prefix belongs to another network. Check the [launcher](macos-lab) before running it.

   ```sh
   /usr/sbin/netstat -nr -f inet6
   /sbin/ifconfig lo0
   ./macos-lab preflight
   ```

   The opt-in smoke test checks `::1` and the pink alias. Look for `DLT 0 (Null)`, `paint (10,20) ffdc0067`, a type 129 reply with `filter=false` and three removals. If capture stalls, press Ctrl-C and check cleanup below.

2. In the first terminal, start the app. Leave it running.

   ```sh
   ./macos-lab run
   ```

   The launcher adds three temporary `/128` aliases. Only `ifconfig` and a filtered, non-promiscuous `tcpdump` on `lo0` require elevation. A pipe carries at most 52 bytes per captured packet. The app reads the destination, discards the header and keeps only decoded pixels. It never writes a capture file.

3. Open [the local canvas](http://127.0.0.1:8094/) in two tabs. Wait for **Connected** and **Observers** equal to 2. In the second terminal, send each ping separately. Wait for the browser to update between commands.

   ```sh
   ./macos-lab pink
   ./macos-lab cyan
   ./macos-lab outside
   ping6 -c 1 ::1
   curl -fsS http://127.0.0.1:8094/stats
   ```

   Pink paints `(10,20)` with `#dc0067`. Cyan paints `(11,21)` with `#00c8c8`. The third alias encodes x = 128. It can reply, but Java rejects it. The capture filter excludes `::1` and replies. With one invocation each, expect three received, two applied and one rejected. Reload a tab to check that both pixels return. Select **Follow incoming pixels** to resume following the latest point after inspecting another.

4. Press Ctrl-C in the first terminal. Wait for all three removals. Both commands below should produce no matches.

   ```sh
   /sbin/ifconfig lo0 | grep 'fd42:7069:7865:1:'
   /usr/sbin/netstat -nr -f inet6 | grep '^fd42:7069:7865:1:'
   ```

   If the launcher was killed or cleanup failed, compare `ifconfig lo0` with the addresses it reported adding. Run **only** the corresponding removal commands for lab aliases that are present.

   ```sh
   sudo /sbin/ifconfig lo0 inet6 fd42:7069:7865:1:80:14:ffdc:0067 -alias
   sudo /sbin/ifconfig lo0 inet6 fd42:7069:7865:1:b:15:ff00:c8c8 -alias
   sudo /sbin/ifconfig lo0 inet6 fd42:7069:7865:1:a:14:ffdc:0067 -alias
   ```

## Understand the boundaries

The lower 64 bits hold unsigned x and y (16 bits each) and opaque ARGB (32 bits) in network byte order. The sender checks both the exact local address and the `lo0` route and uses `ping6 -B lo0`. Keep the assigned aliases. A route to an unassigned prefix can produce repeated capture indications without an echo reply. Never ping arbitrary addresses in this prefix.

The decoder accepts Darwin’s little-endian BSD loopback header, IPv6 with next header 58, and ICMPv6 type 128, code 0. It rejects extension headers and fragments. The 52-byte capture excludes echo data, so the app cannot independently verify its checksum. There is no sender authentication or HTTP paint endpoint.

`GET /stats` counts requests delivered after filtering, Java rejections, applied changes, updates merged within a batch, queue drops and current observers. A full 256-entry queue drops the newest request. Each viewer receives one snapshot, then binary changes on a 100 ms timer. A missed batch triggers a fresh snapshot after acknowledgement. After five seconds without an acknowledgement, the server disconnects that viewer. The browser reconnects automatically. The canvas clears on restart.

## Troubleshoot

- **Capture is off.** Starting the JAR directly serves the viewer without capture. Use `./macos-lab run` for live input. `lab.capture=direct` is reserved for an account that already has BPF access.
- **Permission denied.** Check local administrator policy. Never run the web app with `sudo` or loosen `/dev/bpf*` permissions.
- **Prefix already in use or no local route.** Stop and check the addresses, routes and VPN configuration. Do not bypass the guard.
- **No browser change.** Check the capture status and `/stats`. An echo confirms the OS received a reply. Check **Applied** and the inspector for application acceptance.
