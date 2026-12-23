package com.nuvio.tv.core.calendar

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Fork: Coming up lets go of an episode when the day after it airs begins. */
const val COMING_UP_MOVE_NEXT_DAY = 0

/** Fork: the choices for when an aired episode moves to Continue Watching, in hours after it airs. */
val COMING_UP_MOVE_OPTIONS = listOf(COMING_UP_MOVE_NEXT_DAY, 1, 2, 4, 8, 12, 24, 36, 48)

fun normalizeComingUpMoveHours(hours: Int?): Int =
    hours?.takeIf { it in COMING_UP_MOVE_OPTIONS } ?: COMING_UP_MOVE_NEXT_DAY

/**
 * Fork: when an episode moves from Coming up to Continue Watching. Only an exact air time ([airMs]) counts in hours. An
 * episode with just a [day] waits for the next day, and one more for a choice over 24 hours.
 */
fun comingUpMovesAt(airMs: Long?, day: LocalDate, hours: Int, zone: ZoneId): Instant =
    if (hours > 0 && airMs != null) Instant.ofEpochMilli(airMs).plus(Duration.ofHours(hours.toLong()))
    else day.plusDays(if (hours > 24) 2 else 1).atStartOfDay(zone).toInstant()

/**
 * Fork: the chosen wait and the exact air times the Calendar knows, for the parts of Continue Watching that only have an
 * add-on's date. Without them the two rows would disagree, and an episode would be in both or in neither.
 */
data class ComingUpMoveRule(
    val hours: Int = COMING_UP_MOVE_NEXT_DAY,
    val airTimes: Map<String, Long> = emptyMap()
) {
    fun airTime(contentId: String, season: Int, episode: Int): Long? {
        if (hours == COMING_UP_MOVE_NEXT_DAY || airTimes.isEmpty()) return null
        return airTimes["$contentId|$season|$episode"]
            ?: CalendarIds.fromContentId(contentId).aliases().firstNotNullOfOrNull { airTimes["$it|$season|$episode"] }
    }

    /** True once the chosen hours have passed since a known air time. */
    fun movedByAirTime(contentId: String, season: Int, episode: Int, now: Instant): Boolean =
        airTime(contentId, season, episode)?.let { now.toEpochMilli() >= it + Duration.ofHours(hours.toLong()).toMillis() } == true

    companion object {
        /** Set while the Coming up row is on; Continue Watching is worked out in many places that all read it. */
        @Volatile
        var current = ComingUpMoveRule()

        fun from(hours: Int, titles: List<CalendarTitleRecord>): ComingUpMoveRule {
            if (hours == COMING_UP_MOVE_NEXT_DAY) return ComingUpMoveRule()
            val times = HashMap<String, Long>()
            titles.forEach { title ->
                if (title.type != CalendarTitleType.SERIES) return@forEach
                val ids = title.ids.aliases() + listOfNotNull(title.contentId)
                title.entries.forEach entries@{ entry ->
                    val airMs = entry.airInstantMs ?: return@entries
                    if (entry.kind != CalendarEntryKind.EPISODE) return@entries
                    ids.forEach { times["$it|${entry.season}|${entry.episode}"] = airMs }
                }
            }
            return ComingUpMoveRule(hours, times)
        }
    }
}
