package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.engine.Ax25Mode
import org.junit.Assert.assertEquals
import org.junit.Test

class TncCommandParserTest {

    @Test
    fun testShortestUniqueAbbreviationMatching() {
        val store = TncParameterStore()
        val mheard = MheardBuffer()
        val parser = TncCommandParser(store, mheard)

        // MYCALL test
        val resMy = parser.parseAndExecute("MY W1AW-5")
        assertEquals("MYCALL set to W1AW-5", resMy.responseText)
        assertEquals("W1AW-5", store.myCall.formatted)

        // MYALIAS test
        val resAlias = parser.parseAndExecute("MYA TEMP-1")
        assertEquals("MYALIAS set to TEMP-1", resAlias.responseText)
        assertEquals("TEMP-1", store.myAlias)

        // PACLEN test
        val resPac = parser.parseAndExecute("PAC 200")
        assertEquals("PACLEN set to 200", resPac.responseText)
        assertEquals(200, store.paclen)

        // CONNECT command test
        val resConn = parser.parseAndExecute("C N0CALL")
        assertEquals(CommandAction.CONNECT, resConn.action)
        assertEquals("N0CALL", resConn.targetCallsign?.formatted)

        // PRESET 9600 test
        parser.parseAndExecute("PRESET 9600")
        assertEquals(Ax25Mode.AX25_V2_2, store.mode)
        assertEquals(256, store.paclen)
        assertEquals(7, store.maxFrame)
    }
}
