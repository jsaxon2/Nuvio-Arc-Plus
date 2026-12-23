package com.nuvio.tv.ui.screens.home

import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.calendar.COMING_UP_MOVE_NEXT_DAY
import com.nuvio.tv.core.calendar.ComingUpMoveRule
import com.nuvio.tv.core.util.parseEpisodeReleaseInstant
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.WatchProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

internal fun Collection<Pair<Int, Int>>.episodesLeftFrom(season: Int, episode: Int): Int? =
    count { (s, e) -> s > season || (s == season && e >= episode) }.takeIf { it > 0 }

/**
 * Fork: whether an episode counts toward "episodes left". A release with a real time counts from that moment. A
 * date with no time counts from the day after: a plain date, or a stamp at midnight or noon UTC (Xperience puts
 * every episode at noon) or at midnight where the viewer is, as add-ons send a date they have no air time for.
 * Read as a time, it would count hours before the episode airs (from the evening before in the Americas, all day
 * for a midnight-local stamp, or from 7 AM Eastern for a noon one).
 */
internal fun countsAsAiredForEpisodesLeft(raw: String?, clock: Clock = Clock.systemDefaultZone()): Boolean? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val instant = parseEpisodeReleaseInstant(value, clock.zone) ?: return null
    val utc = instant.atOffset(ZoneOffset.UTC)
    if (value.length == 10 || utc.toLocalTime() == LocalTime.MIDNIGHT || utc.toLocalTime() == LocalTime.NOON) {
        return utc.toLocalDate().isBefore(LocalDate.now(clock))
    }
    val local = instant.atZone(clock.zone)
    if (local.toLocalTime() == LocalTime.MIDNIGHT) return local.toLocalDate().isBefore(LocalDate.now(clock))
    return !instant.isAfter(clock.instant())
}

/**
 * Fork: an episode moved here by its exact air time counts at once. The add-on's list often has only its date, which
 * counts from the next day: a handed-over card would be kept off the row until then, in neither row.
 */
internal fun withMovedEpisodes(
    lists: Map<String, Set<Pair<Int, Int>>>,
    items: List<ContinueWatchingItem>,
    rule: ComingUpMoveRule = ComingUpMoveRule.current,
    now: Instant = Instant.now()
): Map<String, Set<Pair<Int, Int>>> {
    if (rule.hours == COMING_UP_MOVE_NEXT_DAY) return lists
    val moved = items.mapNotNull { (it as? ContinueWatchingItem.NextUp)?.info }.filter { info ->
        lists[info.contentId]?.let { (info.season to info.episode) !in it } == true &&
            rule.movedByAirTime(info.contentId, info.season, info.episode, now)
    }
    return if (moved.isEmpty()) lists
    else lists + moved.associate { it.contentId to lists.getValue(it.contentId) + (it.season to it.episode) }
}

/** An episode with no date after the last dated one isn't out yet. A show with no dates at all counts in full. */
private fun <V> List<V>.releasedEpisodeKeys(
    season: (V) -> Int?,
    episode: (V) -> Int?,
    released: (V) -> String?
): Set<Pair<Int, Int>> {
    val keyed = mapNotNull { video ->
        val s = season(video) ?: return@mapNotNull null
        val e = episode(video) ?: return@mapNotNull null
        if (countsAsAiredForEpisodesLeft(released(video)) == false) return@mapNotNull null
        (s to e) to released(video)
    }
    val lastDated = keyed.filter { (_, date) -> parseEpisodeReleaseInstant(date) != null }
        .map { (key, _) -> key }
        .maxWithOrNull(compareBy({ it.first }, { it.second }))
    return keyed.mapTo(mutableSetOf()) { (key, _) -> key }.filterTo(mutableSetOf()) { (s, e) ->
        lastDated == null || s < lastDated.first || (s == lastDated.first && e <= lastDated.second)
    }
}

internal fun CwMetaSummary.episodeKeys(): Set<Pair<Int, Int>> =
    watchableEpisodes().releasedEpisodeKeys({ it.season }, { it.episode }, { it.released })

private fun Meta.episodeKeys(): Set<Pair<Int, Int>> =
    watchableEpisodes().releasedEpisodeKeys({ it.season }, { it.episode }, { it.released })

internal fun CwMetaSummary.episodesLeftFrom(season: Int, episode: Int): Int? =
    episodeKeys().episodesLeftFrom(season, episode)

internal fun HomeViewModel.cwSummaryFor(type: String, id: String): CwMetaSummary? =
    cwMetaCache["$type:$id"] ?: cwMetaCache["series:$id"] ?: cwMetaCache["tv:$id"]

private fun ContinueWatchingItem.countsEpisodesLeft(): Boolean = !shufflePlayback && when (this) {
    is ContinueWatchingItem.InProgress ->
        progress.season != null && progress.episode != null && isSeriesType(progress.contentType)
    is ContinueWatchingItem.NextUp -> isSeriesType(info.contentType)
}

/**
 * Episode lists for the shows on Continue watching, kept apart from the shared meta cache. That cache holds 64 shows
 * and Next up checks fill it with many more, so the shown shows' lists were gone by the time the row was drawn.
 */
internal fun keptEpisodeLists(
    current: Map<String, Set<Pair<Int, Int>>>,
    items: List<ContinueWatchingItem>,
    known: (type: String, id: String) -> Set<Pair<Int, Int>>?
): Map<String, Set<Pair<Int, Int>>> {
    val shown = items.filter { it.countsEpisodesLeft() }
    val next = LinkedHashMap<String, Set<Pair<Int, Int>>>()
    shown.forEach { item ->
        val id = item.contentId()
        val list = known(item.contentType(), id) ?: current[id]
        if (list != null) next[id] = list
    }
    return if (next == current) current else next
}

internal fun List<ContinueWatchingItem>.missingEpisodeLists(
    lists: Map<String, Set<Pair<Int, Int>>>
): List<ContinueWatchingItem> =
    filter { it.countsEpisodesLeft() && it.contentId() !in lists }.distinctBy { it.contentId() }

internal fun List<ContinueWatchingItem>.withEpisodesLeft(
    lists: Map<String, Set<Pair<Int, Int>>>
): List<ContinueWatchingItem> = withEpisodesLeft { _, id -> lists[id] }

internal fun List<ContinueWatchingItem>.withEpisodesLeft(
    episodesFor: (type: String, id: String) -> Collection<Pair<Int, Int>>?
): List<ContinueWatchingItem> = map { item ->
    if (!item.countsEpisodesLeft()) return@map item
    when (item) {
        is ContinueWatchingItem.InProgress -> {
            val progress = item.progress
            val left = episodesFor(progress.contentType, progress.contentId)
                ?.episodesLeftFrom(progress.season!!, progress.episode!!)
            if (left == item.episodesLeft) item else item.copy(episodesLeft = left)
        }
        is ContinueWatchingItem.NextUp -> {
            val info = item.info
            val left = episodesFor(info.contentType, info.contentId)?.episodesLeftFrom(info.season, info.episode)
            if (left == item.episodesLeft) item else item.copy(episodesLeft = left)
        }
    }
}

private fun HomeViewModel.knownEpisodeKeys(type: String, id: String): Set<Pair<Int, Int>>? =
    synchronized(cwMetaCache) { cwSummaryFor(type, id) }?.episodeKeys()
        ?: cwMetaTypeCandidates(type).firstNotNullOfOrNull { metaRepository.getCachedMeta(it, id) }?.episodeKeys()

private fun ContinueWatchingItem.lookupProgress(): WatchProgress = when (this) {
    is ContinueWatchingItem.InProgress -> progress
    is ContinueWatchingItem.NextUp -> WatchProgress(
        contentId = info.contentId,
        contentType = info.contentType,
        name = info.name,
        poster = info.poster,
        backdrop = info.backdrop,
        logo = info.logo,
        videoId = info.videoId,
        season = info.season,
        episode = info.episode,
        episodeTitle = info.episodeTitle,
        position = 1L,
        duration = 1L,
        lastWatched = info.lastWatched
    )
}

/** Fills [HomeViewModel.cwEpisodeLists] for the shows on the row, asking for details only when no cache has them. */
internal fun HomeViewModel.observeCwEpisodeListsPipeline() {
    viewModelScope.launch {
        uiState
            // Fork: Coming up's handed-over cards are on the row too.
            .map { it.continueWatchingItems to it.handedOverItems }
            .distinctUntilChanged()
            .combine(layoutPreferenceDataStore.cwEpisodesLeftEnabled) { (shown, handedOver), enabled ->
                // Handed-over cards need their list even with counts off: it decides whether the episode is out.
                if (enabled) shown + handedOver else handedOver
            }
            .distinctUntilChanged()
            .collectLatest { items ->
                if (items.isEmpty()) return@collectLatest
                withContext(Dispatchers.Default) {
                    cwEpisodeLists.update { current ->
                        keptEpisodeLists(current, items) { type, id -> knownEpisodeKeys(type, id) }
                    }
                }
                items.missingEpisodeLists(cwEpisodeLists.value).forEach { item ->
                    val keys = withContext(Dispatchers.IO) { resolveCwMeta(item.lookupProgress())?.episodeKeys() }
                        ?: return@forEach
                    cwEpisodeLists.update { it + (item.contentId() to keys) }
                }
            }
    }
}
