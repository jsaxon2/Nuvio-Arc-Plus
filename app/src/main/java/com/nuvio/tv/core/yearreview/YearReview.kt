package com.nuvio.tv.core.yearreview

import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.domain.model.WatchedItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Fork: Your Year in Review. One watched film or episode, whichever tracker it came from. */
internal data class YearPlay(
    val contentId: String,
    val title: String,
    val isMovie: Boolean,
    val season: Int?,
    val episode: Int?,
    val atMs: Long
)

internal data class YearTitle(val contentId: String, val title: String, val isMovie: Boolean, val plays: Int) {
    /** A TMDB number can be a film and a show, so the kind is part of it. */
    val key: String get() = (if (isMovie) "movie:" else "series:") + contentId
}

internal data class YearDay(val date: LocalDate, val episodes: Int, val topShow: YearTitle)

internal data class YearMoment(val title: YearTitle, val season: Int?, val episode: Int?, val date: LocalDate)

internal data class YearReview(
    val year: Int,
    val movies: Int,
    val episodes: Int,
    val shows: Int,
    /** Every title of the year, most played first. */
    val titles: List<YearTitle>,
    val biggestDay: YearDay?,
    /** Films and episodes for January to December. */
    val months: List<Int>,
    val first: YearMoment?,
    val last: YearMoment?
) {
    val plays: Int get() = movies + episodes
    val topShows: List<YearTitle> get() = titles.filterNot { it.isMovie }
    val busiestMonth: Int? get() = months.indices.maxByOrNull { months[it] }?.takeIf { months[it] > 0 }?.plus(1)
}

/** Fewer than this is not a year worth showing. */
internal const val YEAR_REVIEW_MIN_PLAYS = 10

private const val BATCH_GAP_MS = 60_000L
private const val BATCH_MIN = 3
private const val REPEAT_MS = 60 * 60_000L
private const val BINGE_MIN = 3

/** Last year until the end of June, so January still shows the year that just ended; then this year so far. */
internal fun yearToReview(today: LocalDate): Int = if (today.monthValue <= 6) today.year - 1 else today.year

/**
 * Where the year is read from, best first; null is Nuvio's own list. The tracker chosen for watch progress leads, then a
 * connected one. Sources are never added together: the same episode would count twice.
 */
internal fun yearSources(chosen: TrackingProviderId?, connected: Set<TrackingProviderId>): List<TrackingProviderId?> {
    val tracker = chosen?.takeIf { it in connected }
        ?: TrackingProviderId.entries.firstOrNull { it in connected }
    return listOfNotNull(tracker) + null
}

/** A series entry without an episode says the show is finished, not that something was watched. */
internal fun WatchedItem.toYearPlay(): YearPlay? {
    val movie = contentType.equals("movie", ignoreCase = true)
    if (!movie && (season == null || episode == null)) return null
    return YearPlay(contentId, title.ifBlank { contentId }, movie, season.takeIf { !movie }, episode.takeIf { !movie }, watchedAt)
}

internal fun buildYearReview(plays: List<YearPlay>, year: Int, zone: ZoneId): YearReview {
    val from = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    val until = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
    val watched = plays.filter { it.atMs in from until until }.withoutBatches().withoutRepeats().sortedBy { it.atMs }
    fun YearPlay.date(): LocalDate = Instant.ofEpochMilli(atMs).atZone(zone).toLocalDate()

    val titles = watched.groupBy { it.contentId to it.isMovie }.values
        .map { list -> YearTitle(list[0].contentId, list.last().title, list[0].isMovie, list.size) }
        .sortedWith(compareByDescending<YearTitle> { it.plays }.thenBy { it.title })
    val byId = titles.associateBy { it.contentId to it.isMovie }
    fun YearPlay.moment() = YearMoment(byId.getValue(contentId to isMovie), season, episode, date())

    val episodes = watched.filterNot { it.isMovie }
    val biggestDay = episodes.groupBy { it.date() }.entries
        .maxWithOrNull(compareBy<Map.Entry<LocalDate, List<YearPlay>>> { it.value.size }.thenBy { it.key })
        ?.takeIf { it.value.size >= BINGE_MIN }
        ?.let { (date, list) ->
            val top = list.groupBy { it.contentId }.values.maxByOrNull { it.size }!!
            YearDay(date, list.size, byId.getValue(top[0].contentId to false).copy(plays = top.size))
        }
    val months = watched.groupingBy { it.date().monthValue }.eachCount()
    return YearReview(
        year = year,
        movies = watched.size - episodes.size,
        episodes = episodes.size,
        shows = titles.count { !it.isMovie },
        titles = titles,
        biggestDay = biggestDay,
        months = (1..12).map { months[it] ?: 0 },
        first = watched.firstOrNull()?.moment(),
        last = watched.lastOrNull()?.moment()
    )
}

/**
 * Leaves out what was marked watched in one go: three or more episodes of one show, or three or more films, each within
 * a minute of the one before.
 */
private fun List<YearPlay>.withoutBatches(): List<YearPlay> =
    groupBy { if (it.isMovie) null else it.contentId }.values.flatMap { list ->
        val runs = mutableListOf<MutableList<YearPlay>>()
        list.sortedBy { it.atMs }.forEach { play ->
            val run = runs.lastOrNull()
            if (run != null && play.atMs - run.last().atMs <= BATCH_GAP_MS) run += play else runs += mutableListOf(play)
        }
        runs.filter { run -> run.distinctBy { Triple(it.contentId, it.season, it.episode) }.size < BATCH_MIN }.flatten()
    }

/** Two apps can report one viewing, so the same film or episode counts once within an hour. */
private fun List<YearPlay>.withoutRepeats(): List<YearPlay> =
    groupBy { listOf(it.contentId, it.isMovie, it.season, it.episode) }.values.flatMap { list ->
        val kept = mutableListOf<YearPlay>()
        list.sortedBy { it.atMs }.forEach { play ->
            if (kept.isEmpty() || play.atMs - kept.last().atMs > REPEAT_MS) kept += play
        }
        kept
    }

/** Genres of the given titles, weighted by how often each was played. */
internal fun topGenres(titles: List<YearTitle>, genresOf: (YearTitle) -> List<String>, limit: Int = 5): List<String> {
    val score = linkedMapOf<String, Int>()
    titles.forEach { title -> genresOf(title).distinct().forEach { score[it] = (score[it] ?: 0) + title.plays } }
    return score.entries.sortedByDescending { it.value }.take(limit).map { it.key }
}
