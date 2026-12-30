package org.tvtorrentplayer.tv.codec

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import org.tvtorrentplayer.tv.search.ReleaseMember
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import org.tvtorrentplayer.tv.playback.tracks.PlaybackCodecRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.codecDataStore: DataStore<Preferences> by preferencesDataStore(name = "tvtp_codec_probe")

@Serializable
data class CodecProbeSnapshot(
    val fingerprint: String,
    val mimeTypes: Set<String>,
    val avcHigh10: Boolean,
)

class CodecCapabilitiesStore(private val context: Context) {

    private val rejected = context.getSharedPreferences("video_profiles", Context.MODE_PRIVATE)

    fun rememberVideoFailure(member: ReleaseMember, label: String) {
        val key = VideoProfile.cacheKey(member, Build.FINGERPRINT) ?: return
        rejected.edit().putString(key, label).apply()
    }

    fun unsupportedVideo(member: ReleaseMember): String? {
        val key = VideoProfile.cacheKey(member, Build.FINGERPRINT)
        if (key != null) rejected.getString(key, null)?.let { return it }
        return if (cached?.avcHigh10 == false && VideoProfile.namedHigh10(member)) VideoProfile.HIGH_10 else null
    }

    private val json = Json { ignoreUnknownKeys = true }

  @Volatile
    private var cached: CodecProbeSnapshot? = null

    fun getOrProbeBlocking(): CodecProbeSnapshot {
        cached?.let { return it }
        return runBlocking { getOrProbe() }
    }

    suspend fun getOrProbe(): CodecProbeSnapshot = withContext(Dispatchers.Default) {
        cached?.let { return@withContext it }
        val prefs = context.codecDataStore.data.first()
        val stored = prefs[KEY_PROBE_JSON]
        val fp = Build.FINGERPRINT
        if (stored != null) {
            try {
                val snap = json.decodeFromString<CodecProbeSnapshot>(stored)
                if (snap.fingerprint == fp) {
                    val published = publish(snap)
                    cached = published
                    return@withContext published
                }
            } catch (_: Exception) {
            }
        }
        val snap = probe(fp)
        context.codecDataStore.edit {
            it[KEY_PROBE_JSON] = json.encodeToString(snap)
        }
        val published = publish(snap)
        cached = published
        published
    }

    @OptIn(UnstableApi::class)
    private fun publish(snap: CodecProbeSnapshot): CodecProbeSnapshot {
        if (!FfmpegLibrary.isAvailable()) return snap
        val mimeTypes = snap.mimeTypes + PlaybackCodecRule.softwareDtsMimes
        return if (mimeTypes == snap.mimeTypes) snap else snap.copy(mimeTypes = mimeTypes)
    }

    private fun probe(fingerprint: String): CodecProbeSnapshot {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val mimes = mutableSetOf<String>()
        var high10 = false
        for (codec in list.codecInfos) {
            if (!codec.isEncoder) {
                for (type in codec.supportedTypes) {
                    mimes.add(type.lowercase())
                    if (!high10 && type.equals("video/avc", ignoreCase = true)) {
                        high10 = runCatching {
                            codec.getCapabilitiesForType(type).profileLevels.any {
                                it.profile == MediaCodecInfo.CodecProfileLevel.AVCProfileHigh10
                            }
                        }.getOrDefault(false)
                    }
                }
            }
        }
        return CodecProbeSnapshot(fingerprint, mimes, high10)
    }

    fun isCodecSupported(recordCodec: String?, qualityTags: List<String>, titleRaw: String): Boolean {
        val family = CodecMapper.resolveFamily(recordCodec, qualityTags, titleRaw) ?: return true
        val snap = getOrProbeBlocking()
        return when (family) {
            CodecFamily.H264 -> snap.mimeTypes.any { it == "video/avc" }
            CodecFamily.HEVC -> snap.mimeTypes.any { it == "video/hevc" }
            CodecFamily.AV1 -> snap.mimeTypes.any { it == "video/av01" }
            CodecFamily.VP9 -> snap.mimeTypes.any { it == "video/x-vnd.on2.vp9" || it == "video/vp9" }
            CodecFamily.DOLBY_VISION -> snap.mimeTypes.any {
                it.contains("dv") || it.contains("dolby")
            }
            CodecFamily.UNKNOWN -> true
        }
    }

    companion object {
        private val KEY_PROBE_JSON = stringPreferencesKey("codec_probe_json")
    }
}
