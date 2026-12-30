package tvtp.node

import tvtp.node.download.defaultDownloadDirectory
import java.nio.file.Path
import kotlin.io.path.Path

data class NodeConfig(
    val bindHost: String,
    val port: Int,
    val projectRoot: Path,
    val normalizerUrl: String,
    val cacheDir: Path,
    val vpnDir: Path,
    val promptVersion: String,
    val downloadDir: Path = defaultDownloadDirectory(projectRoot),
) {
    val videoForumIdsFile: Path = Path("config/video-forum-ids.txt")

    companion object {
        fun load(): NodeConfig {
            val servicesNode = Path(System.getProperty("user.dir") ?: ".").toAbsolutePath().normalize()
            val defaultRoot = servicesNode.parent.parent
            val projectRoot = envPath("PROJECT_ROOT") ?: defaultRoot
            val cacheOverride = envPath("CACHE_DIR")
            val cacheDir = cacheOverride ?: projectRoot.resolve("services/normalizer/data/cache")
            val vpnDir = envPath("VPN_DIR") ?: projectRoot.resolve("services/vpn")
            return NodeConfig(
                bindHost = System.getenv("NODE_BIND")?.trim()?.ifEmpty { null } ?: "127.0.0.1",
                port = System.getenv("NODE_PORT")?.toIntOrNull() ?: 8765,
                projectRoot = projectRoot,
                normalizerUrl = System.getenv("NORMALIZER_URL")?.trim()?.ifEmpty { null }
                    ?: "http://127.0.0.1:8766",
                cacheDir = cacheDir,
                vpnDir = vpnDir,
                promptVersion = System.getenv("PROMPT_VERSION")?.trim()?.ifEmpty { null } ?: "v2",
                downloadDir = envPath("DOWNLOAD_DIR") ?: defaultDownloadDirectory(projectRoot),
            )
        }

        private fun envPath(name: String): Path? {
            val v = System.getenv(name)?.trim().orEmpty()
            if (v.isEmpty()) return null
            return Path(v).toAbsolutePath().normalize()
        }
    }
}
