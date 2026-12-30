package org.tvtorrentplayer.tv.series

object InfoHashHex {
    private val HEX = Regex("^[0-9a-fA-F]{40}$")
    private val BASE32 = Regex("^[A-Za-z2-7]{32}$")
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun fromMagnet(magnet: String): String? {
        val raw = Regex("(?i)(?:^|[?&])xt=urn:btih:([^&]+)").find(magnet)?.groupValues?.getOrNull(1)
            ?: return null
        val value = raw.trim()
        if (HEX.matches(value)) return value.lowercase()
        if (!BASE32.matches(value)) return null
        return base32ToHex(value.uppercase())
    }

    private fun base32ToHex(value: String): String? {
        val out = ByteArray(20)
        var buffer = 0
        var bits = 0
        var written = 0
        for (char in value) {
            val index = ALPHABET.indexOf(char)
            if (index < 0) return null
            buffer = (buffer shl 5) or index
            bits += 5
            if (bits >= 8) {
                bits -= 8
                if (written >= out.size) return null
                out[written] = ((buffer shr bits) and 0xFF).toByte()
                written += 1
            }
        }
        if (written != out.size) return null
        return out.joinToString("") { "%02x".format(it) }
    }
}
