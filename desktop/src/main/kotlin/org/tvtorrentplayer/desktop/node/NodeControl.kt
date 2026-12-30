package org.tvtorrentplayer.desktop.node

import org.tvtorrentplayer.desktop.settings.isUserPort

enum class ControlResult {
    Started,
    Stopped,
    PortTaken,
    Reserved,
    NotOwned,
    NotWired,
    Failed,
}

object NodeControl {
    fun start(
        owned: Boolean,
        portTaken: Boolean,
        port: Int,
        command: List<String>,
        runner: (List<String>) -> Int,
    ): ControlResult {
        if (!isUserPort(port)) return ControlResult.Reserved
        if (owned || portTaken) return ControlResult.PortTaken
        if (command.isEmpty() || !NodeCommand.allowed(command)) return ControlResult.NotWired
        return if (runner(command) == 0) ControlResult.Started else ControlResult.Failed
    }

    fun stop(
        owned: Boolean,
        command: List<String>,
        runner: (List<String>) -> Int,
    ): ControlResult {
        if (!owned) return ControlResult.NotOwned
        if (command.isEmpty() || !NodeCommand.allowed(command)) return ControlResult.NotWired
        return if (runner(command) == 0) ControlResult.Stopped else ControlResult.Failed
    }
}
