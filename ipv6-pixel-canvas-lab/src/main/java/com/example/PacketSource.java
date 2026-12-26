package com.example;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.ObjIntConsumer;

@FunctionalInterface
interface PacketSource {
    void read(ObjIntConsumer<byte[]> sink) throws Exception;

    // Apple's classic, little-endian pcap stream, also used for portable test replay.
    static PacketSource pipe(InputStream input) {
        return sink -> {
            var header = readExactly(input, 24);
            if (header.getInt() != 0xa1b2c3d4 || header.getShort() != 2 || header.getShort() != 4
                    || header.getInt(16) != EchoRequest.SNAPLEN || header.getInt(20) != 0) {
                throw new IOException("Expected a macOS DLT_NULL pcap with snaplen 52");
            }
            while (!Thread.currentThread().isInterrupted()) {
                var record = input.readNBytes(16);
                if (record.length == 0) {
                    return;
                }
                if (record.length != 16) {
                    throw new IOException("Truncated record");
                }
                var lengths = ByteBuffer.wrap(record).order(ByteOrder.LITTLE_ENDIAN);
                int captured = lengths.getInt(8);
                int original = lengths.getInt(12);
                if (captured < 0 || captured > EchoRequest.SNAPLEN || original < captured || original > 65579) {
                    throw new IOException("Invalid pcap lengths");
                }
                sink.accept(readExactly(input, captured).array(), original);
            }
        };
    }

    private static ByteBuffer readExactly(InputStream input, int length) throws IOException {
        var bytes = input.readNBytes(length);
        if (bytes.length != length) {
            throw new IOException("Truncated pcap stream");
        }
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }
}
