package org.tvtorrentplayer.tv.reachability

import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ReachabilityClassifierTest {

    @Test
    fun classify_timeoutException() {
        assertEquals(ReachabilityClass.TIMEOUT, ReachabilityClassifier.classify(SocketTimeoutException()))
    }

    @Test
    fun classify_connectionRefused() {
        assertEquals(
            ReachabilityClass.CONNECTION_REFUSED,
            ReachabilityClassifier.classify(ConnectException("Connection refused")),
        )
    }

    @Test
    fun classify_dnsBlock() {
        assertEquals(
            ReachabilityClass.DNS_OR_BLOCK_PAGE,
            ReachabilityClassifier.classify(UnknownHostException("Unable to resolve host")),
        )
    }

    @Test
    fun classify_httpCloudflare() {
        assertEquals(
            ReachabilityClass.CLOUDFLARE_BLOCKED,
            ReachabilityClassifier.classifyHttp(403, "<html><title>just a moment</title>"),
        )
    }

    @Test
    fun classify_httpIspBlockPage() {
        assertEquals(
            ReachabilityClass.DNS_OR_BLOCK_PAGE,
            ReachabilityClassifier.classifyHttp(200, "<html><title>Access denied by provider</title>"),
        )
    }
}
