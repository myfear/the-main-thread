import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/** Two draws share one private color buffer. Only the 8 × 8 texture is read back. */
public class InteropTest extends ObjC {
    private static final int SIZE = 8;
    private static final int COLOR_FLOATS = 3 * 4;
    private static final long COLOR_BYTES = COLOR_FLOATS * Float.BYTES;

    public static void tint(FloatArray in, FloatArray out) {
        for (@Parallel int i = 0; i < 3; i++) {
            out.set(i * 4, in.get(0));
            out.set(i * 4 + 1, 1f - in.get(0));
            out.set(i * 4 + 2, 0.25f);
            out.set(i * 4 + 3, 1f);
        }
    }

    // A single oversized triangle covers every pixel of the texture.
    private static final String SHADERS = """
            #include <metal_stdlib>
            using namespace metal;
            struct Pixel { float4 position [[position]]; float4 color; };

            vertex Pixel tri(device const float4 *colors [[buffer(0)]], uint id [[vertex_id]]) {
                float x = id == 1 ? 3.f : -1.f;
                float y = id == 2 ? 3.f : -1.f;
                return {float4(x, y, 0, 1), colors[id]};
            }

            fragment float4 paint(Pixel pixel [[stage_in]]) { return pixel.color; }
            """;

    public static void main(String[] args) throws Exception {
        try (var gpu = new Metal()) {
            long pipeline = gpu.pipeline(SHADERS);
            long target = gpu.renderTarget(SIZE);
            long handle = gpu.privateBuffer(COLOR_BYTES);
            if (get(handle, "storageMode") != Metal.PRIVATE) {
                throw new AssertionError("Expected private memory");
            }

            FloatArray in = new FloatArray(1);
            FloatArray out = FloatArray.deviceView(COLOR_FLOATS);
            var graph = new TaskGraph("proof")
                    .transferToDevice(DataTransferMode.EVERY_EXECUTION, in)
                    .task("color", InteropTest::tint, in, out);

            // Close the plan before Metal releases the buffer it lent to TornadoVM.
            try (var plan = new TornadoExecutionPlan(graph.snapshot())) {
                plan.bindDeviceBuffer(out, handle, COLOR_BYTES);
                for (int red : new int[] { 0, 255 }) {
                    in.set(0, red / 255f);
                    plan.execute();

                    long command = gpu.commandBuffer();
                    long encoder = Metal.encoder(command, target);
                    send(encoder, "setRenderPipelineState:", pipeline);
                    send(encoder, "setVertexBuffer:offset:atIndex:", handle, 0, 0);
                    send(encoder, "drawPrimitives:vertexStart:vertexCount:", 3, 0, 3);
                    send(encoder, "endEncoding");
                    Metal.commitAndWait(command);

                    checkPixels(Metal.readRGBA(target, SIZE), red);
                    System.out.printf("PASS 64 pixels RGBA(%d,%d,64,255) via private MTLBuffer 0x%x%n",
                            red, 255 - red, handle);
                }
            }
        }
    }

    private static void checkPixels(byte[] pixels, int red) {
        for (int i = 0; i < pixels.length; i += 4) {
            if ((pixels[i] & 255) != red || (pixels[i + 1] & 255) != 255 - red
                    || (pixels[i + 2] & 255) != 64 || (pixels[i + 3] & 255) != 255) {
                throw new AssertionError("Wrong color at pixel " + i / 4);
            }
        }
    }
}
