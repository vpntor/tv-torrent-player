package org.tvtorrentplayer.desktop

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PackagePlanTest {

    @Test
    fun eachHouseMachineBuildsItsOwnInstaller() {
        assertEquals(PackageFormat.Deb, PackagePlan.format(DesktopOs.Linux, "x86_64"))
        assertEquals(PackageFormat.Deb, PackagePlan.format(DesktopOs.Linux, "aarch64"))
        assertEquals(PackageFormat.Msi, PackagePlan.format(DesktopOs.Windows, "amd64"))
        assertEquals(PackageFormat.Msi, PackagePlan.format(DesktopOs.Windows, "arm64"))
        assertEquals(PackageFormat.Dmg, PackagePlan.format(DesktopOs.Mac, "aarch64"))
    }

    @Test
    fun anIntelMacIsNotInTheSet() {
        assertNull(PackagePlan.format(DesktopOs.Mac, "x86_64"))
        assertFalse(PackagePlan.buildsHere(DesktopOs.Mac, "x86_64", DesktopOs.Mac, "x86_64"))
    }

    @Test
    fun linuxAmd64BuildsNativeDeb() {
        assertTrue(PackagePlan.buildsHere(DesktopOs.Linux, "x86_64", DesktopOs.Linux, "amd64"))
        assertFalse(PackagePlan.buildsHere(DesktopOs.Linux, "aarch64", DesktopOs.Linux, "x86_64"))
        assertFalse(PackagePlan.buildsHere(DesktopOs.Windows, "x86_64", DesktopOs.Linux, "x86_64"))
        assertFalse(PackagePlan.buildsHere(DesktopOs.Windows, "arm64", DesktopOs.Linux, "x86_64"))
        assertFalse(PackagePlan.buildsHere(DesktopOs.Mac, "aarch64", DesktopOs.Linux, "x86_64"))
    }
}
