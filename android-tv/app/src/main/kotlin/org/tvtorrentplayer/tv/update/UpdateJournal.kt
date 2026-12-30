package org.tvtorrentplayer.tv.update

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.tvtorrentplayer.tv.BuildConfig

internal class UpdateJournal(context: Context) {
    private val prefs = context.getSharedPreferences("release_updates", Context.MODE_PRIVATE)

    fun checkDue() = UpdatePolicy.checkDue(
        System.currentTimeMillis(), prefs.getLong("checked", 0L), prefs.getInt("failures", 0),
    )

    fun checking() = prefs.edit(commit = true) { putLong("checked", System.currentTimeMillis()) }

    fun checkFailed() = prefs.edit(commit = true) { putInt("failures", (prefs.getInt("failures", 0) + 1).coerceAtMost(3)) }

    fun downloadFailed() = prefs.edit(commit = true) {
        remove("candidate")
        putLong("checked", System.currentTimeMillis())
    }

    fun remember(info: ReleaseInfo?) = prefs.edit(commit = true) {
        remove("failures")
        if (info == null) remove("candidate") else putString("candidate", Json.encodeToString(info))
    }

    fun candidate(): ReleaseInfo? = prefs.getString("candidate", null)?.let {
        runCatching {
            ReleaseInfo.parse(it, BuildConfig.APPLICATION_ID, BuildConfig.VERSION_CODE.toLong(), Build.VERSION.SDK_INT)
        }.getOrNull()
    }

    fun defer(code: Int) = prefs.edit {
        putInt("deferredCode", code)
        putLong("deferredAt", System.currentTimeMillis())
    }

    fun deferred(code: Int) = UpdatePolicy.snoozed(
        code, prefs.getInt("deferredCode", -1), System.currentTimeMillis(), prefs.getLong("deferredAt", 0L),
    )

    fun requestPermission() = prefs.edit { putLong("permission", System.currentTimeMillis()) }

    fun takePermissionRequest(): Boolean {
        val start = prefs.getLong("permission", 0L)
        if (start == 0L) return false
        prefs.edit { remove("permission") }
        return System.currentTimeMillis() - start in 0..600_000L
    }

    val sessionId get() = prefs.getInt("session", -1)

    fun sessionCreated(id: Int, code: Int) {
        if (!prefs.edit().putInt("session", id).putInt("expected", code).commit()) {
            throw UpdateException(UpdateError.SPACE)
        }
    }

    fun clearSession() = prefs.edit { remove("session") }

    fun installed(): Boolean {
        val installed = BuildConfig.VERSION_CODE
        val previous = prefs.getInt("installed", installed)
        val expected = prefs.getInt("expected", Int.MAX_VALUE)
        val replaced = installed > previous || installed >= expected
        prefs.edit {
            if (replaced) {

                val checked = prefs.getLong("checked", 0L)
                clear()
                putLong("checked", checked)
            }
            putInt("installed", installed)
        }
        return replaced
    }
}
