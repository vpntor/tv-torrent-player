package org.tvtorrentplayer.tv.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.IOException

internal const val MAX_APK_BYTES = 160L * 1024 * 1024
internal const val MAX_METADATA_BYTES = 16 * 1024
internal const val SPACE_RESERVE = 32L * 1024 * 1024
internal const val CHECK_INTERVAL = 6L * 60 * 60 * 1000
internal const val REMIND_AFTER = 24L * 60 * 60 * 1000

internal enum class UpdateError { NETWORK, UNAVAILABLE, INVALID, SPACE, PERMISSION, CANCELLED, INSTALL, BUSY }
internal class UpdateException(val problem: UpdateError) : IOException(problem.name)

internal fun verifyUpdate(ok: Boolean) {
    if (!ok) throw UpdateException(UpdateError.INVALID)
}

@Serializable
internal data class ReleaseInfo(
    val schemaVersion: Int,
    val applicationId: String,
    val versionCode: Int,
    val versionName: String,
    val minSdk: Int,
    val tag: String,
    val sizeBytes: Long,
    val sha256: String,
    val notes: String,
    val prerelease: Boolean = false,
    val localizedNotes: Map<String, String> = emptyMap(),
) {
    val label: String get() = "$versionName ($versionCode)"
    fun notesFor(language: String) = localizedNotes[language] ?: notes

    companion object {

        fun parse(text: String, appId: String, installed: Long, sdk: Int): ReleaseInfo? {
            verifyUpdate(text.toByteArray().size <= MAX_METADATA_BYTES)
            val release = try {
                val obj = Json.parseToJsonElement(text).jsonObject

                for (field in listOf("schemaVersion", "versionCode", "minSdk", "sizeBytes")) {
                    val value = obj[field] as? JsonPrimitive
                    verifyUpdate(value != null && !value.isString && value.content.matches(Regex("[0-9]+")))
                }
                obj["prerelease"]?.let { value ->
                    verifyUpdate(value is JsonPrimitive && !value.isString && value.content in setOf("true", "false"))
                }
                Json.decodeFromJsonElement<ReleaseInfo>(obj)
            } catch (_: IllegalArgumentException) {
                throw UpdateException(UpdateError.INVALID)
            }
            with(release) {
                verifyUpdate(schemaVersion == 1 && applicationId == appId && versionCode > 0 && minSdk > 0)
                if (prerelease || versionCode <= installed || minSdk > sdk) return null
                if ('-' in versionName || '-' in tag) return null
                verifyUpdate(tag == "v$versionCode" && versionName.matches(Regex("""[0-9]{1,8}\.[0-9]{1,8}\.[0-9]{1,8}""")))
                verifyUpdate(sizeBytes in 1..MAX_APK_BYTES && sha256.matches(Regex("[0-9a-f]{64}")))
                verifyUpdate(localizedNotes.keys.all { it == "ru" || it == "uk" })
                for (note in localizedNotes.values + notes) {
                    verifyUpdate(note.length <= 300 && note.none { it.isISOControl() && it != '\n' })
                }
            }
            return release
        }
    }
}

internal data class ArchiveIdentity(
    val packageName: String,
    val versionCode: Long,
    val versionName: String?,
    val minSdk: Int,
    val signers: Set<String>,
    val debuggable: Boolean,
    val abis: Set<String>,
) {
    fun verify(release: ReleaseInfo, installedCode: Long, installedSigners: Set<String>, sdk: Int, deviceAbis: List<String>) {
        verifyUpdate(packageName == release.applicationId && versionCode == release.versionCode.toLong())
        verifyUpdate(versionCode > installedCode && versionName == release.versionName)
        verifyUpdate(minSdk == release.minSdk && minSdk <= sdk && abis.any { it in deviceAbis })
        verifyUpdate(!debuggable && signers.isNotEmpty() && signers == installedSigners)
    }
}

internal object UpdatePolicy {

    fun checkDue(now: Long, last: Long, failures: Int): Boolean {
        val interval = CHECK_INTERVAL * (1L shl (failures - 1).coerceIn(0, 2))
        return last == 0L || now < last || now - last >= interval
    }

    fun snoozed(code: Int, lastCode: Int, now: Long, deferredAt: Long) =
        code == lastCode && now - deferredAt in 0 until REMIND_AFTER

    fun automatic(sdk: Int, optedIn: Boolean, permission: Boolean) = sdk >= 31 && optedIn && permission

    fun checkSpace(available: Long, bytes: Long, downloading: Boolean) {

        if (available < bytes * (if (downloading) 2 else 1) + SPACE_RESERVE) {
            throw UpdateException(UpdateError.SPACE)
        }
    }
}
