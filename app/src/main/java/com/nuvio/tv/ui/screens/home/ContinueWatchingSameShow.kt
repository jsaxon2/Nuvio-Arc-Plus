package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch

/**
 * Fork: one series saved under both its IMDb id (tt…) and its TMDB id (tmdb:…) made two Continue
 * watching cards, and the TMDB one could start from stray older episodes (Chicago Fire offered
 * S14 E6 beside the right S15 E8). Cards whose TMDB id maps to the IMDb id of another card are the
 * same series: only the one furthest along stays.
 */
internal fun dropSameShowDuplicates(
    items: List<ContinueWatchingItem>,
    imdbForTmdb: (Int) -> String?
): List<ContinueWatchingItem> {
    if (items.size < 2) return items
    val keys = items.map { item -> sameShowKey(item, imdbForTmdb) }
    val keepIndexByKey = HashMap<String, Int>()
    keys.forEachIndexed { index, key ->
        if (key == null) return@forEachIndexed
        val kept = keepIndexByKey[key]
        if (kept == null || furtherAlong(items[index], items[kept])) keepIndexByKey[key] = index
    }
    if (keepIndexByKey.size == keys.count { it != null }) return items
    return items.filterIndexed { index, _ ->
        val key = keys[index]
        key == null || keepIndexByKey[key] == index
    }
}

/** The series' IMDb id for a series card, its TMDB id mapped to IMDb when known; null for anything else. */
private fun sameShowKey(item: ContinueWatchingItem, imdbForTmdb: (Int) -> String?): String? {
    val (contentId, contentType) = when (item) {
        is ContinueWatchingItem.InProgress -> item.progress.contentId to item.progress.contentType
        is ContinueWatchingItem.NextUp -> item.info.contentId to item.info.contentType
    }
    if (!isSeriesTypeCW(contentType)) return null
    val id = contentId.trim()
    if (id.isEmpty()) return null
    val tmdbId = tmdbSeriesNumber(id) ?: return id
    return imdbForTmdb(tmdbId) ?: id
}

internal fun tmdbSeriesNumber(contentId: String): Int? =
    contentId.trim().takeIf { it.startsWith("tmdb:", ignoreCase = true) }
        ?.substringAfter(':')?.substringBefore(':')?.toIntOrNull()

/** True when [a] shows a later episode than [b]; an episode being watched beats a next-up of the same one. */
private fun furtherAlong(a: ContinueWatchingItem, b: ContinueWatchingItem): Boolean {
    val (sa, ea) = shownEpisode(a)
    val (sb, eb) = shownEpisode(b)
    if (sa != sb) return sa > sb
    if (ea != eb) return ea > eb
    return a is ContinueWatchingItem.InProgress && b is ContinueWatchingItem.NextUp
}

private fun shownEpisode(item: ContinueWatchingItem): Pair<Int, Int> = when (item) {
    is ContinueWatchingItem.InProgress -> (item.progress.season ?: -1) to (item.progress.episode ?: -1)
    is ContinueWatchingItem.NextUp -> item.info.season to item.info.episode
}

private val sameShowLookups = ConcurrentHashMap.newKeySet<Int>()

/** The IMDb id for a TMDB series id if already known; otherwise looks it up once for the next pass. */
internal fun HomeViewModel.cwImdbForTmdb(tmdbId: Int): String? {
    tmdbService.cachedImdbId(tmdbId, "tv")?.let { return it }
    if (sameShowLookups.add(tmdbId)) {
        viewModelScope.launch {
            runCatching { tmdbService.tmdbToImdb(tmdbId, "tv") }
        }
    }
    return null
}
