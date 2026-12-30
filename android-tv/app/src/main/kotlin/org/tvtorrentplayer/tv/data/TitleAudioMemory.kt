package org.tvtorrentplayer.tv.data

import android.content.Context
import org.tvtorrentplayer.tv.ui.details.AudioOption

class TitleAudioMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(keys: List<String>): AudioOption? {
        for (key in keys) {
            val raw = prefs.getString(storageKey(key), null) ?: continue
            decode(raw)?.let { return it }
        }
        return null
    }

    fun save(keys: List<String>, option: AudioOption) {
        if (keys.isEmpty()) return
        val encoded = encode(option)
        val editor = prefs.edit()
        for (key in keys) {
            editor.putString(storageKey(key), encoded)
        }
        editor.commit()
    }

    private fun encode(option: AudioOption): String = option.language + "\n" + option.kind.orEmpty()

    private fun decode(raw: String): AudioOption? {
        val language = raw.substringBefore('\n').trim()
        val kind = raw.substringAfter('\n', "").trim().ifEmpty { null }
        if (language.isEmpty() && kind == null) return null
        return AudioOption(language, kind)
    }

    private fun storageKey(key: String): String = "audio:$key"

    companion object {
        private const val PREFS = "tvtp_title_audio"
    }
}
