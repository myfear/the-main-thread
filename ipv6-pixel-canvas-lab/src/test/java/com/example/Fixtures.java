package com.example;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Fixtures {
    static final Pixel PINK = new Pixel(10, 20, 0xffdc0067);
    static final Pixel CYAN = new Pixel(11, 21, 0xff00c8c8);

    static byte[] request(Pixel pixel) {
        var frame = ByteBuffer.allocate(52);
        frame.put(0, (byte) 30).put(4, (byte) 0x60).putShort(8, (short) 16);
        frame.put(10, (byte) 58).put(11, (byte) 64).put(27, (byte) 1);
        frame.position(28).put(PixelAddressCodec.encode(pixel)).put((byte) 128);
        return frame.array();
    }

    // Only the captured header bytes. No traffic or real sender data.
    static byte[] pcap(byte[]... frames) {
        var bytes = ByteBuffer.allocate(24 + frames.length * 68).order(ByteOrder.LITTLE_ENDIAN);
        bytes.putInt(0xa1b2c3d4).putShort((short) 2).putShort((short) 4);
        bytes.position(16).putInt(52).putInt(0);
        for (var frame : frames) {
            bytes.putLong(0).putInt(52).putInt(60).put(frame);
        }
        return bytes.array();
    }
}
