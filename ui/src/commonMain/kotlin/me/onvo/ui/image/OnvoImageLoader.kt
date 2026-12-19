package me.onvo.ui.image

import androidx.compose.runtime.Composable
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.compose.setSingletonImageLoaderFactory
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import okio.Path.Companion.toPath

/**
 * Registers the app-wide singleton Coil 3 [ImageLoader] matching iOS `CachedAsyncImage` budgets:
 * - **64 MB** in-memory decoded image cache
 * - **256 MB** on-disk cache rooted at [imageCacheDirPath]
 * - crossfade enabled for smooth appearance
 *
 * Call once at the composition root (`composeApp` `App`) before any image composes.
 */
@Composable
fun ConfigureOnvoImageLoader() {
    setSingletonImageLoaderFactory { context ->
        val builder =
            ImageLoader
                .Builder(context)
                .crossfade(true)
                .memoryCache {
                    MemoryCache
                        .Builder()
                        .maxSizeBytes(MEMORY_CACHE_BYTES)
                        .build()
                }
        imageCacheDirPath(context)?.let { dir ->
            builder.diskCache {
                DiskCache
                    .Builder()
                    .directory(dir.toPath())
                    .maxSizeBytes(DISK_CACHE_BYTES)
                    .build()
            }
        }
        builder.build()
    }
}

internal const val MEMORY_CACHE_BYTES = 64L * 1024 * 1024
internal const val DISK_CACHE_BYTES = 256L * 1024 * 1024

/** Absolute path of the platform image-disk-cache directory (null -> skip disk caching). */
expect fun imageCacheDirPath(context: PlatformContext): String?
