package com.afa.gold

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Persists uncaught Android exceptions so abrupt UI exits can be diagnosed after relaunch. */
object CrashJournal {
    private lateinit var file: File
    fun install(context: Context) {
        file = File(context.filesDir, "afa-crash.log")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                file.parentFile?.mkdirs()
                file.appendText("\n--- $stamp • ${thread.name} ---\n")
                file.appendText(error.stackTraceToString().take(24000))
                file.appendText("\n")
            }
            previous?.uncaughtException(thread, error)
        }
    }
    fun read(context: Context): String = runCatching {
        File(context.filesDir, "afa-crash.log").takeIf { it.exists() }?.readText()?.takeLast(24000) ?: "NO CRASH LOG RECORDED"
    }.getOrDefault("CRASH LOG READ FAILED")
    fun clear(context: Context) { runCatching { File(context.filesDir, "afa-crash.log").delete() } }
}