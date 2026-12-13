package com.khumam.gbaduo.update

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import com.khumam.gbaduo.R
import com.khumam.gbaduo.library.artwork.UrlHttp
import com.khumam.gbaduo.settings.AboutActivity
import java.io.File

/**
 * GBADuo ES: checks for a new release when the library opens, at most once every [INTERVAL_MS], and offers it.
 * "Actualizar" opens Acerca de, which downloads it and opens Android's installer. The player can skip one version
 * or turn the check off (Ajustes › Acerca de).
 */
object AutoUpdate {
    private const val PREFS = "updates"
    private const val KEY_ENABLED = "auto_check"
    private const val KEY_LAST = "last_check"
    private const val KEY_SKIPPED = "skipped_version"
    private const val INTERVAL_MS = 20L * 60 * 60 * 1000

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    /** Release notes are Markdown; the dialog shows them as plain text. */
    fun plain(markdown: String): String = markdown
        .replace("**", "")
        .replace(Regex("(?m)^#+\\s*"), "")
        .replace(Regex("(?m)^- "), "• ")
        .trim()

    fun checkOnStart(activity: Activity) {
        val prefs = prefs(activity)
        val now = System.currentTimeMillis()
        if (!enabled(activity) || now - prefs.getLong(KEY_LAST, 0L) < INTERVAL_MS) return
        prefs.edit().putLong(KEY_LAST, now).apply()
        Thread {
            val result = runCatching { AppUpdater(UrlHttp(), File(activity.cacheDir, "updates")).check() }.getOrNull()
            val release = (result as? UpdateCheck.Available)?.release ?: return@Thread
            if (release.version == prefs.getString(KEY_SKIPPED, null)) return@Thread
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                AlertDialog.Builder(activity)
                    .setTitle(activity.getString(R.string.update_auto_title, release.version))
                    .setMessage(plain(release.notes).take(700).ifBlank { activity.getString(R.string.update_auto_message) })
                    .setPositiveButton(R.string.update_auto_go) { _, _ ->
                        activity.startActivity(Intent(activity, AboutActivity::class.java).putExtra(AboutActivity.EXTRA_UPDATE_NOW, true))
                    }
                    .setNegativeButton(R.string.update_auto_later, null)
                    .setNeutralButton(R.string.update_auto_skip) { _, _ -> prefs.edit().putString(KEY_SKIPPED, release.version).apply() }
                    .show()
            }
        }.start()
    }
}
