package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.calendar.COMING_UP_MOVE_OPTIONS
import com.nuvio.tv.core.calendar.CalendarEntry
import com.nuvio.tv.core.calendar.CalendarEntryKind
import com.nuvio.tv.core.calendar.CalendarIds
import com.nuvio.tv.core.calendar.CalendarSource
import com.nuvio.tv.core.calendar.CalendarTitleRecord
import com.nuvio.tv.core.calendar.CalendarTitleType
import com.nuvio.tv.core.calendar.CalendarWatchedIndex
import com.nuvio.tv.core.calendar.ComingUpMoveRule
import com.nuvio.tv.core.calendar.buildCalendarComingUp
import com.nuvio.tv.core.calendar.buildCalendarHandOver
import com.nuvio.tv.core.calendar.calendarContinueWatchingTitles
import com.nuvio.tv.core.calendar.calendarTitleInContinueWatching
import com.nuvio.tv.core.calendar.comingUpMovesAt
import com.nuvio.tv.core.calendar.normalizeComingUpMoveHours
import com.nuvio.tv.domain.model.ContinueWatchingSortMode
import com.nuvio.tv.ui.screens.calendar.CalendarFormats
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ComingUpMoveTest {
    private val zone = ZoneId.of("America/New_York")
    private val before = TimeZone.getDefault()
    private val mode = ContinueWatchingSortMode.LAST_AIRED
    private val tuesday = LocalDate.of(2026, 12, 22)

    @Before fun newYork() = TimeZone.setDefault(TimeZone.getTimeZone(zone))
    @After fun back() = TimeZone.setDefault(before)

    private fun at(local: String): Instant = LocalDateTime.parse(local).atZone(zone).toInstant()
    private fun timed(local: String) = CalendarEntry(season = 1, episode = 5, airInstantMs = at(local).toEpochMilli())
    private val dateOnly = CalendarEntry(season = 1, episode = 5, airDate = "2026-12-22")

    private fun show(entry: CalendarEntry) = CalendarTitleRecord(
        key = "series:imdb:tt1", type = CalendarTitleType.SERIES, ids = CalendarIds(imdb = "tt1"), name = "Show",
        contentId = "tt1", sources = mapOf(CalendarSource.TVMAZE to listOf(entry))
    )

    private fun card(released: String?, hasAired: Boolean = false) = ContinueWatchingItem.NextUp(
        NextUpInfo(
            contentId = "tt1", contentType = "series", name = "Show", poster = null, backdrop = null, logo = null,
            videoId = "tt1:1:5", season = 1, episode = 5, episodeTitle = null, thumbnail = null, released = released,
            hasAired = hasAired, lastWatched = 0L, sortTimestamp = 0L, seedSeason = 1, seedEpisode = 4
        )
    )

    private val watched = CalendarWatchedIndex.Builder().add("tt1", 1, 4).build()

    private fun inComingUp(entry: CalendarEntry, hours: Int, now: Instant) =
        buildCalendarComingUp(listOf(show(entry)), watched, now, zone, moveHours = hours)

    private fun handedOver(entry: CalendarEntry, hours: Int, now: Instant) =
        buildCalendarHandOver(listOf(show(entry)), watched, now, zone, hours) { false }

    @Test fun nextDayIsTheMidnightAfterItAirsWithOrWithoutATime() {
        val midnight = at("2026-12-23T00:00:00")
        assertEquals(midnight, comingUpMovesAt(at("2026-12-22T20:00:00").toEpochMilli(), tuesday, 0, zone))
        assertEquals(midnight, comingUpMovesAt(null, tuesday, 0, zone))
    }

    @Test fun hoursCountFromAKnownTimeOnly() {
        val air = at("2026-12-22T20:00:00").toEpochMilli()
        assertEquals(at("2026-12-22T22:00:00"), comingUpMovesAt(air, tuesday, 2, zone))
        assertEquals(at("2026-12-24T20:00:00"), comingUpMovesAt(air, tuesday, 48, zone))
        listOf(1, 2, 4, 8, 12, 24).forEach { assertEquals("$it", at("2026-12-23T00:00:00"), comingUpMovesAt(null, tuesday, it, zone)) }
        listOf(36, 48).forEach { assertEquals("$it", at("2026-12-24T00:00:00"), comingUpMovesAt(null, tuesday, it, zone)) }
    }

    @Test fun anUnknownChoiceIsNextDay() {
        assertEquals(0, normalizeComingUpMoveHours(null))
        assertEquals(0, normalizeComingUpMoveHours(3))
        COMING_UP_MOVE_OPTIONS.forEach { assertEquals(it, normalizeComingUpMoveHours(it)) }
    }

    /** Every choice, early, evening and late shows, with and without a time: always one row, never both, never neither. */
    @Test fun anEpisodeIsAlwaysInExactlyOneRow() {
        val cases = listOf(
            timed("2026-12-22T03:00:00") to "2026-12-22T08:00:00.000Z",
            timed("2026-12-22T20:00:00") to "2026-12-22",
            timed("2026-12-22T20:00:00") to "2026-12-23T01:00:00.000Z",
            timed("2026-12-22T23:30:00") to "2026-12-22",
            timed("2026-12-22T23:30:00") to "2026-12-23",
            timed("2026-12-22T00:30:00") to "2026-12-21",
            dateOnly to "2026-12-22",
            dateOnly to null
        )
        cases.forEach { (entry, released) ->
            COMING_UP_MOVE_OPTIONS.forEach { hours ->
                val rule = ComingUpMoveRule.from(hours, listOf(show(entry)))
                var now = at("2026-12-21T12:00:00")
                while (now < at("2026-12-26T12:00:00")) {
                    val label = "$entry add-on=$released hours=$hours at ${now.atZone(zone)}"
                    // A show only the Calendar follows.
                    assertEquals(label, 1, inComingUp(entry, hours, now).size + handedOver(entry, hours, now).size)
                    // The same show with a Next up card of its own.
                    if (released != null) {
                        val (main, _) = splitUpcomingItems(listOf(card(released)), mode, rule, now)
                        val keys = calendarContinueWatchingTitles(main.map { (it as ContinueWatchingItem.NextUp).info.contentId })
                        val titles = listOf(show(entry)).filterNot { calendarTitleInContinueWatching(keys, it) }
                        val coming = buildCalendarComingUp(titles, watched, now, zone, moveHours = hours).size
                        val handed = buildCalendarHandOver(listOf(show(entry)), watched, now, zone, hours) { calendarTitleInContinueWatching(keys, it) }.size
                        assertEquals("$label with its own card", 1, coming + handed + main.size)
                    }
                    now = now.plus(Duration.ofMinutes(30))
                }
            }
        }
    }

    @Test fun twoHoursMovesATimedEpisodeTheSameEveningAndADatedOneAtMidnight() {
        val late = at("2026-12-22T22:00:00")
        assertTrue(inComingUp(timed("2026-12-22T20:00:00"), 2, late.minusSeconds(1)).isNotEmpty())
        assertTrue(handedOver(timed("2026-12-22T20:00:00"), 2, late).isNotEmpty())
        assertTrue(handedOver(dateOnly, 2, late).isEmpty())
        assertTrue(handedOver(dateOnly, 2, at("2026-12-23T00:00:00")).isNotEmpty())
    }

    @Test fun theNextUpCardFollowsTheCalendarsTime() {
        val rule = ComingUpMoveRule.from(2, listOf(show(timed("2026-12-22T20:00:00"))))
        val waiting = card("2026-12-22")
        assertNull(movedBetweenRows(emptyList(), listOf(waiting), mode, rule, at("2026-12-22T21:59:00")))
        val (main, upcoming) = movedBetweenRows(emptyList(), listOf(waiting), mode, rule, at("2026-12-22T22:00:00"))!!
        assertTrue(upcoming.isEmpty())
        val info = (main.single() as ContinueWatchingItem.NextUp).info
        assertTrue(info.hasAired)
        assertTrue(info.isReleaseAlert)
        assertFalse(info.isNewSeasonRelease)
        // Made longer again, it goes back.
        val longer = ComingUpMoveRule.from(24, listOf(show(timed("2026-12-22T20:00:00"))))
        assertEquals(1, movedBetweenRows(main, emptyList(), mode, longer, at("2026-12-22T22:00:00"))!!.second.size)
        assertNull(movedBetweenRows(emptyList(), listOf(waiting), ContinueWatchingSortMode.DEFAULT, rule, at("2026-12-24T22:00:00")))
    }

    @Test fun aCalendarTimeDaysAfterTheAddonsDateDoesNotHoldAnEpisodeBack() {
        val rule = ComingUpMoveRule.from(2, listOf(show(timed("2026-12-29T20:00:00"))))
        assertEquals(1, splitUpcomingItems(listOf(card("2026-12-22")), mode, rule, at("2026-12-23T09:00:00")).first.size)
    }

    @Test fun aMovedEpisodeCountsBeforeTheAddonsListHasIt() {
        val rule = ComingUpMoveRule.from(2, listOf(show(timed("2026-12-22T20:00:00"))))
        val lists = mapOf("tt1" to setOf(1 to 3, 1 to 4))
        assertSame(lists, withMovedEpisodes(lists, listOf(card("2026-12-22")), rule, at("2026-12-22T21:00:00")))
        assertTrue((1 to 5) in withMovedEpisodes(lists, listOf(card("2026-12-22")), rule, at("2026-12-22T22:00:00")).getValue("tt1"))
        assertSame(lists, withMovedEpisodes(lists, listOf(card("2026-12-22")), ComingUpMoveRule(), at("2026-12-25T22:00:00")))
    }

    @Test fun aFilmStaysThroughItsDayWhateverTheHours() {
        val film = CalendarTitleRecord(
            key = "movie:imdb:tt9", type = CalendarTitleType.MOVIE, ids = CalendarIds(imdb = "tt9"), name = "Film",
            sources = mapOf(CalendarSource.TMDB to listOf(CalendarEntry(kind = CalendarEntryKind.MOVIE_DIGITAL, airInstantMs = at("2026-12-22T03:00:00").toEpochMilli())))
        )
        listOf(1, 48).forEach { hours ->
            assertEquals(1, buildCalendarComingUp(listOf(film), watched, at("2026-12-22T23:00:00"), zone, moveHours = hours).size)
            assertEquals(0, buildCalendarComingUp(listOf(film), watched, at("2026-12-23T00:00:00"), zone, moveHours = hours).size)
        }
    }

    @Test fun anEpisodeHeldPastItsDayReadsNewNotTonight() {
        val text = CalendarComingUpText("New", "Today", "Today %1\$s", "Tonight %1\$s", "Tomorrow", "Cinema", "Digital")
        val formats = CalendarFormats.plain(Locale.US, is24Hour = false)
        val entry = timed("2026-12-22T20:00:00")
        assertTrue(calendarComingUpLabel(inComingUp(entry, 24, at("2026-12-22T21:00:00")).single(), text, formats).startsWith("Tonight"))
        assertEquals("New", calendarComingUpLabel(inComingUp(entry, 24, at("2026-12-23T09:00:00")).single(), text, formats))
    }
}
