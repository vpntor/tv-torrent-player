package org.tvtorrentplayer.tv.ui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import org.tvtorrentplayer.tv.MainActivity
import java.lang.ref.WeakReference

class ActivityTracker : Application.ActivityLifecycleCallbacks {
    private var mainActivityRef: WeakReference<MainActivity>? = null

    fun currentMainActivity(): MainActivity? = mainActivityRef?.get()

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityStarted(activity: Activity) {
        if (activity is MainActivity) {
            mainActivityRef = WeakReference(activity)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (activity is MainActivity) {
            mainActivityRef = WeakReference(activity)
        }
    }

    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (activity is MainActivity && mainActivityRef?.get() === activity) {
            mainActivityRef = null
        }
    }
}
