package com.danilkinkin.buckwheat.capture

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureSaltTest {

    @Test
    fun generateMakes32RandomBytes() {
        val first = CaptureSalt.generate()
        val second = CaptureSalt.generate()
        assertEquals(CaptureSalt.SALT_BYTES, first.size)
        assertEquals(CaptureSalt.SALT_BYTES, second.size)
        // 32 random bytes: a collision would mean the generator is broken.
        assertNotEquals(first.toList(), second.toList())
    }

    @Test
    fun encodeIsLowercaseHexOfTheFullSalt() {
        val encoded = CaptureSalt.encode(ByteArray(CaptureSalt.SALT_BYTES) { it.toByte() })
        assertEquals(CaptureSalt.SALT_BYTES * 2, encoded.length)
        assertTrue(encoded.all { it.isDigit() || it in 'a'..'f' })
    }

    @Test
    fun encodeDecodeRoundTrips() {
        val salt = CaptureSalt.generate()
        assertArrayEquals(salt, CaptureSalt.decode(CaptureSalt.encode(salt)))
    }

    @Test
    fun decodeAcceptsUppercaseHex() {
        val salt = ByteArray(CaptureSalt.SALT_BYTES) { 0xAB.toByte() }
        assertArrayEquals(salt, CaptureSalt.decode(CaptureSalt.encode(salt).uppercase()))
    }

    @Test
    fun missingOrMalformedSaltDecodesToNull() {
        assertNull(CaptureSalt.decode(null))
        assertNull(CaptureSalt.decode(""))
        assertNull(CaptureSalt.decode("abcd"))
        assertNull(CaptureSalt.decode("z".repeat(CaptureSalt.SALT_BYTES * 2)))
        assertNull(CaptureSalt.decode("a".repeat(CaptureSalt.SALT_BYTES * 2 - 1)))
    }
}
