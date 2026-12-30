package org.tvtorrentplayer.tv.ui

import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import org.tvtorrentplayer.tv.poster.PosterMark

object PosterMarkView {

    fun showLetter(poster: ImageView, mark: TextView, title: String) {
        val letters = PosterMark.letters(title)
        if (letters.isEmpty()) {
            mark.text = ""
            mark.visibility = View.GONE
            poster.backgroundTintList = null
            return
        }
        mark.text = letters
        mark.visibility = View.VISIBLE
        val bg = poster.background?.mutate()
        if (bg != null) {
            poster.background = bg
            poster.backgroundTintMode = PorterDuff.Mode.SRC_IN
            poster.backgroundTintList = ColorStateList.valueOf(PosterMark.background(title))
        }
    }

    fun showPhoto(poster: ImageView, mark: TextView) {
        mark.visibility = View.GONE
        poster.backgroundTintList = null
    }
}
