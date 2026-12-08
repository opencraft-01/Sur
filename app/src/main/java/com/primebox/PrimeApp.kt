package com.primebox

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lagradost.cloudstream3.CloudStreamApp
import com.primebox.data.Downloader
import com.primebox.data.Store
import com.primebox.ext.ExtensionManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Application class. It is also Coil's image-loader factory, so every poster in the
 * Compose UI goes through one loader with a browser User-Agent (many CDNs reject
 * the default one), a bounded memory cache and a 64 MB disk cache.
 */
class PrimeApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        com.primebox.data.DevLog.attach(this)
        com.primebox.data.DevLog.installCrashHandler()
        com.primebox.data.DevLog.replayCrash()
        com.primebox.data.DevLog.log("APP", "PrimeBox ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) starting")
        com.primebox.data.DevLog.log(
            "APP",
            "device ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}), " +
                "heap ${Runtime.getRuntime().maxMemory() / 1048576} MB, free storage ${runCatching { filesDir.usableSpace / 1048576 }.getOrDefault(-1)} MB"
        )
        CloudStreamApp.init(this)
        CloudStreamApp.appContext = this

        // The CS3 library needs a host Context for its WebView based resolvers
        // (Cloudflare / DDoS-Guard). Without it many providers return no links.
        runCatching { com.lagradost.api.setContext(this) }

        AppCompatDelegate.setDefaultNightMode(
            when (Store.themeMode) {
                1 -> AppCompatDelegate.MODE_NIGHT_NO
                2 -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )

        Downloader.init(this)

        // log every HTTP request the extensions make (host + path only, never the query string)
        runCatching { installNetworkLog() }

        runCatching { com.primebox.data.Updater.restorePending(this) }
        runCatching { Store.ensureDefaultRepos(ExtensionManager.PRESETS.map { it.url }) }
        Thread {
            runCatching { ExtensionManager.loadAll(this) }
            if (!Store.preinstalledV2) {
                val installed = runCatching {
                    kotlinx.coroutines.runBlocking { ExtensionManager.preinstallHindi(this@PrimeApp) }
                }.getOrDefault(0)
                Store.preinstalledV2 = true
                if (installed > 0) runCatching { ExtensionManager.loadAll(this) }
            }
            // like CloudStream: refresh every installed extension as soon as the app opens
            val saving = com.primebox.data.Net.shouldSaveData(this@PrimeApp)
            if (saving) com.primebox.data.DevLog.log("DATA", "data saver: extension updates skipped on mobile data")
            val updated = if (saving) null else runCatching {
                kotlinx.coroutines.runBlocking { ExtensionManager.updateAll(this@PrimeApp) }
            }.getOrNull()
            if (updated != null) {
                com.primebox.data.DevLog.log("EXT", "startup update: " + updated.toString())
                runCatching { ExtensionManager.loadAll(this) }
            }
        }.start()
    }

    override fun newImageLoader(): ImageLoader {
        val client = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor { chain ->
                var request = chain.request().newBuilder().header("User-Agent", IMAGE_UA).build()
                // data saver on mobile data: ask TMDB for a small poster instead of the original
                if (request.url.host == "image.tmdb.org") {
                    // data saver: a small poster; otherwise always the full-resolution original (4K sharp
                    // artwork everywhere; Coil still decodes it down to the size of the view)
                    val saving = com.primebox.data.Net.shouldSaveData(this@PrimeApp)
                    val target = request.url.encodedPath.replace(
                        Regex("/(original|w\\d+|h\\d+)/"), if (saving) "/w342/" else "/original/"
                    )
                    if (target != request.url.encodedPath) {
                        request = request.newBuilder().url(request.url.newBuilder().encodedPath(target).build()).build()
                    }
                }
                chain.proceed(request)
            }
            .build()

        return ImageLoader.Builder(this)
            .okHttpClient(client)
            .crossfade(true)
            // data saver on mobile data: decode posters at half size (smaller memory, lighter redraws)
            .components {
                add(coil.intercept.Interceptor { chain ->
                    val size = chain.size
                    val w = size.width
                    val h = size.height
                    if (w is coil.size.Dimension.Pixels && h is coil.size.Dimension.Pixels && com.primebox.data.Net.shouldSaveData(this@PrimeApp)) {
                        chain.withSize(coil.size.Size(maxOf(1, w.px / 2), maxOf(1, h.px / 2))).proceed(chain.request)
                    } else {
                        chain.proceed(chain.request)
                    }
                })
            }
            // posters rarely send useful cache headers; cache them regardless
            .respectCacheHeaders(false)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.12).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("poster_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .build()
    }

    private companion object {
        const val IMAGE_UA =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    }

    private fun installNetworkLog() {
        val logger = okhttp3.Interceptor { chain ->
            val req = chain.request()
            val where = "${req.method} ${req.url.host}${req.url.encodedPath.take(80)}"
            val t0 = System.currentTimeMillis()
            try {
                val res = chain.proceed(req)
                com.primebox.data.DevLog.log("NET", "${res.code} $where  ${System.currentTimeMillis() - t0} ms")
                res
            } catch (e: Exception) {
                com.primebox.data.DevLog.log("NET", "FAIL $where  ${e.javaClass.simpleName}: ${e.message}  ${System.currentTimeMillis() - t0} ms")
                throw e
            }
        }
        com.lagradost.cloudstream3.app.baseClient = com.lagradost.cloudstream3.app.baseClient.newBuilder().addInterceptor(logger).build()
        runCatching {
            com.lagradost.cloudstream3.insecureApp.baseClient = com.lagradost.cloudstream3.insecureApp.baseClient.newBuilder().addInterceptor(logger).build()
        }
    }
}
