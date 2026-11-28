package com.terminal.pocketpacketonev12.protocol.ax25

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ax25CallsignAndAddressTest {

    @Test
    fun testCallsignEncodingAndDecoding() {
        val original = Ax25Callsign(call = "N0CALL", ssid = 10, hasBeenRepeated = true, commandResponseBit = true)

        val encoded = original.encode(isLastAddress = true)
        assertEquals(7, encoded.size)

        val (decoded, isLast) = Ax25Callsign.decode(encoded)

        assertEquals("N0CALL", decoded.call)
        assertEquals(10, decoded.ssid)
        assertTrue(isLast)
        assertTrue(decoded.hasBeenRepeated)
    }

    @Test
    fun testAddressEncodingAndDecoding() {
        val dest = Ax25Callsign(call = "APRS", ssid = 0)
        val src = Ax25Callsign(call = "W1AW", ssid = 1)
        val digi1 = Ax25Callsign(call = "WIDE1", ssid = 1, hasBeenRepeated = true)
        val digi2 = Ax25Callsign(call = "WIDE2", ssid = 1, hasBeenRepeated = false)

        val address = Ax25Address(destination = dest, source = src, digipeaters = listOf(digi1, digi2))

        val encoded = address.encode(isCommand = true)
        assertEquals(28, encoded.size) // 4 callsigns * 7 bytes

        val (decoded, bytesConsumed, isCommand) = Ax25Address.decode(encoded)

        assertEquals(28, bytesConsumed)
        assertTrue(isCommand)
        assertEquals("APRS", decoded.destination.call)
        assertEquals(0, decoded.destination.ssid)
        assertEquals("W1AW", decoded.source.call)
        assertEquals(1, decoded.source.ssid)
        assertEquals(2, decoded.digipeaters.size)
        assertEquals("WIDE1", decoded.digipeaters[0].call)
        assertTrue(decoded.digipeaters[0].hasBeenRepeated)
        assertEquals("WIDE2", decoded.digipeaters[1].call)
        assertFalse(decoded.digipeaters[1].hasBeenRepeated)
    }
}
