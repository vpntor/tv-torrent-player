package org.tvtorrentplayer.desktop.node

object NodeProgram {
    private const val INSTALLED = "/opt/tvtp-node/bin/tvtp-server"

    fun command(program: String, port: Int): List<String> {
        val path = program.trim()
        if (path.isEmpty() || port !in 1024..65535) return emptyList()
        val line = listOf(path, "--port", port.toString())
        return if (NodeCommand.allowed(line)) line else emptyList()
    }

    fun bundled(executable: String): String {
        val sibling = java.io.File(executable).parentFile?.resolve("tvtp-server")
        if (sibling != null && sibling.isFile && sibling.canExecute()) return sibling.absolutePath
        return installed()
    }

    fun installed(exists: (String) -> Boolean = { java.io.File(it).isFile }): String =
        if (exists(INSTALLED)) INSTALLED else ""
}
