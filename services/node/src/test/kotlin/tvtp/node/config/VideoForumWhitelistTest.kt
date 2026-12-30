package tvtp.node.config

import tvtp.node.NodeConfig
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoForumWhitelistTest {

    @Test
    fun missingIdsFileUsesParentSeedsThenFileReplacesThem() {
        val root = Files.createTempDirectory("tvtp-video-forum-whitelist")
        val previousUserDir = System.getProperty("user.dir")
        try {

            System.setProperty("user.dir", root.toAbsolutePath().toString())
            val whitelist = VideoForumWhitelist(config(root))

            whitelist.loadFromFile()
            for (id in parentSeeds) {
                assertTrue(whitelist.isAllowed(id))
            }
            assertFalse(whitelist.isAllowed(756))
            assertFalse(whitelist.isAllowed(214))
            assertFalse(whitelist.isAllowed(917))
            assertEquals(parentSeeds.sorted().joinToString(","), whitelist.commaSeparatedFilter())

            val idsFile = root.resolve("services/node/config/video-forum-ids.txt")
            Files.createDirectories(idsFile.parent)
            Files.writeString(idsFile, "100\n756\n# comment\n200")
            whitelist.loadFromFile()
            assertTrue(whitelist.isAllowed(100))
            assertTrue(whitelist.isAllowed(200))
            assertFalse(whitelist.isAllowed(756))
            assertEquals("100,200", whitelist.commaSeparatedFilter())
        } finally {
            if (previousUserDir != null) {
                System.setProperty("user.dir", previousUserDir)
            } else {
                System.clearProperty("user.dir")
            }
            root.toFile().deleteRecursively()
        }
    }

    private fun config(root: Path) = NodeConfig(
        bindHost = "127.0.0.1",
        port = 1,
        projectRoot = root,
        normalizerUrl = "http://127.0.0.1:1",
        cacheDir = root.resolve("cache"),
        vpnDir = root.resolve("vpn"),
        promptVersion = "test",
    )

    private companion object {
        val parentSeeds = listOf(
            22, 7, 124, 93, 2198, 718, 352, 4, 921, 33,
            9, 189, 2366, 119, 911, 2100, 46,
        )
    }
}
