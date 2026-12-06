package com.nuvio.tv.core.tracking

import com.nuvio.tv.domain.model.WatchProgress

internal fun selectPreferredTrackingNextUpSeeds(
    candidates: List<WatchProgress>,
    preferFurthestEpisode: Boolean
): List<WatchProgress> = candidates
    .groupBy(WatchProgress::contentId)
    .mapNotNull { (_, items) ->
        selectPreferredTrackingNextUpSeed(items, preferFurthestEpisode)
    }
    .sortedWith(
        compareByDescending<WatchProgress>(WatchProgress::lastWatched)
            .thenByDescending { it.season ?: -1 }
            .thenByDescending { it.episode ?: -1 }
    )

internal fun selectPreferredTrackingNextUpSeed(
    candidates: List<WatchProgress>,
    preferFurthestEpisode: Boolean
): WatchProgress? {
    if (candidates.isEmpty()) return null
    val usable = withoutStrayYearSeasons(candidates)
    val bestRank = usable.minOf(::trackingNextUpSeedSourceRank)
    return usable
        .asSequence()
        .filter { trackingNextUpSeedSourceRank(it) == bestRank }
        .maxWithOrNull(
            if (preferFurthestEpisode) {
                compareBy<WatchProgress>(
                    { it.season ?: -1 },
                    { it.episode ?: -1 },
                    WatchProgress::lastWatched
                )
            } else {
                compareBy<WatchProgress>(
                    WatchProgress::lastWatched,
                    { it.season ?: -1 },
                    { it.episode ?: -1 }
                )
            }
        )
}

/** Fork: the first year-numbered season, such as 2026; seasons below it are numbered 1, 2, 3. */
private const val YEAR_SEASON_FROM = 1900

/**
 * Fork: a series watched under both numberings (season 25 and season 2026) resumes from the ordinary seasons. A stray
 * year-numbered entry would always count as the furthest and leave nothing after it, so the series fell out of Next
 * up. A series numbered only by year keeps those seasons.
 */
internal fun withoutStrayYearSeasons(candidates: List<WatchProgress>): List<WatchProgress> {
    val ordinary = candidates.filter { (it.season ?: 0) < YEAR_SEASON_FROM }
    return if (ordinary.isEmpty() || ordinary.size == candidates.size) candidates else ordinary
}

private fun trackingNextUpSeedSourceRank(progress: WatchProgress): Int = when (progress.source) {
    WatchProgress.SOURCE_TRAKT_PLAYBACK -> 0
    WatchProgress.SOURCE_TRAKT_SHOW_PROGRESS -> 0
    WatchProgress.SOURCE_TRAKT_HISTORY -> 1
    WatchProgress.SOURCE_LOCAL -> 2
    else -> 4
}
