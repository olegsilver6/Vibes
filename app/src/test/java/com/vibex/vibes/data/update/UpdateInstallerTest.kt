package com.vibex.vibes.data.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInstallerTest {

    @Test
    fun mapInstallStatusHandlesKnownStatuses() {
        assertEquals(
            UpdateInstallOutcome.PendingUserAction,
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_PENDING_USER_ACTION, null)
        )
        assertEquals(
            UpdateInstallOutcome.Success,
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_SUCCESS, null)
        )
        assertEquals(
            UpdateInstallOutcome.Aborted,
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_ABORTED, "User aborted")
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Недостаточно памяти для установки обновления"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_STORAGE, null)
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Конфликт подписи или установленного пакета"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_CONFLICT, null)
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Файл обновления несовместим с устройством"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_INCOMPATIBLE, null)
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Файл обновления повреждён"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_INVALID, null)
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Установка заблокирована системой"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE_BLOCKED, null)
        )
    }

    @Test
    fun mapInstallStatusHandlesGenericFailureMessages() {
        assertEquals(
            UpdateInstallOutcome.Failure("Custom error"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE, "  Custom error  ")
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Не удалось установить обновление (код ${PackageInstaller.STATUS_FAILURE})"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE, "   ")
        )
        assertEquals(
            UpdateInstallOutcome.Failure("Не удалось установить обновление (код ${PackageInstaller.STATUS_FAILURE})"),
            UpdateInstaller.mapInstallStatus(PackageInstaller.STATUS_FAILURE, null)
        )
    }

    @Test
    fun isPendingRelaunchValidRespectsTimeWindow() {
        val now = 1_000_000L
        assertTrue(UpdateInstaller.isPendingRelaunchValid(now + 1_000L, now))
        assertTrue(UpdateInstaller.isPendingRelaunchValid(now, now))
        assertTrue(UpdateInstaller.isPendingRelaunchValid(now + UpdateInstaller.RELAUNCH_WINDOW_MS, now))

        assertFalse(UpdateInstaller.isPendingRelaunchValid(now - 1L, now))
        assertFalse(UpdateInstaller.isPendingRelaunchValid(0L, now))
        assertFalse(UpdateInstaller.isPendingRelaunchValid(-100L, now))
        assertFalse(UpdateInstaller.isPendingRelaunchValid(now + UpdateInstaller.RELAUNCH_WINDOW_MS + 1L, now))
    }
}
