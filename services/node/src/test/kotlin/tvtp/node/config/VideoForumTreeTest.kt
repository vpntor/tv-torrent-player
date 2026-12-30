package tvtp.node.config

import flow.network.dto.forum.CategoryDto
import tvtp.node.NodeConfig
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoForumTreeTest {

    @Test
    fun childUnderParentSeedIsCollectedAndExcludedIdsAreNot() {
        val root = Files.createTempDirectory("tvtp-video-forum-tree")
        try {
            val whitelist = VideoForumWhitelist(config(root))
            val tree = listOf(
                CategoryDto(
                    id = "22",
                    name = "Video",
                    children = listOf(
                        CategoryDto(id = "5001", name = "Child"),
                        CategoryDto(id = "756", name = "Excluded"),
                        CategoryDto(id = "214", name = "Excluded"),
                        CategoryDto(id = "917", name = "Excluded"),
                    ),
                ),
            )

            val collected = whitelist.collectFromForumTree(tree)

            assertTrue(5001 in collected)
            assertTrue(22 in collected)
            assertFalse(756 in collected)
            assertFalse(214 in collected)
            assertFalse(917 in collected)
            assertEquals(parentSeeds.toSet() + 5001, collected)
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun emptyTreeIncludesParentSeedIds() {
        val root = Files.createTempDirectory("tvtp-video-forum-tree-empty")
        try {
            val whitelist = VideoForumWhitelist(config(root))

            val collected = whitelist.collectFromForumTree(emptyList())

            assertEquals(parentSeeds.toSet(), collected)
            for (id in parentSeeds) {
                assertTrue(id in collected)
            }
            assertFalse(756 in collected)
            assertFalse(214 in collected)
            assertFalse(917 in collected)
        } finally {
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
