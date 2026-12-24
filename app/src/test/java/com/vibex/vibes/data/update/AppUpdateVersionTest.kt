package com.vibex.vibes.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateVersionTest {

    @Test
    fun newerVersionsDetectedProperly() {
        assertTrue(AppUpdateManager.isNewerVersion("v1.4.0", "1.3.0"))
        assertTrue(AppUpdateManager.isNewerVersion("1.3.1", "1.3.0"))
        assertTrue(AppUpdateManager.isNewerVersion("2.0", "1.9.9"))
        assertTrue(AppUpdateManager.isNewerVersion("V1.3.0.1", "1.3.0"))
    }

    @Test
    fun equalAndOlderVersionsReturnFalse() {
        assertFalse(AppUpdateManager.isNewerVersion("v1.3.0", "1.3.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.3", "1.3.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.2.9", "1.3.0"))
        assertFalse(AppUpdateManager.isNewerVersion("invalid", "1.3.0"))
    }

    @Test
    fun prereleaseComparisonMatchesSemver() {
        assertTrue(AppUpdateManager.isNewerVersion("1.3.0", "1.3.0-beta"))
        assertFalse(AppUpdateManager.isNewerVersion("1.3.0-beta", "1.3.0"))
        assertFalse(AppUpdateManager.isNewerVersion("1.3.0-beta", "1.3.0-alpha"))
    }

    @Test
    fun selectApkAssetPrefersReleaseApkAndIgnoresOtherFiles() {
        val assets = listOf(
            GitHubAsset("checksums.txt", 120L, "https://example.com/checksums.txt"),
            GitHubAsset("Vibes_1.4.0-debug.apk", 1000L, "https://example.com/debug.apk"),
            GitHubAsset("Vibes_1.4.0.apk", 2000L, "https://example.com/release.apk")
        )
        assertEquals("Vibes_1.4.0.apk", AppUpdateManager.selectApkAsset(assets)?.name)
        assertNull(AppUpdateManager.selectApkAsset(listOf(assets.first())))
    }
}
