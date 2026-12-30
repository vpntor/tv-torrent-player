package org.tvtorrentplayer.desktop.node

interface ChildProcess {
    fun alive(): Boolean
    fun destroy()
}

class NodeSession(
    private val spawn: (List<String>) -> ChildProcess,
) {
    @Volatile private var child: ChildProcess? = null

    fun owned(): Boolean = child?.alive() == true

    fun start(portTaken: Boolean, port: Int, command: List<String>): ControlResult {
        return NodeControl.start(owned(), portTaken, port, command) { args ->
            val born = try {
                spawn(args)
            } catch (_: Exception) {
                null
            }
            if (born != null && born.alive()) {
                child = born
                0
            } else {
                1
            }
        }
    }

    fun stop(): ControlResult {
        val current = child
        if (current == null || !current.alive()) {
            child = null
            return ControlResult.NotOwned
        }
        current.destroy()
        child = null
        return ControlResult.Stopped
    }
}
