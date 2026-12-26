package com.example;

import static com.example.PixelAddressCodec.HEIGHT;
import static com.example.PixelAddressCodec.WIDTH;

import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.LongAdder;

import jakarta.inject.Singleton;

@Singleton
final class CanvasState {
    static final int CAPACITY = 256;
    private final ArrayBlockingQueue<Pixel> pending = new ArrayBlockingQueue<>(CAPACITY);
    private final int[] pixels = new int[WIDTH * HEIGHT];
    private final BitSet dirty = new BitSet(pixels.length);
    private final LongAdder received = new LongAdder();
    private final LongAdder rejected = new LongAdder();
    private final LongAdder dropped = new LongAdder();
    private long applied;
    private long coalesced;
    private long sequence;
    private int last = -1;

    void receive(byte[] frame, int wireLength) {
        received.increment();
        var decoded = EchoRequest.decode(frame, wireLength);
        if (decoded.isEmpty()) {
            rejected.increment();
        } else if (!pending.offer(decoded.get())) {
            dropped.increment();
        }
    }

    // Only the hub's synchronized tick changes the canvas. Zero means unpainted.
    byte[] advance() {
        dirty.clear();
        for (int n = 0; n < CAPACITY; n++) {
            var pixel = pending.poll();
            if (pixel == null) {
                break;
            }
            last = pixel.y() * WIDTH + pixel.x();
            if (dirty.get(last)) {
                coalesced++;
            }
            dirty.set(last);
            pixels[last] = pixel.argb();
            applied++;
        }
        if (dirty.isEmpty()) {
            return null;
        }
        sequence++;
        var frame = header(1, dirty.cardinality() * 8);
        for (int i = dirty.nextSetBit(0); i >= 0; i = dirty.nextSetBit(i + 1)) {
            frame.putInt(i).putInt(pixels[i]);
        }
        return frame.array();
    }

    byte[] snapshot() {
        var frame = header(0, pixels.length * 4);
        frame.asIntBuffer().put(pixels);
        return frame.array();
    }

    private ByteBuffer header(int kind, int size) {
        return ByteBuffer.allocate(13 + size).put((byte) kind).putLong(sequence).putInt(last);
    }

    String counts() {
        return "received=" + received.sum() + "\nrejected=" + rejected.sum() + "\napplied=" + applied
                + "\ncoalesced=" + coalesced + "\ndropped=" + dropped.sum() + "\nsequence=" + sequence;
    }
}
