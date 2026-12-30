package org.tvtorrentplayer.tv.ui

import org.tvtorrentplayer.tv.diagnostic
import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import coil.imageLoader
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import kotlinx.coroutines.launch
import org.tvtorrentplayer.tv.BuildConfig
import org.tvtorrentplayer.tv.R
import org.tvtorrentplayer.tv.TvApplication

internal class PosterBinding private constructor(
    private val poster: ImageView,
    private val mark: TextView,
    private val release: String,
    private val direct: String?,
    private val details: Boolean,
    private val editions: () -> List<String>,
) : View.OnAttachStateChangeListener {
    private val app = TvApplication.from(poster.context)
    private val kind = if (details) "details" else "tile"
    private val key = key(kind, release, direct)
    private var job: Job? = null
    private var shown = false

    private fun start() {
        if (shown || job?.isActive == true) return
        val start = SystemClock.elapsedRealtime()
        val loader = poster.context.imageLoader
        val bitmap = loader.memoryCache?.get(MemoryCache.Key(key))?.bitmap
        if (bitmap != null && !bitmap.isRecycled) {
            poster.setImageBitmap(bitmap)
            ready("memory", start, 0, 0)
            return
        }
        job = app.applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                var image = app.posterResolver.resolve(release, direct, editions) ?: return@launch
                for (attempt in 0..1) {
                    val hit = image.hit
                    val request = request(poster.context, key, hit.file, details)
                    val result = loader.execute(request)
                    currentCoroutineContext().ensureActive()
                    if (poster.getTag(R.id.poster_binding) !== this@PosterBinding) return@launch
                    if (result is SuccessResult) {
                        poster.setImageDrawable(result.drawable)
                        ready(if (hit.downloaded) "network" else "disk", start, image.lookupMs, image.fileMs, image.alternate)
                        return@launch
                    }

                    app.posterCache.invalidate(hit)
                    if (attempt > 0) return@launch
                    image = app.posterResolver.resolve(release, direct, editions, image.url.takeIf { hit.downloaded })
                        ?: return@launch
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (BuildConfig.DEBUG) diagnostic { Log.w(TAG, "poster unavailable: ${error.javaClass.simpleName}") }
            }
        }
    }

    private fun ready(source: String, start: Long, lookup: Long, file: Long, alternate: Boolean = false) {
        shown = true
        PosterMarkView.showPhoto(poster, mark)
        if (details) poster.contentDescription = poster.context.getString(R.string.details_poster)
        if (BuildConfig.DEBUG) {
            val elapsed = SystemClock.elapsedRealtime() - start
            diagnostic { Log.d(TAG, "$kind source=$source totalMs=$elapsed lookupMs=$lookup fileMs=$file drawMs=${elapsed - lookup - file} alternate=$alternate") }
        }
    }

    override fun onViewAttachedToWindow(v: View) = start()

    override fun onViewDetachedFromWindow(v: View) {
        job?.cancel()
        job = null
    }

    companion object {
        private const val TAG = "PosterTime"

        private fun key(kind: String, release: String, direct: String?) = "poster:$kind:$release|${direct.orEmpty()}"

        private fun request(context: Context, key: String, file: File, details: Boolean): ImageRequest {
            val resources = context.resources
            val width = if (details) (220 * resources.displayMetrics.density).toInt()
                else resources.getDimensionPixelSize(R.dimen.card_width)
            val height = if (details) (320 * resources.displayMetrics.density).toInt()
                else resources.getDimensionPixelSize(R.dimen.card_height)
            return ImageRequest.Builder(context)
                .data(file)
                .size(width, height)
                .scale(Scale.FILL)
                .memoryCacheKey(key)
                .diskCachePolicy(CachePolicy.DISABLED)
                .build()
        }

        suspend fun warmHistory(app: TvApplication) {
            val items = app.continueWatchingRepository.firstCovers()
            for (item in items) {
                val direct = item.poster_url?.trim()?.takeIf { it.isNotEmpty() }
                val file = direct?.let { app.posterCache.local(it) }
                    ?: app.topicPosters.saved(item.release_url)?.imageUrl?.let { app.posterCache.local(it) }
                    ?: continue
                val key = key("tile", item.release_url, direct)
                app.imageLoader.execute(request(app, key, file.file, false))
            }
        }

        fun bind(
            poster: ImageView,
            mark: TextView,
            title: String,
            releaseUrl: String,
            posterUrl: String?,
            details: Boolean = false,
            editions: () -> List<String> = { emptyList() },
        ) {
            val direct = posterUrl?.trim()?.takeIf { it.isNotEmpty() }
            val previous = poster.getTag(R.id.poster_binding) as? PosterBinding
            if (previous != null && previous.direct == direct && previous.release == releaseUrl &&
                (previous.shown || previous.job?.isActive == true)
            ) return
            clear(poster)
            val binding = PosterBinding(poster, mark, releaseUrl, direct, details, editions)
            poster.setTag(R.id.poster_binding, binding)
            poster.addOnAttachStateChangeListener(binding)
            if (poster.isAttachedToWindow) binding.start()
            if (!binding.shown) PosterMarkView.showLetter(poster, mark, title)
        }

        fun clear(poster: ImageView) {
            val binding = poster.getTag(R.id.poster_binding) as? PosterBinding
            if (binding != null) {
                poster.removeOnAttachStateChangeListener(binding)
                binding.job?.cancel()
                poster.setTag(R.id.poster_binding, null)
            }
            poster.setImageDrawable(null)
            poster.contentDescription = null
        }
    }
}
