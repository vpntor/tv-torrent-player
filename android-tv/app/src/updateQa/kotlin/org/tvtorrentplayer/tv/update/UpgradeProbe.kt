package org.tvtorrentplayer.tv.update

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.room.Room
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication
import org.tvtorrentplayer.tv.data.UpdateSettings
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingDatabase
import org.tvtorrentplayer.tv.data.continuewatching.ContinueWatchingEntry
import org.tvtorrentplayer.tv.download.TransferWork
import org.tvtorrentplayer.tv.search.ReleaseMember
import org.tvtorrentplayer.tv.ui.playback.PlaybackActivity
import org.tvtorrentplayer.tv.ui.playback.PlaybackVideoFragment
import java.net.URL

class UpgradeProbe : Instrumentation() {
    private var operation = ""

    override fun onCreate(arguments: Bundle) {
        super.onCreate(arguments)
        operation = arguments.getString("operation", "verify")
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {

            runOnMainSync { }
            val app = TvApplication.from(targetContext)
            check(app.packageName == "org.tvtorrentplayer.tv.updateqa")
            runBlocking {
                val settings = app.settingsRepository
                val entry = ContinueWatchingEntry(
                    "https://example.invalid/qa", "magnet:?xt=urn:btih:fixture", 123_456L, 600_000L,
                    "Upgrade test", "Upgrade test", 2026, null, 123456789L, null, null, 1_500_000L, 456789L,
                )
                when (operation) {
                    "clean" -> {
                        val initial = settings.settings.first()
                        check(initial.homeNodeAddressRaw.isEmpty() && !initial.searchViaHomeNode && initial.officialProxyEnabled)
                        check(settings.updateSettings.first() == UpdateSettings())
                        check(app.continueWatchingRepository.listAll().isEmpty())
                        check(app.bookmarkRepository.items.value.isEmpty())
                        checkMigration(app, entry)
                    }
                    "seed" -> {
                        settings.setMinSeeders(123)
                        app.recentSearchesRepository.addQuery("Upgrade test")
                        app.ruTrackerSessionStore.saveToken("fixture-only", Long.MAX_VALUE)
                        app.bookmarkRepository.save(
                            listOf(ReleaseMember(entry.release_url, entry.display_title, null, 11, 0, emptyList(), null, null)),
                            entry.display_title, entry.year, null, 0,
                        )
                        app.continueWatchingRepository.upsert(entry)
                    }
                    "verify" -> {
                        check(settings.settings.first().minSeeders == 123)
                        check(app.recentSearchesRepository.recentQueries.first().contains("Upgrade test"))
                        check(app.ruTrackerSessionStore.session.first()?.token == "fixture-only")
                        val bookmark = app.bookmarkRepository.items.value.single()
                        check(app.bookmarkRepository.membersOf(bookmark).single().url == entry.release_url)
                        check(app.continueWatchingRepository.get(entry.release_url) == entry)
                    }
                    "cleanup" -> {
                        check(app.cacheDir.resolve("release-update").listFiles().orEmpty().isEmpty())
                        check(app.packageManager.packageInstaller.mySessions.isEmpty())
                    }
                    "ru", "en", "uk" -> settings.setUiLanguage(operation)
                    "auto" -> settings.setUpdateSettings(UpdateSettings(installWhenIdle = true))
                    "manual" -> settings.setUpdateSettings(UpdateSettings(automaticChecks = false, backgroundDownload = false))
                    "playback" -> withTimeout(60_000) { checkPlayback(app) }
                    "transfer" -> withTimeout(60_000) { checkTransfer(app) }
                    "rejected" -> withTimeout(60_000) { checkFailure(app, UpdateError.INVALID) }
                    "offline" -> withTimeout(60_000) { checkFailure(app, UpdateError.NETWORK) }
                    "missing" -> withTimeout(60_000) { checkFailure(app, UpdateError.UNAVAILABLE) }
                    "current" -> withTimeout(60_000) {
                        startPlayer(app).state.first { it.phase == Phase.CURRENT }
                    }
                    "opt-out" -> withTimeout(60_000) {
                        settings.setUpdateSettings(UpdateSettings(automaticChecks = false, backgroundDownload = false))
                        val controller = startPlayer(app)
                        controller.options.first { !it.automaticChecks }
                        delay(1_500)
                        check(controller.state.value.phase == Phase.IDLE)
                        runOnMainSync { controller.check() }
                        controller.state.first { it.phase == Phase.AVAILABLE }
                        delay(1_500)
                        check(controller.state.value.phase == Phase.AVAILABLE && controller.notice.value == null)
                    }
                    else -> error("Unknown test operation")
                }
            }
            result.putString("result", "PASS $operation build ${BuildConfig.VERSION_CODE}")
            finish(Activity.RESULT_OK, result)
        } catch (e: Throwable) {
            result.putString("result", "FAIL $operation ${e.javaClass.simpleName} ${e.stackTrace.firstOrNull()}")
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun startPlayer(app: TvApplication): UpdateController {
        startActivitySync(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return app.updates
    }

    private suspend fun checkFailure(app: TvApplication, expected: UpdateError) {
        val controller = startPlayer(app)
        val failure = controller.state.first { it.phase == Phase.ERROR }
        check(failure.error == expected)
        check(controller.notice.value == null)
        check(app.cacheDir.resolve("release-update").listFiles().orEmpty().isEmpty())
        check(app.packageManager.packageInstaller.mySessions.isEmpty())
    }

    private suspend fun startDownload(app: TvApplication): UpdateController {
        app.settingsRepository.setUpdateSettings(UpdateSettings())
        val controller = startPlayer(app)
        controller.state.first { it.phase == Phase.DOWNLOADING && it.progress >= 5 }
        return controller
    }

    private suspend fun checkPlayback(app: TvApplication) {
        val clip = app.cacheDir.resolve("playback.mp4")
        URL("http://127.0.0.1:18765/playback.mp4").openConnection().apply {
            readTimeout = 10_000
            connectTimeout = 5_000
        }.getInputStream().use { input -> clip.outputStream().use { input.copyTo(it) } }
        val controller = startDownload(app)
        val player = startActivitySync(Intent(app, PlaybackActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("debug_local_file", clip.absolutePath)) as PlaybackActivity
        controller.state.first { it.phase == Phase.WAITING }
        check(app.playbackInProgress.get())
        var position = 0L
        while (position < 2_000L) {
            delay(250L)
            runOnMainSync {
                val fragment = player.supportFragmentManager.findFragmentById(R.id.playback_container) as PlaybackVideoFragment
                position = fragment.currentPositionMs()
            }
        }
        check(controller.notice.value == null && controller.state.value.phase == Phase.WAITING)
        runOnMainSync { player.finish() }
        controller.state.first { it.phase == Phase.READY }
        check(!app.playbackInProgress.get())
        clip.delete()
    }

    private suspend fun checkTransfer(app: TvApplication) {
        val controller = startDownload(app)
        val hold = CompletableDeferred<Unit>()
        try {
            runOnMainSync {
                checkNotNull(app.transferQueue.submitBatch(setOf(TransferWork("fixture", null, false))) { hold.await() })
            }
            controller.state.first { it.phase == Phase.WAITING }
            delay(1_000L)
            check(controller.notice.value == null && app.busyForUpdate())
        } finally {
            hold.complete(Unit)
        }
        controller.state.first { it.phase == Phase.READY }
    }

    private suspend fun checkMigration(context: Context, row: ContinueWatchingEntry) {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """CREATE TABLE continue_watching (release_url TEXT NOT NULL PRIMARY KEY,
                magnet_uri TEXT, position_ms INTEGER NOT NULL, duration_ms INTEGER, display_title TEXT NOT NULL,
                clean_title TEXT, year INTEGER, poster_url TEXT, size_bytes INTEGER,
                member_json TEXT, members_json TEXT, last_watched_at INTEGER NOT NULL)""",
            )
            db.execSQL("CREATE UNIQUE INDEX index_continue_watching_release_url ON continue_watching (release_url)")
            db.execSQL(
                "INSERT INTO continue_watching VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf(row.release_url, row.magnet_uri, row.position_ms, row.duration_ms, row.display_title,
                    row.clean_title, row.year, null, row.size_bytes, null, null, row.last_watched_at),
            )
            db.version = 1
        }
        val migrated = Room.databaseBuilder(context, ContinueWatchingDatabase::class.java, name)
            .addMigrations(ContinueWatchingDatabase.MIGRATION_1_2).build()
        try {
            check(migrated.continueWatchingDao().get(row.release_url) == row.copy(playback_byte = null))
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
