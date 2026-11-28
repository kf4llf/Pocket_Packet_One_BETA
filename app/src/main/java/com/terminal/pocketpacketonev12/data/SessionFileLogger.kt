package com.terminal.pocketpacketonev12.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileWriter

/**
 * Ephemeral session file logger for saving QSO transcripts to app cache.
 */
class SessionFileLogger(private val context: Context) {

    private val logFile: File
        get() = File(context.cacheDir, "qso_session.log")

    suspend fun appendLog(text: String) = withContext(Dispatchers.IO) {
        try {
            FileWriter(logFile, true).use { writer ->
                writer.append(text)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun clearLog() = withContext(Dispatchers.IO) {
        try {
            if (logFile.exists()) {
                logFile.delete()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun readLog(): String = withContext(Dispatchers.IO) {
        try {
            if (logFile.exists()) logFile.readText() else ""
        } catch (_: Exception) {
            ""
        }
    }
}
