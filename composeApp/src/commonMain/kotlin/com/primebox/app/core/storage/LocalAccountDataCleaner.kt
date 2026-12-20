package com.primebox.app.core.storage

import com.primebox.app.core.build.AppFeaturePolicy
import com.primebox.app.core.sync.SyncManager
import com.primebox.app.core.sync.ProfileSettingsSync
import com.primebox.app.core.tracking.ensureTrackingProvidersRegistered
import com.primebox.app.features.addons.AddonRepository
import com.primebox.app.features.catalog.CatalogRepository
import com.primebox.app.features.collection.CollectionMobileSettingsRepository
import com.primebox.app.features.collection.CollectionRepository
import com.primebox.app.features.details.MetaDetailsRepository
import com.primebox.app.features.details.MetaScreenSettingsRepository
import com.primebox.app.features.home.HomeCatalogSettingsRepository
import com.primebox.app.features.home.HomeRepository
import com.primebox.app.features.calendar.CalendarRepository
import com.primebox.app.features.library.LibraryRepository
import com.primebox.app.features.membership.MemberAccessRepository
import com.primebox.app.features.library.LibraryDisplaySettingsRepository
import com.primebox.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.primebox.app.features.player.PlayerLaunchStore
import com.primebox.app.features.player.PlayerSettingsRepository
import com.primebox.app.features.p2p.P2pSettingsRepository
import com.primebox.app.features.plugins.PluginRepository
import com.primebox.app.features.player.SubtitleRepository
import com.primebox.app.features.profiles.ProfileRepository
import com.primebox.app.features.profiles.MAX_PROFILES
import com.primebox.app.features.search.SearchRepository
import com.primebox.app.features.servers.ServerRepository
import com.primebox.app.features.settings.ThemeSettingsRepository
import com.primebox.app.features.streams.StreamContextStore
import com.primebox.app.features.streams.StreamBadgeSettingsRepository
import com.primebox.app.features.streams.StreamLaunchStore
import com.primebox.app.features.streams.StreamsRepository
import com.primebox.app.features.tracking.TrackingProviderRegistry
import com.primebox.app.features.tracking.TrackingSettingsRepository
import com.primebox.app.core.ui.CardDepthStyleRepository
import com.primebox.app.core.ui.PosterCardStyleRepository
import com.primebox.app.features.usenet.UsenetRepository
import com.primebox.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.primebox.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.primebox.app.features.watchprogress.WatchProgressRepository
import com.primebox.app.features.watchprogress.WatchProgressSourceCoordinator
import com.primebox.app.features.watched.WatchedRepository

internal object LocalAccountDataCleaner {
    fun wipe() {
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.removeStoredProfiles(1..MAX_PROFILES)
        SyncManager.cancelAccountSync()
        WatchProgressSourceCoordinator.clearLocalState()
        ProfileSettingsSync.clearAccountState()
        ContinueWatchingEnrichmentCache.clearLocalState()
        WatchProgressRepository.clearLocalState()
        WatchedRepository.clearLocalState()
        LibraryRepository.runAccountStorageWipe {
            wipePlatformStorage()
        }

        ProfileRepository.clearInMemory()
        MemberAccessRepository.clearLocalState()
        AddonRepository.clearLocalState()
        ServerRepository.clearLocalState()
        if (AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.clearLocalState()
        }
        HomeRepository.clear()
        HomeCatalogSettingsRepository.clearLocalState()
        MetaScreenSettingsRepository.clearLocalState()
        com.primebox.app.features.shuffle.EpisodeShuffleRepository.clearLocalState()
        LibraryRepository.clearLocalState()
        LibraryDisplaySettingsRepository.clearLocalState()
        ContinueWatchingPreferencesRepository.clearLocalState()
        EpisodeReleaseNotificationsRepository.clearLocalState()
        CalendarRepository.clearLocalState()
        CollectionMobileSettingsRepository.clearLocalState()
        CollectionRepository.clearLocalState()
        ThemeSettingsRepository.clearLocalState()
        PosterCardStyleRepository.clearLocalState()
        CardDepthStyleRepository.clearLocalState()
        TrackingProviderRegistry.clearLocalState()
        TrackingSettingsRepository.clearLocalState()
        PlayerSettingsRepository.clearLocalState()
        StreamBadgeSettingsRepository.clearLocalState()
        P2pSettingsRepository.clearLocalState()
        UsenetRepository.clearLocalState()
        CatalogRepository.clear()
        StreamsRepository.clear()
        MetaDetailsRepository.clear()
        SearchRepository.reset()
        SubtitleRepository.clear()
        PlayerLaunchStore.clear()
        StreamLaunchStore.clear()
        StreamContextStore.clear()
    }

    internal fun wipePlatformStorage(wipeStorage: () -> Unit = PlatformLocalAccountDataCleaner::wipe) {
        try {
            wipeStorage()
        } finally {
            ContinueWatchingEnrichmentCache.clearLocalState()
        }
    }
}

internal expect object PlatformLocalAccountDataCleaner {
    fun wipe()
}
