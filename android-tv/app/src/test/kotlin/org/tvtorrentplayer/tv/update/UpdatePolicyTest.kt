package org.tvtorrentplayer.tv.update

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.tvtorrentplayer.tv.data.UpdateSettings

internal val sampleRelease = ReleaseInfo(
    1, "org.tvtorrentplayer.tv", 166, "0.5.1", 30, "v166", 123456L, "1b".repeat(32), "A short note.",
)

class UpdatePolicyTest {
    private val release = sampleRelease
    private fun parse(info: ReleaseInfo) =
        ReleaseInfo.parse(Json.encodeToString(info), release.applicationId, 165, 30)

    @Test fun stableNumericUpgradeAndIndependentOptOuts() {
        assertEquals(release, parse(release))
        assertEquals("0.5.1 (166)", release.label)
        assertEquals(UpdateSettings(true, true, false), UpdateSettings())
        assertNotNull(parse(release.copy(versionName = "0.0.1")))
    }

    @Test fun localizedNotesAreBoundedAndEnglishIsTheFallback() {
        val translated = parse(release.copy(localizedNotes = mapOf("ru" to "Исправления", "uk" to "Виправлення")))!!
        assertEquals("Исправления", translated.notesFor("ru"))
        assertEquals("Виправлення", translated.notesFor("uk"))
        assertEquals(release.notes, translated.notesFor("en"))
        assertEquals(release.notes, release.notesFor("ru"))
        assertThrows(UpdateException::class.java) { parse(release.copy(localizedNotes = mapOf("ru" to "x".repeat(301)))) }
    }

    @Test fun oldEqualIncompatibleAndPrereleaseAreIgnored() {
        for (ignored in listOf(
            release.copy(versionCode = 164), release.copy(versionCode = 165), release.copy(minSdk = 31),
            release.copy(prerelease = true), release.copy(versionName = "1.0.0-rc1"), release.copy(tag = "v166-beta"),
        )) assertNull(parse(ignored))
    }

    @Test fun malformedOrOversizedMetadataIsRejected() {
        for (invalid in listOf(
            release.copy(applicationId = "another.app"), release.copy(schemaVersion = 2),
            release.copy(tag = "other"), release.copy(tag = "v167"), release.copy(tag = "../v166"),
            release.copy(tag = "https://evil.invalid"), release.copy(versionCode = -1), release.copy(versionName = "abc"),
            release.copy(minSdk = 0), release.copy(sizeBytes = -1L), release.copy(sizeBytes = MAX_APK_BYTES + 1),
            release.copy(sha256 = "z".repeat(64)), release.copy(sha256 = "ff"), release.copy(notes = "a".repeat(301)),
        )) assertThrows(UpdateException::class.java) { parse(invalid) }
        for (invalid in listOf(
            "{}", " ", "{", " ".repeat(MAX_METADATA_BYTES + 1),
            Json.encodeToString(release).replace(":166,", ":\"166\","),
            Json.encodeToString(release).replaceFirst("{", """{"prerelease":"false", """),
            Json.encodeToString(release).replaceFirst("{", """{"apkUrl":"https://example.invalid/", """),
        )) assertThrows(UpdateException::class.java) { ReleaseInfo.parse(invalid, release.applicationId, 165, 31) }
    }

    @Test fun versionPackageSdkAbiDebugAndCurrentSignerMustAllMatch() {
        val archive = ArchiveIdentity(release.applicationId, 166, release.versionName, 30, setOf("release"), false,
            setOf("arm64-v8a", "armeabi-v7a"))
        fun verify(candidate: ArchiveIdentity, code: Long = 165) =
            candidate.verify(release, code, setOf("release"), 30, listOf("armeabi-v7a"))
        verify(archive)
        for (wrong in listOf(
            archive.copy(packageName = "another.app"), archive.copy(versionCode = 164L),
            archive.copy(versionName = "1.0.0"), archive.copy(minSdk = 31), archive.copy(abis = setOf("x86")),
            archive.copy(signers = emptySet()), archive.copy(signers = setOf("release", "other")),
            archive.copy(signers = setOf("other")), archive.copy(debuggable = true),
        )) assertThrows(UpdateException::class.java) { verify(wrong) }
        assertThrows(UpdateException::class.java) { verify(archive, 166) }
        assertThrows(UpdateException::class.java) { verify(archive, 167) }
    }

    @Test fun sixHourGatePersistsBackoffAndHandlesClockChanges() {
        val last = 50_000_000L
        assertTrue(UpdatePolicy.checkDue(last, 0L, 0))
        assertFalse(UpdatePolicy.checkDue(last + CHECK_INTERVAL - 1, last, 0))
        assertTrue(UpdatePolicy.checkDue(last + CHECK_INTERVAL, last, 0))
        assertFalse(UpdatePolicy.checkDue(last + CHECK_INTERVAL, last, 2))
        assertTrue(UpdatePolicy.checkDue(last + CHECK_INTERVAL * 2, last, 2))
        assertTrue(UpdatePolicy.checkDue(last + CHECK_INTERVAL * 4, last, 99))
        assertTrue(UpdatePolicy.checkDue(last - 1, last, 2))
    }

    @Test fun laterOnlySuppressesTheSameVersionForOneDay() {
        assertTrue(UpdatePolicy.snoozed(166, 166, 1234L, 1234L))
        assertFalse(UpdatePolicy.snoozed(167, 166, 1234L, 1234L))
        assertFalse(UpdatePolicy.snoozed(166, 166, 1234L + REMIND_AFTER, 1234L))
        assertFalse(UpdatePolicy.snoozed(166, 166, 1L, 1234L))
    }

    @Test fun silentRequestRequiresNewEnoughSystemConsentAndPermission() {
        assertFalse(UpdatePolicy.automatic(30, true, true))
        assertFalse(UpdatePolicy.automatic(31, false, true))
        assertFalse(UpdatePolicy.automatic(35, true, false))
        assertTrue(UpdatePolicy.automatic(31, true, true))
    }

    @Test fun countsTheAdditionalInstallerCopyAndKeepsItsReserve() {
        val size = MAX_APK_BYTES
        UpdatePolicy.checkSpace(SPACE_RESERVE + size * 2, size, true)
        UpdatePolicy.checkSpace(SPACE_RESERVE + size, size, false)
        for (downloading in listOf(true, false)) {
            val failure = assertThrows(UpdateException::class.java) {
                val space = SPACE_RESERVE + size * (if (downloading) 2 else 1) - 1
                UpdatePolicy.checkSpace(space, size, downloading)
            }
            assertEquals(UpdateError.SPACE, failure.problem)
        }
    }
}
