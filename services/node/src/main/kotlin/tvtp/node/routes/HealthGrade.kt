package tvtp.node.routes

fun healthStatus(vpn: String, llm: String, rutracker: String): String {
    return if (vpn == "up" && llm == "ok" && rutracker == "ok") "ok" else "degraded"
}
