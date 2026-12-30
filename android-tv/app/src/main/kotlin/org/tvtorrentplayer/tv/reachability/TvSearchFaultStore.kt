package org.tvtorrentplayer.tv.reachability

import android.content.Context
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object TvSearchFaultStore {
    private const val PREFS = "tvsearch_fault"
    private const val KEY = "fault"

    fun set(context: Context, fault: String?) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (fault.isNullOrBlank()) {
                    remove(KEY)
                } else {
                    putString(KEY, fault)
                }
            }
            .apply()
    }

    fun get(context: Context): String? {
        return context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
            ?.takeIf { it.isNotBlank() }
    }

    fun maybeThrow(context: Context) {
        when (get(context)) {
            "timeout" -> throw SocketTimeoutException("tvsearch_fault timeout")
            "reset" -> throw ConnectException("Connection reset (tvsearch_fault)")
            "dns_block" -> throw UnknownHostException("tvsearch_fault dns_block")
            "cloudflare" -> throw RuTrackerFaultException(
                ReachabilityClass.CLOUDFLARE_BLOCKED,
                403,
                "<html><title>just a moment</title>",
            )
            else -> Unit
        }
    }
}

class RuTrackerFaultException(
    val reachability: ReachabilityClass,
    val httpStatus: Int = 0,
    val body: String = "",
) : IOException("RuTracker fault: $reachability")
