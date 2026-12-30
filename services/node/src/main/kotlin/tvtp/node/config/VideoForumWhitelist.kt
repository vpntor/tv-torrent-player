package tvtp.node.config

import flow.network.dto.forum.CategoryDto
import tvtp.node.NodeConfig
import java.nio.file.Files
import kotlin.io.path.Path

class VideoForumWhitelist(private val config: NodeConfig) {
    private val excluded = setOf("756", "214", "917")
    private val parentSeeds = setOf(
        "22", "7", "124", "93", "2198", "718", "352", "4", "921", "33",
        "9", "189", "2366", "119", "911", "2100", "46",
    )

    private var allowed: Set<Int> = emptySet()

    fun loadFromFile() {
        var path = config.projectRoot.resolve("services/node/config/video-forum-ids.txt")
        if (!Files.isRegularFile(path)) {
            path = Path(System.getProperty("user.dir") ?: ".").resolve("config/video-forum-ids.txt")
        }
        if (!Files.isRegularFile(path)) {
            allowed = parentSeeds.mapNotNull { it.toIntOrNull() }.toSet()
            return
        }
        val ids = Files.readAllLines(path).mapNotNull { line ->
            val t = line.substringBefore("#").trim()
            t.toIntOrNull()
        }.filter { excluded.contains(it.toString()).not() }
        allowed = ids.toSet()
    }

    fun commaSeparatedFilter(): String = allowed.sorted().joinToString(",")

    fun isAllowed(forumId: Int): Boolean = forumId in allowed

    fun collectFromForumTree(root: List<CategoryDto>): Set<Int> {
        val out = linkedSetOf<Int>()
        fun walk(nodes: List<CategoryDto>, underVideo: Boolean) {
            for (node in nodes) {
                val id = node.id?.toIntOrNull()
                val nowUnder = underVideo || (id != null && id.toString() in parentSeeds)
                if (nowUnder && id != null && id.toString() !in excluded) {
                    out.add(id)
                }
                node.children?.let { walk(it, nowUnder) }
            }
        }
        walk(root, false)
        for (p in parentSeeds) {
            p.toIntOrNull()?.let { if (it !in excluded.map { x -> x.toInt() }) out.add(it) }
        }
        return out
    }

    fun writeIds(ids: Set<Int>, header: String) {
        val path = Path(System.getProperty("user.dir") ?: ".").resolve("config/video-forum-ids.txt")
        Files.createDirectories(path.parent)
        val body = buildString {
            appendLine("# $header")
            appendLine("# Video forums excluding 756, 214 and 917")
            ids.sorted().forEach { appendLine(it) }
        }
        Files.writeString(path, body)
        allowed = ids
    }
}
