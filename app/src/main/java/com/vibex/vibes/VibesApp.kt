package com.vibex.vibes

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.vibex.vibes.data.db.VibesDatabase
import com.vibex.vibes.data.imdb.ImdbRatingRepository
import com.vibex.vibes.data.jacred.JacRedClient
import com.vibex.vibes.data.net.SmartDoHDns
import com.vibex.vibes.data.net.TmdbImageFallbackInterceptor
import com.vibex.vibes.data.settings.SettingsRepository
import com.vibex.vibes.data.skip.SkipIntroClient
import com.vibex.vibes.data.tmdb.TmdbClient
import com.vibex.vibes.data.update.AppUpdateManager
import com.vibex.vibes.domain.autoplay.AutoplayOrchestrator
import com.vibex.vibes.domain.autoplay.PlaybackSession
import com.vibex.vibes.torrserver.TorrServerClient
import com.vibex.vibes.torrserver.TorrServerManager
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class VibesApp : Application(), ImageLoaderFactory {

    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var database: VibesDatabase
        private set
    lateinit var torrServerClient: TorrServerClient
        private set
    lateinit var torrServerManager: TorrServerManager
        private set
    lateinit var sharedHttpClient: OkHttpClient
        private set
    lateinit var tmdbClient: TmdbClient
        private set
    lateinit var imdbRatingRepository: ImdbRatingRepository
        private set
    lateinit var skipIntroClient: SkipIntroClient
        private set
    lateinit var jacRedClient: JacRedClient
        private set
    lateinit var autoplayOrchestrator: AutoplayOrchestrator
        private set
    lateinit var appUpdateManager: AppUpdateManager
        private set

    // Active playback session passed safely from Details/Home -> Player without Intent parcel size limits
    @Volatile
    var activePlaybackSession: PlaybackSession? = null

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        database = VibesDatabase.get(this)
        sharedHttpClient = OkHttpClient.Builder()
            .dns(SmartDoHDns())
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        torrServerClient = TorrServerClient(baseHttpClient = sharedHttpClient)
        torrServerManager = TorrServerManager(this, settingsRepository, torrServerClient)
        tmdbClient = TmdbClient(settingsRepository, sharedHttpClient)
        imdbRatingRepository = ImdbRatingRepository(this, tmdbClient, sharedHttpClient)
        imdbRatingRepository.startSync()
        skipIntroClient = SkipIntroClient(sharedHttpClient)
        jacRedClient = JacRedClient(settingsRepository, sharedHttpClient)
        autoplayOrchestrator = AutoplayOrchestrator(
            jacRedClient = jacRedClient,
            torrServerManager = torrServerManager,
            torrServerClient = torrServerClient,
            tmdbClient = tmdbClient,
            historyDao = database.watchHistoryDao(),
            episodeProgressDao = database.episodeProgressDao(),
            settingsRepository = settingsRepository
        )
        appUpdateManager = AppUpdateManager(this, settingsRepository, sharedHttpClient)
        appUpdateManager.scheduleDailyCheck()

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                torrServerManager.onAppForegrounded()
            }

            override fun onStop(owner: LifecycleOwner) {
                imdbRatingRepository.flushPendingWrites()
                torrServerManager.onAppBackgrounded()
            }
        })
    }

    override fun newImageLoader(): ImageLoader {
        val imageHttpClient = sharedHttpClient.newBuilder()
            .dispatcher(okhttp3.Dispatcher().apply {
                maxRequests = 12
                maxRequestsPerHost = 4
            })
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(TmdbImageFallbackInterceptor())
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(imageHttpClient)
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.10)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
