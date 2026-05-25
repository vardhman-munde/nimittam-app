package com.example.nimittam.util

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugLogger {

    private const val TAG = "Nimittam"
    private var logFile: File? = null

    fun init(context: Context) {
        val logDir = File(context.filesDir, "logs")
        if (!logDir.exists()) logDir.mkdirs()

        logFile = File(logDir, "app_${System.currentTimeMillis()}.log")
        log("Logger initialized")
    }

    fun d(message: String) {
        Log.d(TAG, message)
        log("D: $message")
    }

    fun i(message: String) {
        Log.i(TAG, message)
        log("I: $message")
    }

    fun w(message: String) {
        Log.w(TAG, message)
        log("W: $message")
    }

    fun e(message: String, throwable: Throwable? = null) {
        Log.e(TAG, message, throwable)
        log("E: $message${if (throwable != null) "\n${throwable.stackTraceToString()}" else ""}")
    }

    fun log(message: String) {
        try {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            logFile?.appendText("$timestamp $message\n")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write log: ${e.message}")
        }
    }

    fun getLogPath(): String? = logFile?.absolutePath

    fun getLogs(): String {
        return try {
            logFile?.readText() ?: "No logs"
        } catch (e: Exception) {
            "Error reading logs: ${e.message}"
        }
    }

    fun clear() {
        try {
            logFile?.delete()
            log("Logger initialized")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to clear logs: ${e.message}")
        }
    }
}