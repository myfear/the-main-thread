package com.example;

import java.nio.ByteBuffer;
import java.util.Optional;

public final class PixelAddressCodec {
    public static final int WIDTH = 128;
    public static final int HEIGHT = 64;
    private static final long PREFIX = 0xfd42_7069_7865_0001L;

    public static byte[] encode(Pixel pixel) {
        if (!valid(pixel)) {
            throw new IllegalArgumentException("Expected an opaque pixel inside the canvas");
        }
        return ByteBuffer.allocate(16).putLong(PREFIX)
                .putShort((short) pixel.x()).putShort((short) pixel.y()).putInt(pixel.argb()).array();
    }

    public static Optional<Pixel> decode(byte[] destination) {
        if (destination == null || destination.length != 16) {
            return Optional.empty();
        }
        var bytes = ByteBuffer.wrap(destination);
        if (bytes.getLong() != PREFIX) {
            return Optional.empty();
        }
        var pixel = new Pixel(Short.toUnsignedInt(bytes.getShort()),
                Short.toUnsignedInt(bytes.getShort()), bytes.getInt());
        return Optional.of(pixel).filter(PixelAddressCodec::valid);
    }

    private static boolean valid(Pixel pixel) {
        return pixel.x() >= 0 && pixel.x() < WIDTH && pixel.y() >= 0 && pixel.y() < HEIGHT
                && (pixel.argb() >>> 24) == 255;
    }

    private PixelAddressCodec() {
    }
}
