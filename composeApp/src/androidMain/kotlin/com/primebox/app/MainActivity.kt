package com.primebox.app

import android.content.Intent
import android.content.res.Configuration
import com.primebox.app.features.audiosync.AudioSyncFallback
import com.primebox.app.features.autosync.AutoSyncPreferencesAndroid
import android.os.Bundle
import androidx.activity.compose.setContent

import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.primebox.app.core.auth.AuthStorage
import com.primebox.app.core.network.ServerConfigurationStorage
import com.primebox.app.core.diagnostics.SentryInitializer
import com.primebox.app.core.deeplink.handleAppUrl
import com.primebox.app.core.storage.PlatformLocalAccountDataCleaner
import com.primebox.app.core.sync.SyncClientIdentityStorage
import com.primebox.app.features.addons.AddonHttpClientProvider
import com.primebox.app.features.addons.AddonStorage
import com.primebox.app.features.collection.CollectionMobileSettingsStorage
import com.primebox.app.features.collection.CollectionStorage
import com.primebox.app.features.debrid.DebridSettingsStorage
import com.primebox.app.features.downloads.DownloadsLiveStatusPlatform
import com.primebox.app.features.downloads.DownloadsPlatformDownloader
import com.primebox.app.features.downloads.DownloadsStorage
import com.primebox.app.features.library.LibraryDisplaySettingsStorage
import com.primebox.app.features.membership.MemberAssetStorage
import com.primebox.app.features.calendar.CalendarStorage
import com.primebox.app.features.library.LibraryStorage
import com.primebox.app.features.details.MetaScreenSettingsStorage
import com.primebox.app.features.home.HomeCatalogSettingsStorage
import com.primebox.app.features.mdblist.MdbListSettingsStorage
import com.primebox.app.features.notifications.EpisodeReleaseNotificationPlatform
import com.primebox.app.features.notifications.EpisodeReleaseNotificationsStorage
import com.primebox.app.features.player.PlayerSettingsStorage
import com.primebox.app.features.player.PlayerTrackPreferenceStorage
import com.primebox.app.features.player.ExternalPlayerPlatform
import com.primebox.app.features.player.SubtitleFileCache
import com.primebox.app.features.player.PlayerPictureInPictureManager
import com.primebox.app.features.player.PipRemoteActionReceiver
import com.primebox.app.features.p2p.P2pSettingsStorage
import com.primebox.app.features.p2p.P2pStreamingEngine
import com.primebox.app.features.plugins.PluginStorage
import com.primebox.app.features.profiles.AvatarStorage
import com.primebox.app.features.profiles.ProfilePinCacheStorage
import com.primebox.app.features.profiles.ProfileStorage
import com.primebox.app.features.details.SeasonViewModeStorage
import com.primebox.app.features.search.DiscoverSelectionStorage
import com.primebox.app.features.search.SearchHistoryStorage
import com.primebox.app.features.settings.SentrySettingsStorage
import com.primebox.app.features.settings.AppIconOption
import com.primebox.app.features.settings.AppIconPlatform
import com.primebox.app.features.settings.ThemeSettingsStorage
import com.primebox.app.features.trakt.TraktAuthStorage
import com.primebox.app.features.trakt.TraktCommentsStorage
import com.primebox.app.features.trakt.TraktLibraryStorage
import com.primebox.app.features.trakt.TraktSyncStorage
import com.primebox.app.features.trakt.TraktSettingsStorage
import com.primebox.app.features.mdblist.PlatformMdbListAuthPersistence
import com.primebox.app.features.mdblist.PlatformMdbListSyncStorage
import com.primebox.app.features.servers.ServerStorage
import com.primebox.app.features.simkl.SimklAuthStorage
import com.primebox.app.features.simkl.SimklSyncStorage
import com.primebox.app.features.tmdb.TmdbSettingsStorage
import com.primebox.app.features.updater.AndroidAppUpdaterPlatform
import com.primebox.app.core.ui.CardDepthStyleStorage
import com.primebox.app.core.ui.PosterCardStyleStorage
import com.primebox.app.core.poster.CustomPosterUrlStorage
import com.primebox.app.features.usenet.UsenetPlatform
import com.primebox.app.features.watched.WatchedStorage
import com.primebox.app.features.streams.StreamLinkCacheStorage
import com.primebox.app.features.streams.StreamBadgeSettingsStorage
import com.primebox.app.features.streams.BingeGroupCacheStorage
import com.primebox.app.features.watchprogress.ContinueWatchingEnrichmentStorage
import com.primebox.app.features.watchprogress.ContinueWatchingPreferencesStorage
import com.primebox.app.features.watchprogress.ResumePromptStorage
import com.primebox.app.features.watchprogress.WatchProgressStorage

open class MainActivity : AppCompatActivity() {
    private var pipRemoteActionReceiver: PipRemoteActionReceiver? = null

    private fun applyEdgeToEdge() {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(scrim = android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(
                scrim = 0xFF020404.toInt(),
            ),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        applyEdgeToEdge()
        ThemeSettingsStorage.initialize(applicationContext)
        AppIconPlatform.initialize(applicationContext)
        SentrySettingsStorage.initialize(applicationContext)
        SentryInitializer.start(application)
        super.onCreate(savedInstanceState)
        AutoSyncPreferencesAndroid.initialize(applicationContext) // AutoSync hook
        AudioSyncFallback.initialize(applicationContext)
        window.setBackgroundDrawableResource(R.color.nuvio_background)
        pipRemoteActionReceiver = PipRemoteActionReceiver.register(this)
        SyncClientIdentityStorage.initialize(applicationContext)
        AddonHttpClientProvider.initialize(applicationContext)
        AddonStorage.initialize(applicationContext)
        AuthStorage.initialize(applicationContext)
        ServerConfigurationStorage.initialize(applicationContext)
        LibraryStorage.initialize(applicationContext)
        WatchedStorage.initialize(applicationContext)
        MetaScreenSettingsStorage.initialize(applicationContext)
        com.primebox.app.features.shuffle.EpisodeShuffleStorage.initialize(applicationContext)
        HomeCatalogSettingsStorage.initialize(applicationContext)
        PlayerSettingsStorage.initialize(applicationContext)
        PlayerTrackPreferenceStorage.initialize(applicationContext)
        P2pSettingsStorage.initialize(applicationContext)
        P2pStreamingEngine.initialize(applicationContext)
        UsenetPlatform.initialize(applicationContext)
        ExternalPlayerPlatform.initialize(applicationContext)
        SubtitleFileCache.initialize(applicationContext)
        ProfileStorage.initialize(applicationContext)
        AvatarStorage.initialize(applicationContext)
        ProfilePinCacheStorage.initialize(applicationContext)
        MemberAssetStorage.initialize(applicationContext)
        DiscoverSelectionStorage.initialize(applicationContext)
        SearchHistoryStorage.initialize(applicationContext)
        SeasonViewModeStorage.initialize(applicationContext)
        PosterCardStyleStorage.initialize(applicationContext)
        CustomPosterUrlStorage.initialize(applicationContext)
        CardDepthStyleStorage.initialize(applicationContext)
        DebridSettingsStorage.initialize(applicationContext)
        TmdbSettingsStorage.initialize(applicationContext)
        MdbListSettingsStorage.initialize(applicationContext)
        TraktAuthStorage.initialize(applicationContext)
        TraktCommentsStorage.initialize(applicationContext)
        TraktLibraryStorage.initialize(applicationContext)
        TraktSettingsStorage.initialize(applicationContext)
        TraktSyncStorage.initialize(applicationContext)
        PlatformMdbListAuthPersistence.initialize(applicationContext)
        ServerStorage.initialize(applicationContext)
        PlatformMdbListSyncStorage.initialize(applicationContext)
        SimklAuthStorage.initialize(applicationContext)
        SimklSyncStorage.initialize(applicationContext)
        LibraryDisplaySettingsStorage.initialize(applicationContext)
        ContinueWatchingPreferencesStorage.initialize(applicationContext)
        ResumePromptStorage.initialize(applicationContext)
        ContinueWatchingEnrichmentStorage.initialize(applicationContext)
        EpisodeReleaseNotificationsStorage.initialize(applicationContext)
        CalendarStorage.initialize(applicationContext)
        WatchProgressStorage.initialize(applicationContext)
        StreamLinkCacheStorage.initialize(applicationContext)
        StreamBadgeSettingsStorage.initialize(applicationContext)
        BingeGroupCacheStorage.initialize(applicationContext)
        PluginStorage.initialize(applicationContext)
        CollectionMobileSettingsStorage.initialize(applicationContext)
        CollectionStorage.initialize(applicationContext)
        DownloadsStorage.initialize(applicationContext)
        DownloadsPlatformDownloader.initialize(applicationContext)
        DownloadsLiveStatusPlatform.initialize(applicationContext)
        AndroidAppUpdaterPlatform.initialize(applicationContext)
        PlatformLocalAccountDataCleaner.initialize(applicationContext)
        EpisodeReleaseNotificationPlatform.initialize(applicationContext)
        EpisodeReleaseNotificationPlatform.bindActivity(this)
        handleIncomingAppIntent(intent)

        var loadingAnimation = false
        val launchIcon = AppIconOption.fromPlatformName(intent?.component?.className?.substringAfterLast('.'))
        splashScreen.setKeepOnScreenCondition { loadingAnimation }
        splashScreen.setOnExitAnimationListener {
            it.remove()
            applyEdgeToEdge()
        }
        setContent {
            CompositionLocalProvider(
                LocalLaunchAnimationLoading provides { loadingAnimation = it },
                LocalLaunchIcon provides launchIcon,
            ) {
                App()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingAppIntent(intent)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        PlayerPictureInPictureManager.onUserLeaveHint(this)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PlayerPictureInPictureManager.onPictureInPictureModeChanged(this, isInPictureInPictureMode)
    }

    override fun onDestroy() {
        EpisodeReleaseNotificationPlatform.unbindActivity(this)
        val receiver = pipRemoteActionReceiver
        if (receiver != null) {
            runCatching { unregisterReceiver(receiver) }
            pipRemoteActionReceiver = null
        }
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        if (EpisodeReleaseNotificationPlatform.handlePermissionRequestResult(requestCode, grantResults)) {
            return
        }
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    private fun handleIncomingAppIntent(intent: Intent?) {
        val appUrl = (intent?.dataString ?: intent?.getStringExtra(LinkActivity.EXTRA_LINK))?.trim().orEmpty()
        if (appUrl.isBlank()) return
        handleAppUrl(appUrl)
    }
}
