package io.github.jwillhub.gallery

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Size
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.Options

/** A small picture for the grid. Android keeps these ready, so the grid scrolls fast. */
data class Thumb(val uri: Uri, val px: Int = 384)

class ThumbFetcher(private val data: Thumb, private val options: Options) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val bmp = options.context.contentResolver.loadThumbnail(data.uri, Size(data.px, data.px), null)
        return DrawableResult(
            drawable = BitmapDrawable(options.context.resources, bmp),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher = ThumbFetcher(data, options)
    }
}

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:${data.px}:${data.uri}"
}

object Thumbs {
    @Volatile private var loader: ImageLoader? = null

    fun get(ctx: Context): ImageLoader = loader ?: synchronized(this) {
        loader ?: ImageLoader.Builder(ctx.applicationContext)
            .components {
                add(ThumbFetcher.Factory())
                add(ThumbKeyer())
            }
            .memoryCache { MemoryCache.Builder(ctx.applicationContext).maxSizePercent(0.3).build() }
            .crossfade(false)
            .build()
            .also { loader = it }
    }
}
