package org.tvtorrentplayer.desktop.node

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NodeControlTest {
    @Test
    fun aTakenPortDoesNotRunTheCommand() {
        var calls = 0
        val result = NodeControl.start(
            owned = false,
            portTaken = true,
            port = 8765,
            command = listOf("ctl", "start"),
            runner = { calls += 1; 0 },
        )
        assertEquals(ControlResult.PortTaken, result)
        assertEquals(0, calls)
    }

    @Test
    fun anEmptyCommandDoesNotRun() {
        var calls = 0
        val result = NodeControl.start(
            owned = false,
            portTaken = false,
            port = 8765,
            command = emptyList(),
            runner = { calls += 1; 0 },
        )
        assertEquals(ControlResult.NotWired, result)
        assertEquals(0, calls)
    }

    @Test
    fun aFreePortRunsTheStartCommand() {
        val seen = ArrayList<List<String>>()
        val result = NodeControl.start(
            owned = false,
            portTaken = false,
            port = 9000,
            command = listOf("node", "--port", "9000"),
            runner = { seen += it; 0 },
        )
        assertEquals(ControlResult.Started, result)
        assertEquals(listOf(listOf("node", "--port", "9000")), seen)
    }

    @Test
    fun stopDoesNotTouchANodeThisAppDidNotStart() {
        var calls = 0
        val result = NodeControl.stop(owned = false, command = listOf("ctl", "stop"), runner = { calls += 1; 0 })
        assertEquals(ControlResult.NotOwned, result)
        assertEquals(0, calls)
    }

    @Test
    fun theNormalizerPortIsNeverStarted() {
        var calls = 0
        val result = NodeControl.start(
            owned = false,
            portTaken = false,
            port = 8766,
            command = listOf("node"),
            runner = { calls += 1; 0 },
        )
        assertEquals(ControlResult.Reserved, result)
        assertEquals(0, calls)
    }
}
