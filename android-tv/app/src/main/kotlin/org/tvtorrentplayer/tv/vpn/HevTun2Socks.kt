package org.tvtorrentplayer.tv.vpn

import hev.htproxy.TProxyService
import java.io.File

object HevTun2Socks {
    private const val CONFIG_NAME = "hev-socks5-tunnel.yml"

    private val createdConfigs = linkedSetOf<File>()

    fun start(
        tunFd: Int,
        host: String,
        port: Int,
        username: String?,
        password: String?,
        configDir: File,
    ): Boolean {
        if (!inputsAllowed(host, port, username, password, configDir)) {
            return false
        }
        val user = credentialOrNull(username)
        val pass = credentialOrNull(password)
        val yaml = buildYaml(host.trim(), port, user, pass)
        val file = File(configDir, CONFIG_NAME)
        file.writeText(yaml, Charsets.UTF_8)
        createdConfigs.add(file)
        TProxyService.ensureLoaded()
        return TProxyService.TProxyStartService(file.absolutePath, tunFd)
    }

    fun stop(): Boolean {
        val nativeResult = if (TProxyService.isLoaded()) {
            TProxyService.TProxyStopService()
        } else {
            true
        }
        val owned = createdConfigs.toList()
        createdConfigs.clear()
        for (file in owned) {
            if (file.name == CONFIG_NAME && file.isFile) {
                file.delete()
            }
        }
        return nativeResult
    }

    private fun inputsAllowed(
        host: String?,
        port: Int,
        username: String?,
        password: String?,
        configDir: File,
    ): Boolean {
        if (containsCrLf(host) || containsCrLf(username) || containsCrLf(password)) {
            return false
        }
        if (host == null || host.trim().isEmpty()) {
            return false
        }
        if (port !in 1..65535) {
            return false
        }
        if (!configDir.isDirectory) {
            return false
        }
        val userPresent = credentialOrNull(username) != null
        val passPresent = credentialOrNull(password) != null
        return userPresent == passPresent
    }

    private fun credentialOrNull(value: String?): String? {
        if (value == null || value.trim().isEmpty()) {
            return null
        }
        return value
    }

    private fun containsCrLf(value: String?): Boolean {
        if (value == null) {
            return false
        }
        return value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0
    }

    private fun buildYaml(host: String, port: Int, username: String?, password: String?): String {
        val lines = ArrayList<String>()
        lines.add("socks5:")
        lines.add("  address: ${yamlDoubleQuoted(host)}")
        lines.add("  port: $port")
        lines.add("  udp: udp")
        if (username != null && password != null) {
            lines.add("  username: ${yamlDoubleQuoted(username)}")
            lines.add("  password: ${yamlDoubleQuoted(password)}")
        }
        lines.add("misc:")
        lines.add("  task-stack-size: 24576")
        lines.add("  tcp-buffer-size: 4096")
        lines.add("  max-session-count: 1200")
        lines.add("")
        return lines.joinToString("\n")
    }

    private fun yamlDoubleQuoted(value: String): String {
        val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return "\"$escaped\""
    }
}
