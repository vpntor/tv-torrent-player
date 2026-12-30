package org.tvtorrentplayer.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.tvtorrentplayer.desktop.tray.trayMarkName
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class AppIconTest {
    @Test
    fun trayAndWindowUseTheSameHighContrastMark() {
        val tray = image("tray.png")
        val tray22 = image("tray-22.png")
        val tray32 = image("tray-32.png")
        val window = image("icon.png")
        assertEquals(16, tray.width)
        assertEquals(16, tray.height)
        assertEquals(22, tray22.width)
        assertEquals(22, tray22.height)
        assertEquals(32, tray32.width)
        assertEquals(32, tray32.height)
        assertTrue(window.width >= 256 && window.height == window.width)
        assertTrue(isSharp(tray) && isSharp(tray22) && isSharp(tray32))
        assertTrue(isGrayMark(tray) && isGrayMark(tray22) && isGrayMark(tray32))
        assertTrue(isGrayMark(window))
        assertEquals("tray.png", trayMarkName(16))
        assertEquals("tray.png", trayMarkName(24))
        assertEquals("tray-22.png", trayMarkName(22))
        assertEquals("tray-32.png", trayMarkName(32))
    }

    private fun image(name: String) =
        ImageIO.read(checkNotNull(javaClass.classLoader.getResourceAsStream(name)) { name })

    private fun isSharp(image: BufferedImage): Boolean {
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = image.getRGB(x, y)
                val alpha = pixel ushr 24 and 0xff
                if (alpha != 0 && alpha != 255) return false
                if (alpha == 0) continue
                val red = pixel ushr 16 and 0xff
                val green = pixel ushr 8 and 0xff
                val blue = pixel and 0xff
                if (red != green || green != blue) return false
                if (red != 0 && red != 255) return false
            }
        }
        return true
    }

    private fun isGrayMark(image: BufferedImage): Boolean {
        var light = 0
        var dark = 0
        var colorful = 0
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val pixel = image.getRGB(x, y)
                val alpha = pixel ushr 24 and 0xff
                if (alpha < 200) continue
                val red = pixel ushr 16 and 0xff
                val green = pixel ushr 8 and 0xff
                val blue = pixel and 0xff
                if (maxOf(red, green, blue) - minOf(red, green, blue) > 24) colorful += 1
                val tone = (red + green + blue) / 3
                if (tone > 200) light += 1
                if (tone < 40) dark += 1
            }
        }
        return colorful == 0 && light > 8 && dark > 8
    }
}
