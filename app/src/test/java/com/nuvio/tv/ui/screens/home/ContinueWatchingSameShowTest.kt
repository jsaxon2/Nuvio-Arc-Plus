package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingSameShowTest {

    private fun inProgress(id: String, season: Int, episode: Int, type: String = "series") = ContinueWatchingItem.InProgress(
        WatchProgress(id, type, "Show", null, null, null,
            "$id:$season:$episode", season, episode, null, 1_000_000, 3_000_000, 100)
    )

    private val chicagoFire: (Int) -> String? = { if (it == 44006) "tt2261391" else null }

    @Test
    fun tmdbDuplicateOfAShow_keepsTheOneFurthestAlong() {
        val right = inProgress("tt2261391", 15, 8)
        val stray = inProgress("tmdb:44006", 14, 5)
        assertEquals(listOf(right), dropSameShowDuplicates(listOf(stray, right), chicagoFire))
        assertEquals(listOf(right), dropSameShowDuplicates(listOf(right, stray), chicagoFire))
    }

    @Test
    fun tmdbEntryFurtherAlong_wins() {
        val behind = inProgress("tt2261391", 14, 2)
        val ahead = inProgress("tmdb:44006", 15, 1)
        assertEquals(listOf(ahead), dropSameShowDuplicates(listOf(behind, ahead), chicagoFire))
    }

    @Test
    fun unknownMapping_leavesBothCards() {
        val items = listOf(inProgress("tt2261391", 15, 8), inProgress("tmdb:44006", 14, 5))
        assertEquals(items, dropSameShowDuplicates(items) { null })
    }

    @Test
    fun otherShowsAndMovies_areUntouched() {
        val items = listOf(
            inProgress("tt2261391", 15, 8),
            inProgress("tmdb:1234", 2, 3),
            inProgress("tmdb:44006", 1, 1, type = "movie")
        )
        assertEquals(items, dropSameShowDuplicates(items, chicagoFire))
    }

    @Test
    fun tmdbSeriesNumber_readsOnlyTmdbIds() {
        assertEquals(44006, tmdbSeriesNumber("tmdb:44006"))
        assertEquals(44006, tmdbSeriesNumber("tmdb:44006:14:6"))
        assertEquals(null, tmdbSeriesNumber("tt2261391"))
    }
}
