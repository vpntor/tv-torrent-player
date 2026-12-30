package org.tvtorrentplayer.desktop.node

import kotlin.test.Test
import kotlin.test.assertEquals

class NodeProgramTest {

    @Test
    fun aBlankProgramIsEmpty() {
        assertEquals(emptyList<String>(), NodeProgram.command("", 9000))
        assertEquals(emptyList<String>(), NodeProgram.command("   ", 9000))
    }

    @Test
    fun aProgramNamedCtlShIsEmpty() {
        assertEquals(emptyList<String>(), NodeProgram.command("ctl.sh", 9000))
        assertEquals(emptyList<String>(), NodeProgram.command("/opt/tvtp-node/bin/ctl.sh", 9000))
    }

    @Test
    fun port80IsEmpty() {
        assertEquals(emptyList<String>(), NodeProgram.command("/opt/tvtp-node/bin/tvtp-server", 80))
    }

    @Test
    fun port9000NamesTheProgramAndPort() {
        assertEquals(
            listOf("/opt/tvtp-node/bin/tvtp-server", "--port", "9000"),
            NodeProgram.command("/opt/tvtp-node/bin/tvtp-server", 9000),
        )
    }

    @Test
    fun installedFalseReturnsEmpty() {
        assertEquals("", NodeProgram.installed { _ -> false })
    }

    @Test
    fun installedReturnsTheCandidateWhenPresent() {
        assertEquals(
            "/opt/tvtp-node/bin/tvtp-server",
            NodeProgram.installed { it == "/opt/tvtp-node/bin/tvtp-server" },
        )
    }
}
