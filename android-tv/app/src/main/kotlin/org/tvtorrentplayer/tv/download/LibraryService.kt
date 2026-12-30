package org.tvtorrentplayer.tv.download

import org.tvtorrentplayer.tv.diagnostic
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.MainActivity
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

class LibraryService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val title = getString(R.string.transfer_service)
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW))
        val open = Intent(this, MainActivity::class.java)
        val notification = Notification.Builder(this, CHANNEL)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(title)
            .setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE))
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        startForeground(1602, notification)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf()
        val app = TvApplication.from(this)
        app.applicationScope.launch(Dispatchers.IO) { app.localLibrary.pauseBackground() }
    }

    companion object {
        private const val CHANNEL = "saved_transfers"
        fun keepRunning(context: Context) {
            try {
                context.startForegroundService(Intent(context, LibraryService::class.java))
            } catch (e: RuntimeException) {
                diagnostic { Log.w("LocalSeed", "Background transfer restricted: ${e.javaClass.simpleName}") }
            }
        }

        fun dismiss(context: Context) {
            context.stopService(Intent(context, LibraryService::class.java))
        }
    }
}
