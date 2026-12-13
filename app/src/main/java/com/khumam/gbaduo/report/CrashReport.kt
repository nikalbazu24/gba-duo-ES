package com.khumam.gbaduo.report

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.khumam.gbaduo.BuildConfig
import com.khumam.gbaduo.R
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Error reports for GBADuo ES. A crash in Kotlin is written to a file as it happens; a crash in native code
 * (the emulator core) or a freeze is found on the next start through Android's record of how the app last
 * closed. Either way, the next time the library opens it offers to send the report, which opens a prefilled
 * issue on the GitHub repo: the owner gets it by email. Nothing is sent without the player's tap.
 */
object CrashReport {

    const val REPO = "nikalbazu24/gba-duo-ES"
    private const val FILE = "crash-report.txt"
    private const val PREFS = "crash_report"
    private const val KEY_LAST_EXIT = "last_exit_handled"
    private const val MAX_TRACE = 5000

    /** Call once from Application.onCreate. */
    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                File(app.filesDir, FILE).writeText(header() + "Hilo: ${thread.name}\n\n" + trace)
            } catch (_: Throwable) {
                // Never let the report hide the crash itself.
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Shows the offer to send a report, if the app closed badly last time. Call from the first screen. */
    fun offerIfPending(activity: Activity) {
        val report = pending(activity) ?: return
        AlertDialog.Builder(activity)
            .setTitle(R.string.crash_title)
            .setMessage(R.string.crash_message)
            .setPositiveButton(R.string.crash_send) { _, _ ->
                clear(activity)
                send(activity, report)
            }
            .setNegativeButton(R.string.crash_discard) { _, _ -> clear(activity) }
            .setCancelable(false)
            .show()
    }

    private fun pending(context: Context): String? {
        val file = File(context.filesDir, FILE)
        if (file.isFile) return file.readText()
        return lastBadExit(context)
    }

    /** A native crash or freeze newer than the last one handled, as a report. */
    private fun lastBadExit(context: Context): String? {
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val exit = try {
            am.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull()
        } catch (_: Exception) {
            null
        } ?: return null
        val handled = prefs(context).getLong(KEY_LAST_EXIT, 0L)
        if (exit.timestamp <= handled) return null
        val kind = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Cierre en el emulador (código nativo)"
            ApplicationExitInfo.REASON_ANR -> "La app se congeló"
            ApplicationExitInfo.REASON_CRASH -> "Cierre de la app"
            else -> {
                // A normal exit: remember it so older bad exits are never offered.
                prefs(context).edit().putLong(KEY_LAST_EXIT, exit.timestamp).apply()
                return null
            }
        }
        val trace = try {
            exit.traceInputStream?.bufferedReader()?.use { it.readText() }
        } catch (_: Exception) {
            null
        }
        return header() + "Tipo: $kind\nHora: ${stamp(exit.timestamp)}\nDetalle: ${exit.description ?: "—"}\n\n" + (trace ?: "")
    }

    private fun clear(context: Context) {
        File(context.filesDir, FILE).delete()
        val am = context.getSystemService(ActivityManager::class.java)
        val latest = try {
            am?.getHistoricalProcessExitReasons(null, 0, 1)?.firstOrNull()?.timestamp
        } catch (_: Exception) {
            null
        }
        prefs(context).edit().putLong(KEY_LAST_EXIT, latest ?: System.currentTimeMillis()).apply()
    }

    private fun send(activity: Activity, report: String) {
        val firstLine = report.lineSequence().firstOrNull { it.startsWith("Tipo:") || it.contains("Exception") || it.contains("Error") }
            ?.take(80) ?: "Cierre inesperado"
        val body = "**¿Qué estabas haciendo cuando pasó?** (opcional)\n\n\n" +
            "```\n" + report.take(MAX_TRACE) + "\n```"
        val url = Uri.parse("https://github.com/$REPO/issues/new").buildUpon()
            .appendQueryParameter("title", "Error: $firstLine")
            .appendQueryParameter("body", body)
            .appendQueryParameter("labels", "error")
            .build()
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, url))
        } catch (_: Exception) {
            // No browser: nothing more to do.
        }
    }

    private fun header() =
        "GBADuo ES ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Equipo: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n"

    private fun stamp(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ms))

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
