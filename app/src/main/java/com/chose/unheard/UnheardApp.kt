package com.chose.unheard

import android.app.Application
import android.graphics.Bitmap
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import com.chose.unheard.playback.V8JsChallengeEvaluator

/**
 * Configures bounded memory (15% heap) and disk (48 MB) image caches so modest devices
 * (e.g. Moto G04s / Unisoc T606) stay snappy at 60fps without GC pressure.
 */
class UnheardApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        V8JsChallengeEvaluator.install(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.15)
                    .build()
            }
            .diskCachePolicy(CachePolicy.ENABLED)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("unheard_artwork_cache"))
                    .maxSizeBytes(48L * 1024L * 1024L)
                    .build()
            }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(220)
            .respectCacheHeaders(false)
            .build()
    }
}
