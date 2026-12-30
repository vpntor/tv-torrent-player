package org.tvtorrentplayer.tv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tvtorrentplayer.tv.parse.ParseModelProvider

class SearchModeSettingsTest {

    @Test
    fun defaultAppSettings_searchViaHomeNodeOff_officialProxyOn() {
        val settings = AppSettings()
        assertFalse(settings.searchViaHomeNode)
        assertTrue(settings.officialProxyEnabled)
        assertEquals(ParseModelProvider.OFF, settings.parseModelProvider)
    }

    @Test
    fun settingsRepository_exposesSearchModePreferenceKeys() {
        assertNotNull(SettingsRepository.KEY_SEARCH_VIA_HOME_NODE)
        assertNotNull(SettingsRepository.KEY_OFFICIAL_PROXY_ENABLED)
    }

    @Test
    fun searchRepository_declaresTvDirectAndHomeNodePaths() {
        val names = SearchRepository::class.java.declaredMethods.map { it.name }.toSet()
        assertTrue("runSearchTvDirect" in names)
        assertTrue("runSearchViaHomeNode" in names)
    }
}
