# Share a GPU buffer between TornadoVM and Metal

Run a Java kernel that writes three vertex colors into a private Metal buffer. A vertex shader reads those colors to draw a triangle twice. The test checks all 64 pixels after each draw.

This is the standalone 8 × 8 experiment from [How We Rendered Quarkus Renewal in Java with Codex and TornadoVM](https://www.the-main-thread.com/p/java-gpu-programming-tornadovm-metal). You can run it without the film assets or a video encoder.

## Run the test

Use macOS on Apple silicon with access to Metal. Open a native arm64 shell and set `JAVA_HOME` to an arm64 JDK 25. Run the test from the `quarkus-renewal-java` directory.

```sh
./run.sh test
```

The first run uses `curl`, `shasum` and `tar` to download and verify the [TornadoVM 8.3.0 Metal SDK](https://github.com/beehive-lab/TornadoVM/releases/tag/v8.3.0). The script keeps the SDK and compiled classes in `build/`. It enables native access for the Java Foreign Function & Memory API and the TornadoVM Metal driver.

Expect two lines like these. The hexadecimal handle varies between runs and must match across both draws in one run.

```text
PASS 64 pixels RGBA(0,255,64,255) via private MTLBuffer 0x757f2c0e00
PASS 64 pixels RGBA(255,0,64,255) via private MTLBuffer 0x757f2c0e00
```

## Trace the buffer

In [InteropTest.java](tests/InteropTest.java), `FloatArray.deviceView(12)` describes three colors of four floats each. `bindDeviceBuffer` binds that view to the 48-byte allocation from [Metal.java](src/Metal.java). The handle identifies the Objective-C buffer object. Its contents are GPU-private.

After `plan.execute()` returns, the draw binds the same buffer at vertex slot 0. [ObjC.java](src/ObjC.java) calls the Objective-C runtime from Java. The test waits for Metal and reads the 8 × 8 RGBA texture to check the result. It never reads the color buffer back to the CPU.

## Make the second draw fail

In `tests/InteropTest.java`, change `DataTransferMode.EVERY_EXECUTION` to `DataTransferMode.FIRST_EXECUTION` for `in`. Run `./run.sh test` again. The first draw passes. The second fails with `Wrong color at pixel 0` because the GPU sees the first input again. Restore `EVERY_EXECUTION` and rerun the test to get both passes.
