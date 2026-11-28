package com.terminal.pocketpacketonev12.tnc

import com.terminal.pocketpacketonev12.protocol.ax25.Ax25Frame
import com.terminal.pocketpacketonev12.protocol.ax25.Ax25FrameType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TncMonitorFormatter {

    fun format(frame: Ax25Frame, isReceived: Boolean, port: Int): String {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val dir = if (isReceived) "R" else "T"

        val src = frame.address.source.formatted
        val dest = frame.address.destination.formatted
        val via = if (frame.address.digipeaters.isNotEmpty()) {
            " via " + frame.address.digipeaters.joinToString(",") { it.formatted }
        } else ""

        val ctrl = frame.control
        val pf = if (ctrl.pollFinal) "P" else "F"
        val cr = if (frame.isCommand) "C" else "R"

        val meta = when (ctrl.frameType) {
            Ax25FrameType.I_FRAME -> "<I $cr $pf S${ctrl.sendSequence} R${ctrl.receiveSequence}>"
            Ax25FrameType.RR, Ax25FrameType.RNR, Ax25FrameType.REJ, Ax25FrameType.SREJ ->
                "<${ctrl.frameType.name} $cr $pf R${ctrl.receiveSequence}>"
            Ax25FrameType.UI -> "<UI $cr $pf>"
            Ax25FrameType.SABM, Ax25FrameType.SABME -> "<C $cr $pf>" // SABM connect request
            Ax25FrameType.DISC -> "<DISC $cr $pf>"
            Ax25FrameType.UA -> "<UA $cr $pf>"
            Ax25FrameType.DM -> "<DM $cr $pf>"
            else -> "<${ctrl.frameType.name} $cr $pf>"
        }

        val rawInfo = if (frame.info.isNotEmpty()) {
            String(frame.info, Charsets.US_ASCII)
        } else ""

        // Transcode / sanitize unprintable ASCII characters (like vertical tab 0x0B, control codes, etc.)
        val sanitizedInfo = buildString {
            for (ch in rawInfo) {
                if (ch == '\r' || ch == '\n' || ch == '\t' || (ch.code in 32..126)) {
                    append(ch)
                } else {
                    append(' ') // replace unprintable control characters with space
                }
            }
        }

        val infoPart = if (sanitizedInfo.isNotEmpty()) ":$sanitizedInfo" else ""

        return "$timeStr $dir $src>$dest$via Port=$port $meta$infoPart\n"
    }
}
