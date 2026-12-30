package org.tvtorrentplayer.tv.poster

import java.io.File
import java.security.MessageDigest
import okhttp3.HttpUrl

internal object PosterArtwork {

    private val nonCovers = mapOf(
        5_613L to "f72a6d5aa2444eb383cce8fb0c6786a08bfd7a9e067801b045b50e3d1d67f169",
        7_739L to "53a28e3f9a55436aec3b34933a293ca176ed93d246c03b2698c826e2f5626565",
        177_028L to "fb5ca3633ead4b6e1fe9d056e977ce2c0b83b5fab80be99d16f6f08038ab7cd7",
    )

    fun placeholder(file: File, size: Long): Boolean {
        val expected = nonCovers[size] ?: return false
        return try {
            digest(file.readBytes()) == expected
        } catch (_: java.io.IOException) {
            false
        }
    }

    fun sitePreview(url: HttpUrl): Boolean =
        (url.host == "radikal.ru" || url.host.endsWith(".radikal.ru")) && url.encodedPath.startsWith("/og/")

    fun plausible(width: Int, height: Int): Boolean {
        val short = minOf(width, height)
        val long = maxOf(width, height)
        return short >= 96 && long >= 144 && long <= short * 4L
    }

    private const val HEX = "0123456789abcdef"

    fun digest(bytes: ByteArray): String {
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes)
        return buildString(64) {
            for (byte in sha) {
                append(HEX[(byte.toInt() ushr 4) and 15])
                append(HEX[byte.toInt() and 15])
            }
        }
    }
}
