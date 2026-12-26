package com.example;

import static com.example.Fixtures.PINK;
import static com.example.Fixtures.pcap;
import static com.example.Fixtures.request;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.Test;

class ProtocolTest {
    @Test
    void rawAddressRoundTripsWithoutTextParsing() {
        var encoded = PixelAddressCodec.encode(PINK);
        assertEquals("fd42706978650001000a0014ffdc0067", HexFormat.of().formatHex(encoded));
        assertEquals(PINK, PixelAddressCodec.decode(encoded).orElseThrow());
        var white = new Pixel(0, 0, 0xffffffff);
        assertArrayEquals(InetAddress.ofLiteral("fd42:7069:7865:1::ffff:ffff").getAddress(),
                PixelAddressCodec.encode(white));
        assertEquals(4294967295L, Integer.toUnsignedLong(white.argb()));
        var last = new Pixel(127, 63, 0xff000000);
        assertEquals(last, PixelAddressCodec.decode(PixelAddressCodec.encode(last)).orElseThrow());
    }

    @Test
    void rejectsWrongDimensionsAlphaNetworkAndLengths() {
        for (var pixel : List.of(new Pixel(-1, 0, -1), new Pixel(128, 0, -1), new Pixel(0, -1, -1),
                new Pixel(0, 64, -1), new Pixel(0, 0, 0x80abcdef))) {
            assertThrows(IllegalArgumentException.class, () -> PixelAddressCodec.encode(pixel));
        }
        for (String invalid : List.of("fd42:7069:7865:2:a:14:ffdc:67", "fd42:7069:7865:1:80:14:ffdc:67",
                "fd42:7069:7865:1:a:40:ffdc:67", "fd42:7069:7865:1:ffff:14:ffdc:67",
                "fd42:7069:7865:1:a:14:fedc:67", "::1", "127.0.0.1")) {
            assertTrue(PixelAddressCodec.decode(InetAddress.ofLiteral(invalid).getAddress()).isEmpty());
        }
        assertTrue(PixelAddressCodec.decode(null).isEmpty());
        assertTrue(PixelAddressCodec.decode(new byte[17]).isEmpty());
    }

    @Test
    void rejectsRepliesFragmentsHeadersAndTruncation() {
        assertEquals(PINK, EchoRequest.decode(request(PINK), 60).orElseThrow());
        for (int[] patch : new int[][] { { 0, 2 }, { 4, 0x45 }, { 9, 7 }, { 10, 0 }, { 10, 44 }, { 10, 17 },
                { 28, 1 }, { 44, 129 }, { 45, 1 } }) {
            var frame = request(PINK);
            frame[patch[0]] = (byte) patch[1];
            assertTrue(EchoRequest.decode(frame, 60).isEmpty(), "offset " + patch[0]);
        }
        for (int length = 0; length < 52; length++) {
            assertTrue(EchoRequest.decode(Arrays.copyOf(request(PINK), length), 60).isEmpty());
        }
        assertTrue(EchoRequest.decode(request(PINK), 59).isEmpty());
        assertTrue(EchoRequest.decode(request(PINK), 61).isEmpty());
    }

    @Test
    void pcapReplayAcceptsOnlyTheRequest() throws Exception {
        var reply = request(PINK);
        reply[44] = (byte) 129;
        var state = new CanvasState();
        PacketSource.pipe(new ByteArrayInputStream(pcap(request(PINK), reply))).read(state::receive);
        state.advance();
        assertEquals("received=2\nrejected=1\napplied=1\ncoalesced=0\ndropped=0\nsequence=1", state.counts());
    }

    @Test
    void refusesInvalidPcapBeforeAllocatingFromLengths() {
        var file = pcap(request(PINK));
        for (int length : new int[] { 0, 23, 31, 39, 90 }) {
            rejects(Arrays.copyOf(file, length));
        }
        for (int offset : new int[] { 0, 4, 16, 20, 35, 39 }) {
            var bad = file.clone();
            bad[offset] = (byte) 255;
            rejects(bad);
        }
    }

    private void rejects(byte[] invalid) {
        var source = PacketSource.pipe(new ByteArrayInputStream(invalid));
        assertThrows(IOException.class, () -> source.read((frame, size) -> {
            throw new AssertionError("Unexpected frame");
        }));
    }
}
