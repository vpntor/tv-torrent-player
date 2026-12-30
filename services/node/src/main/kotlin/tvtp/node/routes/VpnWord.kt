package tvtp.node.routes

fun vpnWord(output: String, exitCode: Int): String {
    val out = output.lowercase()
    return when {
        "up" in out || "connected" in out -> "up"
        "down" in out || "inactive" in out -> "down"
        exitCode == 0 -> "up"
        else -> "unknown"
    }
}
