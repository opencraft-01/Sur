package com.primebox.app.core.tracking

import com.primebox.app.features.simkl.SimklAuthRepository
import com.primebox.app.features.simkl.SimklMutationRepository
import com.primebox.app.features.simkl.SimklLibraryRepository
import com.primebox.app.features.simkl.SimklProgressRepository
import com.primebox.app.features.simkl.SimklRatings
import com.primebox.app.features.simkl.SimklTrackingLibraryProvider
import com.primebox.app.features.simkl.SimklTrackingProgressProvider
import com.primebox.app.features.simkl.SimklWatchedSyncAdapter
import com.primebox.app.features.simkl.SimklSyncRepository
import com.primebox.app.features.tracking.TrackingProviderRegistry
import com.primebox.app.features.mdblist.MdbListTracker
import com.primebox.app.features.trakt.TraktAuthRepository
import com.primebox.app.features.trakt.TraktLibraryRepository
import com.primebox.app.features.trakt.TraktRatings
import com.primebox.app.features.trakt.TraktScrobbleRepository
import com.primebox.app.features.trakt.TraktSyncRepository
import com.primebox.app.features.trakt.TraktTrackingLibraryProvider
import com.primebox.app.features.trakt.TraktTrackingProgressProvider
import com.primebox.app.features.watching.sync.TraktWatchedSyncAdapter

fun ensureTrackingProvidersRegistered() {
    MdbListTracker.register()
    TraktAuthRepository.descriptor
    TraktScrobbleRepository.ensureRegistered()
    TraktSyncRepository.state
    TraktLibraryRepository.uiState
    SimklAuthRepository.descriptor
    SimklSyncRepository.state
    SimklLibraryRepository.uiState
    SimklProgressRepository.uiState
    SimklMutationRepository.ensureRegistered()
    TrackingProviderRegistry.registerLibraryProvider(TraktTrackingLibraryProvider)
    TrackingProviderRegistry.registerLibraryProvider(SimklTrackingLibraryProvider)
    TrackingProviderRegistry.registerWatchedProvider(TraktWatchedSyncAdapter)
    TrackingProviderRegistry.registerWatchedProvider(SimklWatchedSyncAdapter)
    TrackingProviderRegistry.registerProgressProvider(TraktTrackingProgressProvider)
    TrackingProviderRegistry.registerProgressProvider(SimklTrackingProgressProvider)
    TrackingProviderRegistry.registerRatingProvider(TraktRatings)
    TrackingProviderRegistry.registerRatingProvider(SimklRatings)
}
