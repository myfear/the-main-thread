package com.example;

import java.net.NetworkInterface;
import java.util.concurrent.TimeoutException;
import java.util.function.ObjIntConsumer;

import org.pcap4j.core.BpfProgram;
import org.pcap4j.core.PcapHandle;
import org.pcap4j.core.PcapNetworkInterface;
import org.pcap4j.packet.namednumber.DataLinkType;

// Only for an account that already has BPF access.
final class LoopbackCapture implements PacketSource {
    @Override
    public void read(ObjIntConsumer<byte[]> sink) throws Exception {
        var loopback = NetworkInterface.getByName("lo0");
        if (!System.getProperty("os.name").equals("Mac OS X") || loopback == null
                || !loopback.isLoopback() || !loopback.isUp()) {
            throw new IllegalStateException("Expected macOS lo0");
        }
        try (var handle = new PcapHandle.Builder("lo0")
                .promiscuousMode(PcapNetworkInterface.PromiscuousMode.NONPROMISCUOUS)
                .snaplen(EchoRequest.SNAPLEN).timeoutMillis(50).immediateMode(true).build()) {
            if (!DataLinkType.NULL.equals(handle.getDlt())) {
                throw new IllegalStateException("Expected DLT_NULL");
            }
            handle.setFilter(EchoRequest.FILTER, BpfProgram.BpfCompileMode.OPTIMIZE);
            handle.setBlockingMode(PcapHandle.BlockingMode.NONBLOCKING);
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    var frame = handle.getNextRawPacketEx();
                    sink.accept(frame, handle.getOriginalLength());
                } catch (TimeoutException idle) {
                    Thread.sleep(10);
                }
            }
        }
    }
}
