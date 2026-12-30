package com.vibex.vibes.data.settings

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMappingTest {

    @Test
    fun mapPreferences_returnsDefaultsForEmptyPreferences() {
        val mapped = SettingsRepository.mapPreferences(emptyPreferences())
        assertEquals(AppSettings(), mapped)
    }

    @Test
    fun mapPreferences_normalizesUrlsAndTrimsWhitespace() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("ts_external_url") to "  192.168.1.50:8090///  ",
            stringPreferencesKey("ts_external_user") to "  admin  ",
            stringPreferencesKey("ts_external_pass") to "  secret  ",
            stringPreferencesKey("jacred_url") to "  https://jac.example.com///  ",
            stringPreferencesKey("tmdb_proxy_url") to "  https://proxy.example.com///  "
        )

        val mapped = SettingsRepository.mapPreferences(prefs)
        assertEquals("http://192.168.1.50:8090", mapped.torrServerExternalUrl)
        assertEquals("admin", mapped.torrServerExternalUser)
        assertEquals("  secret  ", mapped.torrServerExternalPass)
        assertEquals("https://jac.example.com", mapped.jacRedUrl)
        assertEquals("https://proxy.example.com", mapped.tmdbProxyUrl)
    }

    @Test
    fun mapPreferences_fallsBackOnBlankJacRedAndInvalidEnums() {
        val prefs = mutablePreferencesOf(
            stringPreferencesKey("jacred_url") to "   ",
            stringPreferencesKey("subtitle_size") to "UNKNOWN_SIZE",
            stringPreferencesKey("subtitle_color") to "INVALID",
            stringPreferencesKey("ts_mode") to "MAGIC",
            stringPreferencesKey("torrent_size_preset") to "HUGE",
            stringPreferencesKey("audio_preference") to "KLINGON",
            stringPreferencesKey("catalog_filter_mode") to "BROKEN"
        )

        val mapped = SettingsRepository.mapPreferences(prefs)
        assertEquals(AppSettings.DEFAULT_JACRED_URL, mapped.jacRedUrl)
        assertEquals(SubtitleSize.NORMAL, mapped.subtitleSize)
        assertEquals(SubtitleColor.WHITE, mapped.subtitleColor)
        assertEquals(TorrServerMode.EMBEDDED, mapped.torrServerMode)
        assertEquals(TorrentSizePreset.UNLIMITED, mapped.torrentSizePreset)
        assertEquals(AudioPreference.RUSSIAN, mapped.audioPreference)
        assertEquals(CatalogFilterMode.STRICT, mapped.catalogFilterMode)
    }

    @Test
    fun mapPreferences_mapsOptionalTopTabsWithFalseDefaults() {
        val defaults = SettingsRepository.mapPreferences(emptyPreferences())
        assertFalse(defaults.showDocumentaryTab)
        assertFalse(defaults.showAnimationTab)

        val enabled = SettingsRepository.mapPreferences(
            mutablePreferencesOf(
                booleanPreferencesKey("show_documentary_tab") to true,
                booleanPreferencesKey("show_animation_tab") to true
            )
        )
        assertTrue(enabled.showDocumentaryTab)
        assertTrue(enabled.showAnimationTab)
    }
}
