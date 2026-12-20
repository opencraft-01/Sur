package com.primebox.app.features.mdblist

import com.primebox.app.features.details.MetaExternalRating
import com.primebox.app.features.mdblist.MdbListMetadataService.PROVIDER_AUDIENCE
import com.primebox.app.features.mdblist.MdbListMetadataService.PROVIDER_TOMATOES

internal enum class RottenTomatoesStatus {
    FRESH,
    ROTTEN,
    CERTIFIED_FRESH,
    HOT,
    STALE,
    VERIFIED_HOT,
}

internal val MetaExternalRating.rottenTomatoesStatus: RottenTomatoesStatus?
    get() = when (source) {
        PROVIDER_TOMATOES -> when {
            isCertified && value >= 70 -> RottenTomatoesStatus.CERTIFIED_FRESH
            value >= 60 -> RottenTomatoesStatus.FRESH
            else -> RottenTomatoesStatus.ROTTEN
        }
        PROVIDER_AUDIENCE -> when {
            isCertified && value >= 80 -> RottenTomatoesStatus.VERIFIED_HOT
            value >= 60 -> RottenTomatoesStatus.HOT
            else -> RottenTomatoesStatus.STALE
        }
        else -> null
    }
