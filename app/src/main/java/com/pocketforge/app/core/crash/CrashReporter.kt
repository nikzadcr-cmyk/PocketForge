package com.pocketforge.app.core.crash

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import com.pocketforge.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * On-device crash capture (no external service, privacy-first, spec §40).
 *
 * Every uncaught exception is written to filesDir/crash-reports/ before the
 * default handler kills the process. On the next launch the app shows a banner
 * (Home screen) with the newest trace and Copy / Share / Dismiss actions, so a
 * crash on ANY device can be reported back without adb/logcat.
 */
object CrashReporter {

    private const val DIR = "crash-reports"
    private const val MAX_REPORTS = 5
    private const val MAX_TRACE_CHARS = 60_000

    fun install(context: Context) {
        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                writeReport(dir, thread?.name ?: "?", throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun writeReport(dir: File, threadName: String, t: Throwable) {
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val file = File(dir, "crash-$stamp.txt")
        val trace = t.stackTraceToString().let {
            if (it.length > MAX_TRACE_CHARS) it.take(MAX_TRACE_CHARS) + "\n… truncated" else it
        }
        file.writeText(
            buildString {
                appendLine("PocketForge crash report")
                appendLine("Version : ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Android : ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Device  : ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
                appendLine("Thread  : $threadName")
                appendLine("Time    : $stamp")
                appendLine()
                appendLine(trace)
                var cause = t.cause
                while (cause != null) {
                    appendLine()
                    appendLine("Caused by:")
                    appendLine(cause.stackTraceToString())
                    cause = cause.cause
                }
            }
        )
        // Keep only the newest MAX_REPORTS files.
        dir.listFiles()?.sortedByDescending { it.name }?.drop(MAX_REPORTS)?.forEach { it.delete() }
    }

    /** All pending crash reports, oldest first. */
    fun pending(context: Context): List<File> =
        File(context.filesDir, DIR).listFiles()?.sortedBy { it.name }?.toList() ?: emptyList()

    /** Deletes all reports (user tapped Dismiss). */
    fun clear(context: Context) {
        File(context.filesDir, DIR).listFiles()?.forEach { it.delete() }
    }

    /** Best-effort copy of a trace to the clipboard (must run on main thread). */
    fun copyToClipboard(context: Context, text: String) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val label = "PocketForge crash trace"
            if (Build.VERSION.SDK_INT >= 33) {
                cm.setPrimaryClip(
                    ClipData(ClipDescription(label, arrayOf("text/plain")), ClipData.Item(text))
                )
            } else {
                @Suppress("DEPRECATION")
                cm.setPrimaryClip(ClipData.newPlainText(label, text))
            }
        }
    }

    /** Best-effort share sheet for the trace text. */
    fun share(context: Context, text: String) {
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "PocketForge crash report")
                putExtra(Intent.EXTRA_TEXT, text.take(100_000))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Reads a report file; never throws. Prefer calling inside a coroutine. */
    fun readReport(f: File): String = runCatching { f.readText() }.getOrDefault(f.name)
}
