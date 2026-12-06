package com.terminal.pocketpacketonev12.transport

enum class OperatingMode {
    DUMB_TERMINAL,
    TNC2_KISS
}

/**
 * Strongly-typed connection profiles for isolating transport configurations.
 */
sealed interface ConnectionProfile {
    val id: String
    val name: String
    val defaultMode: OperatingMode

    data class UsbSerial(
        override val id: String = "USB_OTG",
        override val name: String = "USB OTG Hardware TNC",
        override val defaultMode: OperatingMode = OperatingMode.TNC2_KISS,
        val baudRate: Int = 9600,
        val vendorId: Int = 0,
        val productId: Int = 0,
    ) : ConnectionProfile

    data class Bluetooth(
        override val id: String = "BLUETOOTH",
        override val name: String = "Bluetooth Classic SPP TNC",
        override val defaultMode: OperatingMode = OperatingMode.TNC2_KISS,
        val deviceAddress: String = "",
        val deviceName: String = "",
    ) : ConnectionProfile

    data class Tcp(
        override val id: String = "TCP_KISS",
        override val name: String = "TCP KISS Dire Wolf Socket",
        override val defaultMode: OperatingMode = OperatingMode.TNC2_KISS,
        val host: String = "127.0.0.1",
        val port: Int = 8001,
    ) : ConnectionProfile

    data class SoundModem(
        override val id: String = "SOUNDMODEM",
        override val name: String = "Software AFSK Audio Modem",
        override val defaultMode: OperatingMode = OperatingMode.TNC2_KISS,
        val sampleRate: Int = 48000,
        val useUsbAudio: Boolean = false,
        val volume: Float = 0.95f,
    ) : ConnectionProfile

    data class QtTermTcp(
        override val id: String = "QTTERM_TCP",
        override val name: String = "QTTerm TCP BPQ Host Direct",
        override val defaultMode: OperatingMode = OperatingMode.DUMB_TERMINAL,
        val host: String = "10.0.2.2",
        val port: Int = 8010,
        val user: String = "W1AW",
        val pass: String = "",
    ) : ConnectionProfile
}
