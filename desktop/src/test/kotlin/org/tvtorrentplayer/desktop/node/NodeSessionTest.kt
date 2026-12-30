package org.tvtorrentplayer.desktop.node

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NodeSessionTest {

    @Test
    fun aFreePortStartsAChildThisAppOwns() {
        val child = FakeChild()
        var spawned = 0
        val session = NodeSession {
            spawned += 1
            child
        }
        val result = session.start(portTaken = false, port = 9000, command = listOf("java", "-jar", "node.jar"))
        assertEquals(ControlResult.Started, result)
        assertEquals(1, spawned)
        assertTrue(session.owned())
        assertEquals(ControlResult.Stopped, session.stop())
        assertTrue(child.destroyed)
        assertFalse(session.owned())
        assertEquals(ControlResult.NotOwned, session.stop())
        assertEquals(1, spawned)
    }

    @Test
    fun aTakenPortDoesNotSpawn() {
        var spawned = 0
        val session = NodeSession { spawned += 1; FakeChild() }
        val result = session.start(portTaken = true, port = 8765, command = listOf("java", "-jar", "node.jar"))
        assertEquals(ControlResult.PortTaken, result)
        assertEquals(0, spawned)
    }

    @Test
    fun theWindowCommandIsEmptyUntilAJarExists() {
        var spawned = 0
        val session = NodeSession { spawned += 1; FakeChild() }
        val command = NodeCommand.line(java = "", jar = "", port = 8765)
        val result = session.start(portTaken = false, port = 8765, command = command)
        assertEquals(ControlResult.NotWired, result)
        assertEquals(0, spawned)
    }

    @Test
    fun ctlScriptIsNeverRun() {
        var calls = 0
        val start = NodeControl.start(
            owned = false,
            portTaken = false,
            port = 9000,
            command = listOf("services/node/ctl.sh", "stop"),
            runner = { calls += 1; 0 },
        )
        val stop = NodeControl.stop(
            owned = true,
            command = listOf("ctl.sh", "stop"),
            runner = { calls += 1; 0 },
        )
        assertEquals(ControlResult.NotWired, start)
        assertEquals(ControlResult.NotWired, stop)
        assertEquals(0, calls)
        assertTrue(NodeCommand.line("java", "ctl.sh", 9000).isEmpty())
    }

    private class FakeChild : ChildProcess {
        var destroyed = false
        override fun alive(): Boolean = !destroyed
        override fun destroy() {
            destroyed = true
        }
    }
}
