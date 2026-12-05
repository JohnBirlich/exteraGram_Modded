package com.exteragram.messenger.backup;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class InvisibleEncryptorTest {

    @Test
    public void encodeAndDecode_roundTripsAsciiUnicodeAndEmpty() {
        assertEquals("", InvisibleEncryptor.decode(InvisibleEncryptor.encode("")));
        assertEquals("hello", InvisibleEncryptor.decode(InvisibleEncryptor.encode("hello")));
        String unicode = "Привет, exteraGram! \uD83D\uDE80";
        assertEquals(unicode, InvisibleEncryptor.decode(InvisibleEncryptor.encode(unicode)));
    }

    @Test
    public void decode_returnsOriginalOnMalformedInput() {
        String malformed = "not-invisible-data";
        assertEquals(malformed, InvisibleEncryptor.decode(malformed));
        String prefixedMalformed = "\u2001\u2002invalid";
        assertEquals(prefixedMalformed, InvisibleEncryptor.decode(prefixedMalformed));
    }
}
