package org.tvtorrentplayer.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.node.HealthLine

class DesktopTextTest {

    @Test
    fun englishStaysTheDefault() {
        assertEquals(DesktopText.english, DesktopText.forLanguage("en"))
        assertEquals(DesktopText.english, DesktopText.forLanguage(""))
        assertEquals("Start", DesktopText.forLanguage("en").start)
    }

    @Test
    fun russianSitsBesideEnglish() {
        val copy = DesktopText.forLanguage("ru-RU")
        assertEquals("Запуск", copy.start)
        assertEquals("Порт уже занят", copy.statusPortTaken)
        assertEquals("Журнала пока нет", copy.logEmpty)
        assertEquals("Загрузки", copy.downloads)
        assertEquals("Открыть загрузки", copy.openDownloads)
        assertEquals("Удалить", copy.deleteDownload)
        val line = HealthLine.format("ok", loggedIn = true, uptimeSeconds = 12, copy = copy)
        assertEquals("ok · Вход на RuTracker выполнен · 12s", line)
    }
}
