package org.tvtorrentplayer.tv.reachability

import org.tvtorrentplayer.tv.vpn.looksLikeChallenge
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object ReachabilityClassifier {

    fun classify(throwable: Throwable, body: String? = null, httpStatus: Int? = null): ReachabilityClass {
        if (httpStatus != null || body != null) {
            classifyHttp(httpStatus ?: 0, body.orEmpty())?.let { return it }
        }
        val chain = generateSequence(throwable) { it.cause }.toList()
        for (t in chain) {
            when (t) {
                is SocketTimeoutException -> return ReachabilityClass.TIMEOUT
                is UnknownHostException -> return ReachabilityClass.DNS_OR_BLOCK_PAGE
                is NoRouteToHostException -> return ReachabilityClass.DNS_OR_BLOCK_PAGE
                is ConnectException -> {
                    val msg = t.message?.lowercase().orEmpty()
                    return when {
                        msg.contains("refused") -> ReachabilityClass.CONNECTION_REFUSED
                        msg.contains("reset") -> ReachabilityClass.CONNECTION_RESET
                        else -> ReachabilityClass.CONNECTION_REFUSED
                    }
                }
                is SSLException -> {
                    val msg = t.message?.lowercase().orEmpty()
                    if (msg.contains("reset")) return ReachabilityClass.CONNECTION_RESET
                }
                is IOException -> {
                    val msg = t.message?.lowercase().orEmpty()
                    when {
                        msg.contains("timed out") || msg.contains("timeout") -> return ReachabilityClass.TIMEOUT
                        msg.contains("connection reset") -> return ReachabilityClass.CONNECTION_RESET
                        msg.contains("connection refused") -> return ReachabilityClass.CONNECTION_REFUSED
                        msg.contains("unable to resolve host") -> return ReachabilityClass.DNS_OR_BLOCK_PAGE
                    }
                }
            }
        }
        return ReachabilityClass.OTHER
    }

    fun classifyHttp(statusCode: Int, body: String): ReachabilityClass? {
        if (looksLikeChallenge(statusCode, body)) {
            return ReachabilityClass.CLOUDFLARE_BLOCKED
        }
        if (statusCode in 500..599) {
            return ReachabilityClass.OTHER
        }
        if (statusCode == 403 || statusCode == 451) {
            return ReachabilityClass.DNS_OR_BLOCK_PAGE
        }
        val sample = body.take(8000).lowercase()
        if (sample.isNotEmpty() && !looksLikeRutracker(sample) && statusCode in 200..399) {
            return ReachabilityClass.DNS_OR_BLOCK_PAGE
        }
        return null
    }

    fun isRutrackerUnavailable(clazz: ReachabilityClass): Boolean = clazz != ReachabilityClass.OTHER

    private fun looksLikeRutracker(sample: String): Boolean {
        return sample.contains("rutracker") ||
            sample.contains("forumline") ||
            sample.contains("logged-in-username") ||
            sample.contains("tracker.php") ||
            sample.contains("tor-size")
    }
}
