import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.util.ArrayDeque;

/** Owns the Metal resources for the two offscreen draws. */
final class Metal extends ObjC implements AutoCloseable {
    static final int PRIVATE = 2;
    private static final int SHARED = 0;
    private static final int RGBA8_UNORM = 70;

    private final ArrayDeque<Long> objects = new ArrayDeque<>();
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment error = arena.allocate(JAVA_LONG);
    private final long pool;
    private final long device;
    private final long queue;

    Metal() {
        framework("Foundation");
        pool = require(get(cls("NSAutoreleasePool"), "new"), "Autorelease pool");
        try {
            var create = framework("Metal").findOrThrow("MTLCreateSystemDefaultDevice");
            var newDevice = LINKER.downcallHandle(create, FunctionDescriptor.of(JAVA_LONG));
            device = own((long) newDevice.invokeExact(), "Metal device");
            queue = own(get(device, "newCommandQueue"), "Command queue");
        } catch (Throwable cause) {
            close();
            throw new IllegalStateException("Cannot initialize Metal", cause);
        }
    }

    private long own(long handle, String operation) {
        if (handle == 0) {
            long reason = error.get(JAVA_LONG, 0);
            throw new IllegalStateException(operation + " failed" + (reason == 0 ? "" : " " + describe(reason)));
        }
        objects.push(handle);
        return handle;
    }

    @Override
    public void close() {
        while (!objects.isEmpty()) {
            send(objects.pop(), "release");
        }
        send(pool, "drain");
        arena.close();
    }

    long privateBuffer(long bytes) {
        // MTLResourceOptions stores the storage mode starting at bit 4.
        return own(get(device, "newBufferWithLength:options:", bytes, PRIVATE << 4), "Color buffer");
    }

    long renderTarget(int size) {
        long descriptor = get(cls("MTLTextureDescriptor"), "texture2DDescriptorWithPixelFormat:width:height:mipmapped:",
                RGBA8_UNORM, size, size, 0);
        send(descriptor, "setUsage:", 4); // MTLTextureUsageRenderTarget
        send(descriptor, "setStorageMode:", SHARED);
        return own(get(device, "newTextureWithDescriptor:", descriptor), "Diagnostic texture");
    }

    long pipeline(String shaders) {
        long library = own(get(device, "newLibraryWithSource:options:error:", nsString(shaders), 0, error.address()),
                "Shader compilation");
        long vertex = own(get(library, "newFunctionWithName:", nsString("tri")), "Vertex shader");
        long fragment = own(get(library, "newFunctionWithName:", nsString("paint")), "Fragment shader");
        long descriptor = own(get(cls("MTLRenderPipelineDescriptor"), "new"), "Pipeline descriptor");
        send(descriptor, "setVertexFunction:", vertex);
        send(descriptor, "setFragmentFunction:", fragment);
        send(colorAttachment(descriptor), "setPixelFormat:", RGBA8_UNORM);
        return own(get(device, "newRenderPipelineStateWithDescriptor:error:", descriptor, error.address()), "Pipeline");
    }

    private static long colorAttachment(long descriptor) {
        return get(get(descriptor, "colorAttachments"), "objectAtIndexedSubscript:", 0);
    }

    long commandBuffer() {
        return require(get(queue, "commandBuffer"), "Command buffer");
    }

    static long encoder(long command, long target) {
        long pass = get(cls("MTLRenderPassDescriptor"), "renderPassDescriptor");
        long color = colorAttachment(pass);
        send(color, "setTexture:", target);
        send(color, "setLoadAction:", 2); // Clear
        send(color, "setStoreAction:", 1); // Store
        return require(get(command, "renderCommandEncoderWithDescriptor:", pass), "Render encoder");
    }

    static void commitAndWait(long command) {
        send(command, "commit");
        send(command, "waitUntilCompleted");
        if (get(command, "status") != 4) { // MTLCommandBufferStatusCompleted
            throw new IllegalStateException(describe(get(command, "error")));
        }
    }

    static byte[] readRGBA(long target, int size) {
        if (get(target, "storageMode") != SHARED) {
            throw new IllegalArgumentException("Expected a CPU-visible diagnostic texture");
        }
        // MTLRegion contains an origin and a size, each made up of three NSUInteger values.
        var triple = MemoryLayout.structLayout(JAVA_LONG, JAVA_LONG, JAVA_LONG);
        var region = MemoryLayout.structLayout(triple, triple);
        var read = message(FunctionDescriptor.ofVoid(ADDRESS, JAVA_LONG, region, JAVA_LONG));
        long method = selector("getBytes:bytesPerRow:fromRegion:mipmapLevel:");
        try (var arena = Arena.ofConfined()) {
            var bounds = arena.allocateFrom(JAVA_LONG, 0L, 0L, 0L, (long) size, (long) size, 1L);
            var pixels = arena.allocate(4L * size * size, 16);
            read.invokeExact(target, method, pixels, 4L * size, bounds, 0L);
            return pixels.toArray(JAVA_BYTE);
        } catch (Throwable cause) {
            throw new IllegalStateException("Texture readback failed", cause);
        }
    }
}
