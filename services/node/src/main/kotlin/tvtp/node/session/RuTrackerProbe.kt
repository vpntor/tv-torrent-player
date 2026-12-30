package tvtp.node.session

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive
import tvtp.node.NodeConfig
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path

object RuTrackerProbe {
    data class State(
        val loggedIn: Boolean,
        val cfChallenge: Boolean,
        val loginForm: Boolean,
        val headersAvailable: Boolean,
    )

    private val json = Json { ignoreUnknownKeys = true }

    private val emptyState = State(
        loggedIn = false,
        cfChallenge = false,
        loginForm = false,
        headersAvailable = false,
    )

    fun probeState(config: NodeConfig): State {
        val script = config.vpnDir.resolve("headers_cli.py")
        if (!script.toFile().isFile) return emptyState
        val python = pythonBin(config)
        val pb = ProcessBuilder(python.toString(), script.toString(), "probe-rutracker")
            .directory(config.projectRoot.toFile())
            .redirectErrorStream(true)
        pb.environment()["PYTHONPATH"] = config.projectRoot.resolve("services").toString()
        val proc = pb.start()

        val finished = proc.waitFor(6, TimeUnit.SECONDS)
        if (!finished || proc.exitValue() != 0) return emptyState
        val out = proc.inputStream.bufferedReader().readText().trim()
        return parseState(out) ?: emptyState
    }

    fun probeLoggedIn(config: NodeConfig): Boolean = probeState(config).loggedIn

    private fun parseState(raw: String): State? = runCatching {
        val root = json.parseToJsonElement(raw) as? JsonObject ?: return null
        fun bool(key: String): Boolean = root[key]?.jsonPrimitive?.booleanOrNull == true
        State(
            loggedIn = bool("logged_in"),
            cfChallenge = bool("cf_challenge"),
            loginForm = bool("login_form"),
            headersAvailable = bool("headers_available"),
        )
    }.getOrNull()

    private fun pythonBin(config: NodeConfig): Path {
        val venvPython = config.projectRoot.resolve("services/normalizer/.venv/bin/python")
        return if (venvPython.toFile().canExecute()) venvPython else Path("/usr/bin/python3")
    }
}
