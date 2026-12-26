package com.nuvio.tv.core.yearreview

import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.data.remote.dto.trakt.TraktEpisodeDto
import com.nuvio.tv.data.remote.dto.trakt.TraktHistoryItemDto
import com.nuvio.tv.data.remote.dto.trakt.TraktIdsDto
import com.nuvio.tv.data.remote.dto.trakt.TraktMovieDto
import com.nuvio.tv.data.remote.dto.trakt.TraktShowDto
import com.nuvio.tv.domain.model.WatchedItem
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YearReviewTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0, year: Int = 2026) =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun ep(show: String, episode: Int, at: Long, season: Int = 1) = YearPlay(show, "Show $show", false, season, episode, at)
    private fun film(id: String, at: Long) = YearPlay(id, "Film $id", true, null, null, at)
    private fun review(vararg plays: YearPlay) = buildYearReview(plays.toList(), 2026, zone)

    @Test fun `counts films, episodes and shows`() {
        val r = review(film("m", at(2, 1, 20)), ep("a", 1, at(2, 2, 20)), ep("a", 2, at(2, 2, 21)), ep("b", 1, at(3, 1, 20)))
        assertEquals(listOf(1, 3, 2, 4), listOf(r.movies, r.episodes, r.shows, r.plays))
        assertEquals(listOf("a", "b"), r.topShows.map { it.contentId })
        assertEquals(2, r.busiestMonth)
    }

    @Test fun `the year runs midnight to midnight where the viewer is`() {
        val r = review(film("old", at(12, 31, 23, 59, 2025)), film("first", at(1, 1, 0)), film("last", at(12, 31, 23, 59)), film("next", at(1, 1, 0, 0, 2027)))
        assertEquals(2, r.movies)
        assertEquals("first", r.first?.title?.contentId)
        assertEquals("last", r.last?.title?.contentId)
        assertEquals(LocalDate.of(2026, 12, 31), r.last?.date)
    }

    @Test fun `a season marked in one go is left out everywhere`() {
        val marked = (1..16).map { ep("marked", it, at(12, 24, 7, 5)) }.toTypedArray()
        val r = review(*marked, ep("a", 1, at(5, 1, 20)), ep("a", 2, at(5, 1, 21)), ep("a", 3, at(5, 1, 22)))
        assertEquals(3, r.episodes)
        assertEquals(1, r.shows)
        assertEquals(LocalDate.of(2026, 5, 1), r.biggestDay?.date)
        assertEquals("a", r.last?.title?.contentId)
    }

    @Test fun `films marked together are left out, a double feature is not`() {
        val r = review(film("a", at(4, 1, 9)), film("b", at(4, 1, 9)), film("c", at(4, 1, 9)), film("d", at(4, 2, 19)), film("e", at(4, 2, 21)))
        assertEquals(2, r.movies)
    }

    @Test fun `one viewing reported twice counts once, a later rewatch counts again`() {
        val r = review(ep("a", 1, at(6, 1, 20)), ep("a", 1, at(6, 1, 20, 3)), ep("a", 1, at(6, 9, 20)))
        assertEquals(2, r.episodes)
    }

    @Test fun `a binge day needs three episodes and names the main show`() {
        assertNull(review(ep("a", 1, at(6, 1, 20)), ep("a", 2, at(6, 1, 21))).biggestDay)
        val day = review(ep("b", 1, at(6, 1, 18)), ep("a", 1, at(6, 1, 20)), ep("a", 2, at(6, 1, 21))).biggestDay
        assertEquals(3, day?.episodes)
        assertEquals("a", day?.topShow?.contentId)
        assertEquals(2, day?.topShow?.plays)
    }

    @Test fun `an empty year is empty, not a crash`() {
        val r = review()
        assertEquals(0, r.plays)
        assertNull(r.first)
        assertNull(r.busiestMonth)
    }

    @Test fun `the chosen tracker leads, then a connected one, then Nuvio`() {
        val t = TrackingProviderId.TRAKT; val s = TrackingProviderId.SIMKL
        assertEquals(listOf(s, null), yearSources(s, setOf(t, s)))
        assertEquals(listOf(t, null), yearSources(null, setOf(s, t)))
        assertEquals(listOf(t, null), yearSources(s, setOf(t)))
        assertEquals(listOf<TrackingProviderId?>(null), yearSources(null, emptySet()))
    }

    @Test fun `January still shows the year that ended`() {
        assertEquals(2026, yearToReview(LocalDate.of(2026, 12, 25)))
        assertEquals(2026, yearToReview(LocalDate.of(2027, 1, 2)))
        assertEquals(2027, yearToReview(LocalDate.of(2027, 7, 1)))
    }

    @Test fun `a finished show without episodes is not a play`() {
        assertNull(WatchedItem("s", "series", "S", watchedAt = 1).toYearPlay())
        assertEquals(true, WatchedItem("m", "movie", "M", watchedAt = 1).toYearPlay()?.isMovie)
        assertEquals(4, WatchedItem("s", "series", "S", 2, 4, 1).toYearPlay()?.episode)
    }

    @Test fun `Trakt plays keep their title, episode and time`() {
        val ids = TraktIdsDto(imdb = "tt1")
        val time = "2026-03-12T01:00:00.000Z"
        val play = TraktHistoryItemDto(watchedAt = time, show = TraktShowDto(title = "S", ids = ids), episode = TraktEpisodeDto(season = 2, number = 5)).toYearPlay()
        assertEquals(YearPlay("tt1", "S", false, 2, 5, java.time.Instant.parse(time).toEpochMilli()), play)
        assertEquals(true, TraktHistoryItemDto(watchedAt = time, movie = TraktMovieDto(title = "M", ids = ids)).toYearPlay()?.isMovie)
        assertNull(TraktHistoryItemDto(watchedAt = null, movie = TraktMovieDto(title = "M", ids = ids)).toYearPlay())
    }

    @Test fun `genres follow what was played most`() {
        val titles = listOf(YearTitle("a", "A", false, 10), YearTitle("b", "B", false, 3), YearTitle("c", "C", true, 1))
        val genres = mapOf("a" to listOf("Drama"), "b" to listOf("Comedy", "Crime"), "c" to listOf("Crime"))
        assertEquals(listOf("Drama", "Crime", "Comedy"), topGenres(titles, { genres.getValue(it.contentId) }))
    }
}
