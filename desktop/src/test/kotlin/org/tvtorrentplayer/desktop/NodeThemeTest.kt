package org.tvtorrentplayer.desktop

import androidx.compose.ui.graphics.luminance
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NodeThemeTest {

    @Test
    fun bodyTextIsLightOnADarkGround() {
        val colors = NodeTheme.colors()
        val text = colors.onSurface.luminance()
        val ground = colors.background.luminance()
        assertTrue(text > 0.8f)
        assertTrue(ground < 0.15f)
        assertTrue((text + 0.05f) / (ground + 0.05f) > 7f)
    }
}
