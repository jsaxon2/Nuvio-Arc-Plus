package com.nuvio.tv.ui.screens.player

import android.util.Log
import com.nuvio.tv.core.tmdb.EpisodeArtFallbacks
import com.nuvio.tv.domain.model.Video
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface EpisodeArtEntryPoint {
    fun episodeArtFallbacks(): EpisodeArtFallbacks
}

/** Fork: backup pictures (TVmaze, then a scene from the show) for episodes without one, by video id. */
@Volatile internal var playerEpisodeArt: Map<String, List<String>> = emptyMap()
@Volatile private var playerEpisodeArtShow: String? = null

internal fun List<Video>.withEpisodeArt(art: Map<String, List<String>>): List<Video> =
    if (art.isEmpty()) this else map { v -> art[v.id]?.takeIf { v.thumbnailFallbacks != it }?.let { v.copy(thumbnailFallbacks = it) } ?: v }

internal fun NextEpisodeInfo.withEpisodeArt(art: Map<String, List<String>>): NextEpisodeInfo =
    art[videoId]?.takeIf { it != thumbnailFallbacks }?.let { copy(thumbnailFallbacks = it) } ?: this

/**
 * Fork: the show page's episode picture backups for the player too - its episode panel and the Next up card had
 * blank tiles where the show page showed TVmaze's picture or a scene.
 */
internal fun PlayerRuntimeController.fillEpisodeArt() {
    val type = contentType ?: return
    val id = contentId
    if (type !in listOf("series", "tv") || id.isNullOrBlank()) return
    val videos = metaVideos.ifEmpty { _uiState.value.episodesAll }
    if (videos.isEmpty()) return
    if (playerEpisodeArtShow != id) {
        playerEpisodeArtShow = id
        playerEpisodeArt = emptyMap()
    }
    scope.launch {
        val art = try {
            withContext(Dispatchers.IO) {
                val withScenes = layoutPreferenceDataStore.episodeArtBackups.first()
                val tmdbId = runCatching { tmdbService.ensureTmdbId(id, type) }.getOrNull()?.toIntOrNull()
                EntryPointAccessors.fromApplication(context.applicationContext, EpisodeArtEntryPoint::class.java)
                    .episodeArtFallbacks()
                    .forEpisodes(id.takeIf { it.startsWith("tt") }, tmdbId, videos, withScenes)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(PlayerRuntimeController.TAG, "episode art backups failed: ${e.message}")
            emptyMap()
        }
        if (art.isEmpty() || playerEpisodeArtShow != id) return@launch
        playerEpisodeArt = playerEpisodeArt + art
        val all = playerEpisodeArt
        metaVideos = metaVideos.withEpisodeArt(all)
        _uiState.update { s ->
            val next = s.nextEpisode?.withEpisodeArt(all)
            s.copy(
                episodesAll = s.episodesAll.withEpisodeArt(all),
                episodes = s.episodes.withEpisodeArt(all),
                nextEpisode = next,
                postPlayMode = s.postPlayMode?.let { m -> m.copyWithNextEpisode(m.nextEpisode.withEpisodeArt(all)) },
            )
        }
    }
}
