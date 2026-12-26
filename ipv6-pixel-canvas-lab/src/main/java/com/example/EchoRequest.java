package com.example;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Optional;

final class EchoRequest {
    // DLT_NULL + IPv6 base header + ICMPv6 echo header. Never inspect echo data.
    static final int SNAPLEN = 4 + 40 + 8;
    static final String FILTER = "ip6 and dst net fd42:7069:7865:1::/64"
            + " and ip6[6] = 58 and ip6[40] = 128 and ip6[41] = 0";

    static Optional<Pixel> decode(byte[] frame, int wireLength) {
        if (frame == null || frame.length != SNAPLEN || wireLength < SNAPLEN) {
            return Optional.empty();
        }
        int family = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt();
        int payload = Short.toUnsignedInt(ByteBuffer.wrap(frame).getShort(8));
        if (family != 30 || (frame[4] & 0xf0) != 0x60 || payload < 8 || wireLength != 44 + payload
                || frame[10] != 58 || (frame[44] & 255) != 128 || frame[45] != 0) {
            return Optional.empty();
        }
        return PixelAddressCodec.decode(Arrays.copyOfRange(frame, 28, 44));
    }

    private EchoRequest() {
    }
}
