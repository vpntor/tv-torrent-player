package org.tvtorrentplayer.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.tvtorrentplayer.desktop.autostart.AutostartPlan
import org.tvtorrentplayer.desktop.autostart.AutostartWriter
import org.tvtorrentplayer.desktop.download.DownloadFetch
import org.tvtorrentplayer.desktop.download.DownloadsSnapshot
import org.tvtorrentplayer.desktop.instance.InstanceLock
import org.tvtorrentplayer.desktop.net.LanAddress
import org.tvtorrentplayer.desktop.node.ChildProcess
import org.tvtorrentplayer.desktop.node.HealthFetch
import org.tvtorrentplayer.desktop.node.NodeProgram
import org.tvtorrentplayer.desktop.node.NodeSession
import org.tvtorrentplayer.desktop.node.PortProbe
import org.tvtorrentplayer.desktop.settings.AppPaths
import org.tvtorrentplayer.desktop.settings.NodeDesktopSettings
import org.tvtorrentplayer.desktop.settings.SettingsStore
import org.tvtorrentplayer.desktop.settings.updatePort
import org.tvtorrentplayer.desktop.tray.AppTray
import org.tvtorrentplayer.desktop.tray.CloseAction
import org.tvtorrentplayer.desktop.tray.TrayCommand
import org.tvtorrentplayer.desktop.tray.closeAction
import org.tvtorrentplayer.desktop.tray.statusLine
import org.tvtorrentplayer.desktop.tray.trayEntries

fun main() {
    val os = DesktopOs.current()
    val home = AppPaths.home()
    val lock = InstanceLock(AppPaths.lockFile(os, home))
    if (!lock.tryAcquire()) return
    Runtime.getRuntime().addShutdownHook(Thread { lock.close() })
    application {
    val store = remember { SettingsStore(AppPaths.settingsFile(os, home)) }
    var settings by remember { mutableStateOf(store.load()) }
    var portText by remember { mutableStateOf(settings.port.toString()) }
    val hasTray = remember { java.awt.SystemTray.isSupported() }
    var visible by remember { mutableStateOf(!hasTray || !settings.startMinimized) }
    val addresses = remember { LanAddress.localIpv4() }
    val copy = remember { DesktopText.forLanguage(java.util.Locale.getDefault().language) }
    var portTaken by remember(settings.port) { mutableStateOf(PortProbe.taken(settings.port)) }
    var health by remember(settings.port) { mutableStateOf<String?>(null) }
    var owned by remember { mutableStateOf(false) }
    val session = remember { NodeSession { args -> spawnChild(args, settings.bindHost) } }
    fun startNode() {
        session.start(
            PortProbe.taken(settings.port),
            settings.port,
            NodeProgram.command(NodeProgram.bundled(currentExecutable()), settings.port),
        )
        owned = session.owned()
    }
    fun stopNode() {
        session.stop()
        owned = session.owned()
    }
    LaunchedEffect(Unit) {
        if (settings.startNodeOnLaunch) startNode()
    }
    DisposableEffect(session) {
        val shutdown = Thread { session.stop() }
        Runtime.getRuntime().addShutdownHook(shutdown)
        onDispose {
            session.stop()
            runCatching { Runtime.getRuntime().removeShutdownHook(shutdown) }
        }
    }
    LaunchedEffect(settings.port) {
        while (isActive) {
            owned = session.owned()
            val reachable = withContext(Dispatchers.IO) { PortProbe.taken(settings.port) }
            portTaken = !owned && reachable
            health = if (reachable) withContext(Dispatchers.IO) { HealthFetch.read(settings.port, copy) } else null
            delay(5_000)
        }
    }
    val entries = trayEntries(owned = owned, portTaken = portTaken, port = settings.port, copy = copy)
    var screen by remember { mutableStateOf(AppScreen.Settings) }
    var downloads by remember(owned, portTaken, settings.port) {
        mutableStateOf(
            if (DownloadFetch.reachable(owned, portTaken, settings.port)) {
                DownloadsSnapshot.loading()
            } else {
                DownloadsSnapshot.stopped()
            },
        )
    }
    var deleteNote by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(screen, owned, portTaken, settings.port) {
        if (screen != AppScreen.Downloads) return@LaunchedEffect
        while (isActive) {
            downloads = withContext(Dispatchers.IO) {
                DownloadFetch.load(settings.port, owned, portTaken, copy)
            }
            delay(2_000)
        }
    }

    AppTray(
        copy = copy,
        entries = entries,
        onOpen = { visible = true },
        onCommand = { command ->
            when (command) {
                TrayCommand.Label -> Unit
                TrayCommand.OpenDownloads -> {
                    screen = AppScreen.Downloads
                    visible = true
                }
                TrayCommand.Quit -> exitApplication()
                TrayCommand.Start -> startNode()
                TrayCommand.Stop -> stopNode()
            }
        },
    )

    Window(
        onCloseRequest = {
            if (closeAction(hasTray && settings.closeToTray) == CloseAction.HideToTray) visible = false
            else exitApplication()
        },
        visible = visible,
        title = copy.title,
        icon = painterResource("icon.png"),
        state = rememberWindowState(
            size = DpSize(560.dp, 520.dp),
            position = WindowPosition.Aligned(Alignment.Center),
        ),
    ) {
        val colors = NodeTheme.colors()
        MaterialTheme(colors = colors) {
            Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            when (screen) {
                AppScreen.Settings -> NodeScreen(
                    settings = settings,
                    portTaken = portTaken,
                    owned = owned,
                    portText = portText,
                    copy = copy,
                    address = if (settings.bindHost == "0.0.0.0") LanAddress.tvUrl(addresses, settings.port) else null,
                    onToggleNode = { if (owned) stopNode() else startNode() },
                    health = health,
                    onPortText = { portText = it.filter(Char::isDigit).take(5) },
                    onSettings = { settings = it },
                    onSave = {
                        val next = if (owned) settings else updatePort(settings, portText)
                        settings = next
                        portText = next.port.toString()
                        store.save(next)
                        val spec = AutostartPlan.spec(os, currentExecutable(), next.startOnLogin)
                        if (spec != null) AutostartWriter.apply(home, spec)
                    },
                    hasTray = hasTray,
                    onHide = { visible = false },
                    onDownloads = { screen = AppScreen.Downloads },
                )
                AppScreen.Downloads -> DownloadsScreen(
                    copy = copy,
                    status = statusLine(owned = owned, portTaken = portTaken, port = settings.port, copy = copy),
                    snapshot = downloads,
                    notice = deleteNote,
                    onDelete = { hash ->
                        scope.launch {
                            val removed = withContext(Dispatchers.IO) {
                                DownloadFetch.remove(settings.port, hash)
                            }
                            val next = withContext(Dispatchers.IO) {
                                DownloadFetch.load(settings.port, owned, portTaken, copy)
                            }
                            deleteNote = if (removed) null else copy.deleteFailed
                            downloads = next
                        }
                    },
                    onSettings = {
                        deleteNote = null
                        screen = AppScreen.Settings
                    },
                    hasTray = hasTray,
                    onHide = { visible = false },
                )
            }
            }
        }
    }
    }
}

private enum class AppScreen {
    Settings,
    Downloads,
}

private fun currentExecutable(): String =
    ProcessHandle.current().info().command().orElse("")

private fun spawnChild(command: List<String>, bindHost: String): ChildProcess {
    val process = ProcessBuilder(command).apply {
        environment()["NODE_BIND"] = if (bindHost == "0.0.0.0") bindHost else "127.0.0.1"
        redirectOutput(ProcessBuilder.Redirect.DISCARD)
        redirectError(ProcessBuilder.Redirect.DISCARD)
    }.start()
    return object : ChildProcess {
        override fun alive(): Boolean = process.isAlive
        override fun destroy() {
            process.destroy()
            if (!process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }
}

@Composable
private fun NodeScreen(
    settings: NodeDesktopSettings,
    portTaken: Boolean,
    owned: Boolean,
    portText: String,
    copy: DesktopCopy,
    address: String?,
    health: String?,
    onToggleNode: () -> Unit,
    onPortText: (String) -> Unit,
    onSettings: (NodeDesktopSettings) -> Unit,
    onSave: () -> Unit,
    hasTray: Boolean,
    onHide: () -> Unit,
    onDownloads: () -> Unit,
) {
    val ink = MaterialTheme.colors.onSurface
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Text(statusLine(owned = owned, portTaken = portTaken, port = settings.port, copy = copy), color = ink, style = MaterialTheme.typography.h6)
        if (health != null) Text(health, color = ink)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onToggleNode, enabled = owned || !portTaken) {
            Text(if (owned) copy.stop else copy.start)
        }
        val shared = settings.bindHost == "0.0.0.0"
        Toggle(copy.networkAccess, shared, enabled = !owned) { enabled ->
            onSettings(settings.copy(bindHost = if (enabled) "0.0.0.0" else "127.0.0.1"))
        }
        if (shared) {
            Text(address ?: copy.noLan, color = ink)
            Text(copy.hint, color = ink)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = portText,
            enabled = !owned,
            onValueChange = onPortText,
            label = { Text(copy.portLabel) },
            singleLine = true,
            colors = TextFieldDefaults.outlinedTextFieldColors(
                textColor = ink,
                cursorColor = MaterialTheme.colors.primary,
                focusedBorderColor = MaterialTheme.colors.primary,
                unfocusedBorderColor = ink.copy(alpha = 0.6f),
                focusedLabelColor = MaterialTheme.colors.primary,
                unfocusedLabelColor = ink,
            ),
        )
        Toggle(copy.startOnLaunch, settings.startNodeOnLaunch) {
            onSettings(settings.copy(startNodeOnLaunch = it))
        }
        Toggle(copy.startOnLogin, settings.startOnLogin) {
            onSettings(settings.copy(startOnLogin = it))
        }
        Toggle(copy.closeToTray, hasTray && settings.closeToTray, enabled = hasTray) {
            onSettings(settings.copy(closeToTray = it))
        }
        Spacer(Modifier.height(12.dp))
        Row {
            Button(onClick = onSave) { Text(copy.save) }
            Spacer(Modifier.width(12.dp))
            if (hasTray) {
                Button(onClick = onHide) { Text(copy.hide) }
                Spacer(Modifier.width(12.dp))
            }
            Button(onClick = onDownloads) { Text(copy.downloads) }
        }
    }
}

@Composable
private fun Toggle(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, enabled = enabled, onCheckedChange = onChange)
        Text(label, color = MaterialTheme.colors.onSurface)
    }
}
