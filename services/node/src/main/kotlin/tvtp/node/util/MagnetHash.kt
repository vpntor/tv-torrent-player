package tvtp.node.util

import java.util.Base64

fun infoHashFromMagnet(magnet: String?): String? {
    if (magnet.isNullOrBlank()) return null
    val m = Regex("""(?i)btih:([0-9a-f]{40}|[0-9a-zA-Z]{32})""").find(magnet) ?: return null
    val raw = m.groupValues[1]
    return if (raw.length == 40) raw.lowercase() else base32HexToHex(raw)
}

private fun base32HexToHex(btih32: String): String? = runCatching {
    val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUV"
    val bytes = ByteArray(20)
    var buffer = 0
    var bits = 0
    var index = 0
    for (c in btih32.uppercase()) {
        val v = alphabet.indexOf(c)
        if (v < 0) return null
        buffer = (buffer shl 5) or v
        bits += 5
        while (bits >= 8 && index < 20) {
            bits -= 8
            bytes[index++] = ((buffer shr bits) and 0xFF).toByte()
        }
    }
    bytes.joinToString("") { "%02x".format(it) }
}.getOrNull()

fun topicUrl(id: String): String = "https://rutracker.org/forum/viewtopic.php?t=$id"

fun topicIdFromUrl(url: String): String? {
    val m = Regex("""[?&]t=(\d+)""").find(url) ?: return null
    return m.groupValues[1]
}
