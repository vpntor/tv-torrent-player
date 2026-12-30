package org.tvtorrentplayer.tv.trailer

import android.content.Context
import android.content.Intent
import android.net.Uri

object TrailerOpener {

    private val youtubeId = Regex("""[A-Za-z0-9_-]{6,64}""")

    fun open(context: Context, youtubeKey: String) {
        val id = youtubeKey.trim()
        if (!youtubeId.matches(id)) return
        val tv = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")).apply {
            setPackage("com.google.android.youtube.tv")
        }
        if (tv.resolveActivity(context.packageManager) != null) {
            context.startActivity(tv)
            return
        }
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")),
        )
    }
}
