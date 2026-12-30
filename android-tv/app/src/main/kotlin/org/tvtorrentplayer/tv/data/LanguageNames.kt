package org.tvtorrentplayer.tv.data

import android.content.Context
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.playback.tracks.Iso639

object LanguageNames {

    fun displayName(context: Context, iso6391: String?): String {
        if (iso6391.isNullOrBlank()) return context.getString(R.string.track_lang_unknown)
        val res = when (iso6391) {
            "ru" -> R.string.lang_name_ru
            "en" -> R.string.lang_name_en
            "uk" -> R.string.lang_name_uk
            "de" -> R.string.lang_name_de
            "fr" -> R.string.lang_name_fr
            "es" -> R.string.lang_name_es
            "it" -> R.string.lang_name_it
            "ja" -> R.string.lang_name_ja
            "ko" -> R.string.lang_name_ko
            "zh" -> R.string.lang_name_zh
            else -> R.string.track_lang_unknown
        }
        return context.getString(res)
    }

    fun fromAnyTag(context: Context, tag: String?): String =
        displayName(context, Iso639.toIso6391(tag))
}
