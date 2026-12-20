package com.primebox.app.features.streams

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.primebox.app.core.build.AppFeaturePolicy
import com.primebox.app.features.addons.AddonManifest
import com.primebox.app.features.addons.AddonRepository
import com.primebox.app.features.addons.ManagedAddon
import com.primebox.app.features.addons.supportsResource
import com.primebox.app.features.details.MetaDetailsRepository
import com.primebox.app.features.downloads.DownloadsRepository
import com.primebox.app.features.plugins.PluginRepository
import com.primebox.app.features.plugins.PluginsUiState
import com.primebox.app.features.servers.ServerRepository
import com.primebox.app.features.servers.ServerStreams
import com.primebox.app.features.usenet.UsenetRepository
import com.primebox.app.features.usenet.UsenetStreamSource

internal fun AddonManifest.supportsStream(type: String, videoId: String): Boolean =
    supportsResource("stream", type, videoId)

internal fun hasCompatiblePlaybackSource(
    addons: List<ManagedAddon>,
    plugins: PluginsUiState,
    type: String,
    videoId: String,
): Boolean = addons.any { it.enabled && it.manifest?.supportsStream(type, videoId) == true } ||
    (plugins.pluginsEnabled && plugins.scrapers.any { it.enabled && it.supportsType(type) })

internal class PlaybackAvailability(
    private val addons: List<ManagedAddon>,
    private val plugins: PluginsUiState,
) {
    fun canStream(type: String, videoId: String): Boolean =
        hasCompatiblePlaybackSource(addons, plugins, type, videoId) ||
            MetaDetailsRepository.findEmbeddedStreams(videoId).isNotEmpty() ||
            ServerStreams.canServe(type, videoId) ||
            // Built-in sources are searched on play, so a title can play even with no addon installed.
            UsenetStreamSource.create(type, videoId, season = null, episode = null) != null

    fun canPlay(
        type: String,
        videoId: String,
        parentMetaId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): Boolean = canStream(type, videoId) || DownloadsRepository.findPlayableDownload(
        parentMetaId = parentMetaId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        videoId = videoId,
    ) != null

    companion object {
        fun current(): PlaybackAvailability = PlaybackAvailability(
            addons = AddonRepository.uiState.value.addons,
            plugins = if (AppFeaturePolicy.pluginsEnabled) {
                PluginRepository.uiState.value
            } else {
                PluginsUiState(pluginsEnabled = false)
            },
        )
    }
}

@Composable
internal fun rememberPlaybackAvailability(): PlaybackAvailability {
    val addons by remember {
        AddonRepository.initialize()
        AddonRepository.uiState
    }.collectAsStateWithLifecycle()
    val plugins = if (AppFeaturePolicy.pluginsEnabled) {
        val state by remember {
            PluginRepository.initialize()
            PluginRepository.uiState
        }.collectAsStateWithLifecycle()
        state
    } else {
        PluginsUiState(pluginsEnabled = false)
    }
    val downloads by remember {
        DownloadsRepository.ensureLoaded()
        DownloadsRepository.uiState
    }.collectAsStateWithLifecycle()
    val servers by remember {
        ServerRepository.ensureLoaded()
        ServerRepository.uiState
    }.collectAsStateWithLifecycle()
    val usenet by remember {
        UsenetRepository.ensureLoaded()
        UsenetRepository.uiState
    }.collectAsStateWithLifecycle()
    return remember(addons, plugins, downloads, servers.revision, usenet.sources.ready) {
        PlaybackAvailability(addons.addons, plugins)
    }
}
