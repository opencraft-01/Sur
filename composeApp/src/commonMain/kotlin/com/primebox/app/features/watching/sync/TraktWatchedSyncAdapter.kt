package com.primebox.app.features.watching.sync

import com.primebox.app.features.profiles.ProfileRepository
import com.primebox.app.features.tracking.TrackingProviderId
import com.primebox.app.features.tracking.TrackingRefreshIntent
import com.primebox.app.features.tracking.TrackingWatchedProvider
import com.primebox.app.features.trakt.EpisodeMappingEntry
import com.primebox.app.features.trakt.TraktHistoryService
import com.primebox.app.features.trakt.TraktSnapshotProjection
import com.primebox.app.features.trakt.TraktSyncRepository
import com.primebox.app.features.trakt.TraktWatchedEpisodeMappings
import com.primebox.app.features.watched.WatchedItem
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

object TraktWatchedSyncAdapter : TrackingWatchedProvider {
    override val providerId: TrackingProviderId = TrackingProviderId.TRAKT

    override suspend fun pull(
        profileId: Int,
        pageSize: Int,
    ): List<WatchedItem> {
        if (profileId != ProfileRepository.activeProfileId) return emptyList()
        TraktSyncRepository.refresh(TrackingRefreshIntent.AUTOMATIC)
        val state = TraktSyncRepository.state.value
        if (!state.snapshot.isInitialized && state.errorMessage != null) error(state.errorMessage)
        return watched(TraktSyncRepository.projection.value, TraktWatchedEpisodeMappings.remapped.value).items
    }

    override suspend fun pullExtraWatchedKeys(profileId: Int): Set<String> =
        if (profileId == ProfileRepository.activeProfileId) {
            TraktSyncRepository.awaitLoaded()
            watched(TraktSyncRepository.projection.value, TraktWatchedEpisodeMappings.remapped.value).extraWatchedKeys
        } else {
            emptySet()
        }

    override fun observeExtraWatchedKeys(profileId: Int): Flow<Set<String>> =
        combine(TraktSyncRepository.projection, TraktWatchedEpisodeMappings.remapped) { projection, mappings ->
            if (profileId == ProfileRepository.activeProfileId) watched(projection, mappings).extraWatchedKeys else emptySet()
        }.distinctUntilChanged()

    @Volatile
    private var lastWatched: Triple<TraktSnapshotProjection, Map<String, Map<Pair<Int, Int>, EpisodeMappingEntry>>, TraktWatchedProjection>? = null

    private fun watched(
        projection: TraktSnapshotProjection,
        mappings: Map<String, Map<Pair<Int, Int>, EpisodeMappingEntry>>,
    ): TraktWatchedProjection {
        lastWatched?.let { (cachedProjection, cachedMappings, value) ->
            if (cachedProjection === projection && cachedMappings === mappings) return value
        }
        return projection.watchedInAddonNumbering(mappings).also { lastWatched = Triple(projection, mappings, it) }
    }

    override suspend fun push(
        profileId: Int,
        items: Collection<WatchedItem>,
    ) {
        if (items.isEmpty() || profileId != ProfileRepository.activeProfileId) return
        TraktHistoryService.addToHistory(items.filter(WatchedItem::shouldSyncToTraktHistory))
    }

    override suspend fun delete(
        profileId: Int,
        items: Collection<WatchedItem>,
    ) {
        if (items.isEmpty() || profileId != ProfileRepository.activeProfileId) return
        TraktHistoryService.removeFromHistory(items.filter(WatchedItem::shouldSyncToTraktHistory))
    }
}

internal fun WatchedItem.shouldSyncToTraktHistory(): Boolean {
    val normalizedType = type.trim().lowercase()
    return normalizedType == "movie" ||
        normalizedType == "film" ||
        (season != null && episode != null)
}
