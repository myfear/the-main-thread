package com.example;

import java.net.Inet6Address;
import java.util.Arrays;
import java.util.HexFormat;

import org.pcap4j.core.BpfProgram;
import org.pcap4j.core.PcapHandle;
import org.pcap4j.core.Pcaps;
import org.pcap4j.packet.namednumber.DataLinkType;

import com.sun.jna.Native;

/** Read the bounded preflight capture from a pipe, never a network device as root. */
public final class Probe {
    public static void main(String[] args) throws Exception {
        System.out.printf("%s JNA %s %s%n", System.getProperty("os.arch"), Native.VERSION, Pcaps.libVersion());
        var filter = Pcaps.compileFilter(EchoRequest.SNAPLEN, DataLinkType.NULL,
                EchoRequest.FILTER, BpfProgram.BpfCompileMode.OPTIMIZE, PcapHandle.PCAP_NETMASK_UNKNOWN);
        try {
            if (args.length == 0) {
                System.out.println("Compiled lo0 request filter");
                return;
            }
            try (var handle = Pcaps.openOffline("-")) {
                System.out.println("DLT " + handle.getDlt());
                if (!DataLinkType.NULL.equals(handle.getDlt())) {
                    throw new IllegalStateException("Expected DLT_NULL");
                }
                byte[] expected = Inet6Address.ofLiteral(args[0]).getAddress();
                for (int i = 0; i < 2; i++) {
                    var frame = handle.getNextRawPacketEx();
                    if (frame.length != EchoRequest.SNAPLEN) {
                        throw new IllegalStateException("Expected 52 captured bytes");
                    }
                    var pixel = EchoRequest.decode(frame, handle.getOriginalLength());
                    boolean accepted = filter.applyFilter(frame);
                    int type = frame[44] & 255;
                    System.out.printf("family=%s type=%d captured=%d wire=%d filter=%b%n",
                            HexFormat.of().formatHex(frame, 0, 4), type, frame.length, handle.getOriginalLength(), accepted);
                    if (type != 128 + i || frame[45] != 0) {
                        throw new IllegalStateException("Expected one request followed by a reply");
                    }
                    if (i == 0) {
                        if (!Arrays.equals(expected, Arrays.copyOfRange(frame, 28, 44))) {
                            throw new IllegalStateException("Destination mismatch");
                        }
                        System.out.println("destination=" + HexFormat.of().formatHex(expected));
                    }
                    if (i == 0 && !args[0].equals("::1")) {
                        var paint = pixel.orElseThrow();
                        if (!accepted || !Arrays.equals(expected, PixelAddressCodec.encode(paint))) {
                            throw new IllegalStateException("Filter or address mismatch");
                        }
                        System.out.printf("paint (%d,%d) %08x%n", paint.x(), paint.y(), paint.argb());
                    } else if (pixel.isPresent() || accepted) {
                        throw new IllegalStateException("Unexpected paint");
                    }
                }
            }
        } finally {
            filter.free();
        }
    }
}
