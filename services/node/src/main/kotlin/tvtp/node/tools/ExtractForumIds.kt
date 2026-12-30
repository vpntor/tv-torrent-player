package tvtp.node.tools

import kotlinx.coroutines.runBlocking
import tvtp.node.NodeConfig
import tvtp.node.NodeServices
import java.time.Instant

fun main() {
    val config = NodeConfig.load()
    val services = NodeServices(config)
    val tree = runBlocking { services.rutracker.forumTree() }
    val ids = services.forumWhitelist.collectFromForumTree(tree.children)
    val header = "Generated ${Instant.now()} via Flow GetForumUseCase on the home node"
    services.forumWhitelist.writeIds(ids, header)
    println("Wrote ${ids.size} forum ids to config/video-forum-ids.txt")
    services.close()
}
