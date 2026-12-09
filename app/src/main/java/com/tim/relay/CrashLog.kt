package com.tim.relay

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Crash capture for boxes where logcat is unreachable (no ADB, locked-down firmware).
 * Writes the full stack trace to /sdcard/Download/relay-crash.txt, appended per run,
 * so any file manager on the box can read it.
 */
object CrashLog {

    fun path(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "relay-crash.txt")

    fun capture(context: Context, where: String, e: Throwable) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        runCatching {
            path(context).appendText(
                "==== $where ==== ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())}\n" +
                    "$sw\n\n")
        }
        android.util.Log.e("CrashLog", "captured at $where", e)
    }
}
