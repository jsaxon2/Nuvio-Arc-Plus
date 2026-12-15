package com.nuvio.tv.core.tmdb

import android.util.Log
import android.util.LruCache
import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.TmdbApi
import com.nuvio.tv.data.remote.api.TvMazeApi
import com.nuvio.tv.domain.model.Video
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fork: backup pictures for episodes without a still. TMDB misses some, and the add-on's picture (Cinemeta's metahub
 * link) is often a link with nothing behind it. TVmaze's still comes first, then one of the show's textless TMDB
 * backdrops, spread so neighbouring episodes get different ones. Only the seasons with gaps are read, once per show.
 */
@Singleton
class EpisodeArtFallbacks @Inject constructor(
    private val tvMazeApi: TvMazeApi,
    private val tmdbApi: TmdbApi,
) {
    private val tvMazeShows = LruCache<String, Int>(64)
    private val tvMazeSeasons = LruCache<String, Map<Int, String>>(128)
    private val backdrops = LruCache<Int, List<String>>(64)

    /** Video id to its backup pictures, for the episodes that may need them; [withScenes]: show backdrops last. */
    suspend fun forEpisodes(
        imdbId: String?, tmdbId: Int?, videos: List<Video>, withScenes: Boolean = true,
    ): Map<String, List<String>> {
        val wanted = videos.filter { it.season != null && it.episode != null && mayNeedBackup(it.thumbnail) }
        if (wanted.isEmpty()) return emptyMap()
        val stills = tvMazeStills(imdbId, wanted.mapNotNull { it.season }.toSet())
        val art = tmdbId?.takeIf { withScenes }?.let { showBackdrops(it) }.orEmpty()
        val out = HashMap<String, List<String>>()
        for (v in wanted) {
            val s = v.season ?: continue
            val e = v.episode ?: continue
            val list = listOfNotNull(stills["$s:$e"], pickBackdrop(art, s, e))
            if (list.isNotEmpty()) out[v.id] = list
        }
        Log.i(TAG, "episode art: ${wanted.size} episodes may need a backup, TVmaze ${stills.size} stills, " +
            "${art.size} backdrops, $imdbId")
        return out
    }

    private suspend fun tvMazeStills(imdbId: String?, seasons: Set<Int>): Map<String, String> {
        val imdb = imdbId?.takeIf { it.startsWith("tt") } ?: return emptyMap()
        val showId = tvMazeShows.get(imdb) ?: guarded { tvMazeApi.lookupByImdb(imdb).body()?.id }
            ?.also { tvMazeShows.put(imdb, it) } ?: return emptyMap()
        val seasonIds = guarded { tvMazeApi.getSeasons(showId).body() }.orEmpty()
            .mapNotNull { s -> s.number?.let { it to s.id } }.toMap()
        val out = HashMap<String, String>()
        for (season in seasons) {
            val key = "$showId:$season"
            val known = tvMazeSeasons.get(key) ?: run {
                val seasonId = seasonIds[season] ?: return@run null
                val episodes = guarded { tvMazeApi.getSeasonEpisodes(seasonId).body() } ?: return@run null
                episodes.mapNotNull { ep ->
                    val n = ep.number ?: return@mapNotNull null
                    val url = (ep.image?.original ?: ep.image?.medium)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    n to url.replace("http://", "https://")
                }.toMap().also { tvMazeSeasons.put(key, it) }
            } ?: continue
            known.forEach { (n, url) -> out["$season:$n"] = url }
        }
        return out
    }

    private suspend fun showBackdrops(tmdbId: Int): List<String> {
        backdrops.get(tmdbId)?.let { return it }
        // Textless ones first: a backdrop with the title on it looks odd on an episode card.
        val textless = guarded { tmdbApi.getTvImages(tmdbId, BuildConfig.TMDB_API_KEY, "null").body()?.backdrops }.orEmpty()
        val images = textless.ifEmpty {
            guarded { tmdbApi.getTvImages(tmdbId, BuildConfig.TMDB_API_KEY, "en,null").body()?.backdrops }.orEmpty()
        }
        val urls = images.mapNotNull { it.filePath?.takeIf(String::isNotBlank) }
            .map { "https://image.tmdb.org/t/p/$BACKDROP_SIZE$it" }.distinct().take(MAX_BACKDROPS)
        backdrops.put(tmdbId, urls)
        return urls
    }

    private suspend fun <T> guarded(block: suspend () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        private const val TAG = "EpisodeArt"
        private const val BACKDROP_SIZE = "w1280"
        private const val MAX_BACKDROPS = 30
        /** Cinemeta's episode pictures: listed for every episode, but missing behind the link for many. */
        private const val METAHUB_HOST = "episodes.metahub.space"

        /** No still, or one from a host known to list stills it does not have. */
        fun mayNeedBackup(thumbnail: String?): Boolean =
            thumbnail.isNullOrBlank() || thumbnail.contains(METAHUB_HOST)

        /** One of [art] for the episode, neighbours apart. */
        fun pickBackdrop(art: List<String>, season: Int, episode: Int): String? {
            if (art.isEmpty()) return null
            val i = Math.floorMod(season * 7 + episode * 3, art.size)
            return art[i]
        }
    }
}
