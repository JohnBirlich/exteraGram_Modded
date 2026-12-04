package com.exteragram.messenger.ai.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;

public class ProxyDnsTest {

    @Test
    public void buildDnsQuery_rejectsInvalidInputs() {
        assertEquals(0, ProxyDns.buildDnsQuery(null).length);
        assertEquals(0, ProxyDns.buildDnsQuery("").length);
        assertEquals(0, ProxyDns.buildDnsQuery("a".repeat(64) + ".com").length);
        assertTrue(ProxyDns.buildDnsQuery("example.com").length > 12);
    }

    @Test
    public void parseDnsResponse_parsesValidARecord() {
        ByteBuffer buf = ByteBuffer.allocate(64);
        buf.putShort((short) 0x1234);
        buf.putShort((short) 0x8180);
        buf.putShort((short) 1); // questions
        buf.putShort((short) 1); // answers
        buf.putShort((short) 0);
        buf.putShort((short) 0);
        // Question: example.com A IN
        buf.put((byte) 7).put("example".getBytes());
        buf.put((byte) 3).put("com".getBytes());
        buf.put((byte) 0);
        buf.putShort((short) 1);
        buf.putShort((short) 1);
        // Answer: pointer to offset 12, A IN TTL=60, rdlen=4 -> 93.184.216.34
        buf.putShort((short) 0xC00C);
        buf.putShort((short) 1);
        buf.putShort((short) 1);
        buf.putInt(60);
        buf.putShort((short) 4);
        buf.put(new byte[]{(byte) 93, (byte) 184, (byte) 216, 34});

        byte[] packet = new byte[buf.position()];
        buf.flip();
        buf.get(packet);

        List<String> result = ProxyDns.parseDnsResponse(packet);
        assertEquals(Collections.singletonList("93.184.216.34"), result);
    }

    @Test
    public void parseDnsResponse_handlesTruncatedOrMalformedPacketsSafely() {
        assertTrue(ProxyDns.parseDnsResponse(null).isEmpty());
        assertTrue(ProxyDns.parseDnsResponse(new byte[4]).isEmpty());

        // Header claims 1 question & 1 answer, but packet ends immediately
        byte[] truncated = new byte[]{0x12, 0x34, (byte) 0x81, (byte) 0x80, 0, 1, 0, 1, 0, 0, 0, 0};
        assertTrue(ProxyDns.parseDnsResponse(truncated).isEmpty());

        // Malformed A record with rdLength = 2
        ByteBuffer buf = ByteBuffer.allocate(32);
        buf.putShort((short) 0x1234);
        buf.putShort((short) 0x8180);
        buf.putShort((short) 0);
        buf.putShort((short) 1);
        buf.putShort((short) 0);
        buf.putShort((short) 0);
        buf.put((byte) 0);
        buf.putShort((short) 1); // A
        buf.putShort((short) 1); // IN
        buf.putInt(60);
        buf.putShort((short) 2); // invalid rdLength for A
        buf.putShort((short) 0x0102);

        byte[] malformed = new byte[buf.position()];
        buf.flip();
        buf.get(malformed);
        assertTrue(ProxyDns.parseDnsResponse(malformed).isEmpty());
    }
}
