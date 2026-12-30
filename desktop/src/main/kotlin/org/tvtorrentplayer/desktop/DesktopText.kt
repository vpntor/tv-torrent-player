package org.tvtorrentplayer.desktop

data class DesktopCopy(
    val title: String,
    val portLabel: String,
    val addressLabel: String,
    val networkAccess: String,
    val noLan: String,
    val startOnLaunch: String,
    val startOnLogin: String,
    val closeToTray: String,
    val save: String,
    val hide: String,
    val open: String,
    val start: String,
    val stop: String,
    val quit: String,
    val statusStopped: String,
    val statusRunning: String,
    val statusPortTaken: String,
    val statusReserved: String,
    val healthSignedIn: String,
    val healthSignedOut: String,
    val logLabel: String,
    val logEmpty: String,
    val hint: String,
    val downloads: String,
    val settings: String,
    val openDownloads: String,
    val nodeStopped: String,
    val nodeNotResponding: String,
    val noDownloads: String,
    val downloading: String,
    val seeding: String,
    val deleteDownload: String,
    val freeSpace: String,
    val deleteFailed: String,
)

object DesktopText {
    const val title = "TV Torrent Player Node"
    const val portLabel = "Port"
    const val addressLabel = "Address for the TV"
    const val noLan = "This computer has no LAN address"
    const val startOnLaunch = "Start the node when this app opens"
    const val startOnLogin = "Start this app when the system starts"
    const val closeToTray = "Close hides the window in the tray"
    const val save = "Save"
    const val hide = "Hide"
    const val open = "Open"
    const val start = "Start"
    const val stop = "Stop"
    const val quit = "Quit"
    const val statusStopped = "Stopped"
    const val statusRunning = "Running"
    const val statusPortTaken = "Port already in use"
    const val statusReserved = "This port is reserved"
    const val healthSignedIn = "RuTracker signed in"
    const val healthSignedOut = "RuTracker signed out"
    const val logLabel = "Log"
    const val logEmpty = "No log yet"
    const val hint = "Type this address into the TV, in Settings, Home node address."
    const val downloads = "Downloads"
    const val settings = "Settings"
    const val openDownloads = "Open downloads"
    const val nodeStopped = "The node is stopped."
    const val nodeNotResponding = "The node is not responding."
    const val noDownloads = "No downloads"
    const val downloading = "Downloading"
    const val seeding = "Seeding"
    const val deleteDownload = "Delete"
    const val freeSpace = "%s free"
    const val deleteFailed = "Delete did not finish."

    val english = DesktopCopy(
        title, portLabel, addressLabel, "Allow network access without a password (trusted networks only)", noLan, startOnLaunch, startOnLogin, closeToTray,
        save, hide, open, start, stop, quit, statusStopped, statusRunning, statusPortTaken,
        statusReserved, healthSignedIn, healthSignedOut, logLabel, logEmpty, hint,
        downloads, settings, openDownloads, nodeStopped, nodeNotResponding, noDownloads,
        downloading, seeding, deleteDownload, freeSpace, deleteFailed,
    )

    val russian = DesktopCopy(
        title = "Узел TV Torrent Player",
        portLabel = "Порт",
        addressLabel = "Адрес для телевизора",
        networkAccess = "Открыть доступ без пароля только в доверенной сети",
        noLan = "У этого компьютера нет адреса в локальной сети",
        startOnLaunch = "Запускать узел при открытии программы",
        startOnLogin = "Запускать программу при входе в систему",
        closeToTray = "Закрытие прячет окно в трей",
        save = "Сохранить",
        hide = "Скрыть",
        open = "Открыть",
        start = "Запуск",
        stop = "Стоп",
        quit = "Выход",
        statusStopped = "Остановлено",
        statusRunning = "Работает",
        statusPortTaken = "Порт уже занят",
        statusReserved = "Этот порт занят другой службой",
        healthSignedIn = "Вход на RuTracker выполнен",
        healthSignedOut = "Входа на RuTracker нет",
        logLabel = "Журнал",
        logEmpty = "Журнала пока нет",
        hint = "Введите этот адрес в телевизоре: Настройки, адрес домашней ноды.",
        downloads = "Загрузки",
        settings = "Настройки",
        openDownloads = "Открыть загрузки",
        nodeStopped = "Узел остановлен.",
        nodeNotResponding = "Узел не отвечает.",
        noDownloads = "Загрузок нет",
        downloading = "Загрузка",
        seeding = "Раздача",
        deleteDownload = "Удалить",
        freeSpace = "Свободно %s",
        deleteFailed = "Удаление не выполнено.",
    )

    fun forLanguage(tag: String): DesktopCopy =
        if (tag.trim().lowercase().startsWith("ru")) russian else english
}
