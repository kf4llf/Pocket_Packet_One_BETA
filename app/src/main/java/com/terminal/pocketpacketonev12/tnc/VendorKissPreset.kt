package com.terminal.pocketpacketonev12.tnc

/**
 * Multi-vendor KISS ON / KISS OFF Command Macro Presets for Kantronics, AEA/Timewave, MFJ/TAPR2, and Kenwood.
 */
enum class VendorKissPreset(
    val vendorName: String,
    val kissOnCommands: List<String>,
    val kissOffSequence: ByteArray
) {
    KANTRONICS(
        vendorName = "Kantronics (KPC-3+ / KAM)",
        kissOnCommands = listOf("INTFACE KISS", "RESET"),
        kissOffSequence = byteArrayOf(0xC0.toByte(), 0xFF.toByte(), 0xC0.toByte())
    ),
    AEA_TIMEWAVE(
        vendorName = "AEA / Timewave (PK-232 / DSP-2232)",
        kissOnCommands = listOf("KISS", "RESTART"),
        kissOffSequence = byteArrayOf(0xC0.toByte(), 0xFF.toByte(), 0xC0.toByte())
    ),
    MFJ_TAPR2(
        vendorName = "MFJ / TAPR TNC2",
        kissOnCommands = listOf("KISS ON", "RESTART"),
        kissOffSequence = byteArrayOf(0xC0.toByte(), 0xFF.toByte(), 0xC0.toByte())
    ),
    KENWOOD(
        vendorName = "Kenwood (TM-D710 / TH-D72)",
        kissOnCommands = listOf("PKT", "KISS ON", "RESET"),
        kissOffSequence = byteArrayOf(0xC0.toByte(), 0xFF.toByte(), 0xC0.toByte())
    )
}
