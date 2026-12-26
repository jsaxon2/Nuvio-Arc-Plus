package com.nuvio.tv.core.yearreview

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.ratinglimit.ratingLimitGateOrNull
import com.nuvio.tv.core.tmdb.MetaPreviewEnricher
import com.nuvio.tv.core.tracking.TrackingProgressProvider
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.core.tracking.providerId
import com.nuvio.tv.data.local.TmdbSettingsDataStore
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.remote.api.TraktApi
import com.nuvio.tv.data.remote.dto.trakt.TraktHistoryItemDto
import com.nuvio.tv.data.repository.TraktAuthService
import com.nuvio.tv.data.repository.normalizeContentId
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class YearReviewPage(
    val review: YearReview,
    /** Null is Nuvio's own list. */
    val source: TrackingProviderId?,
    val genres: List<String>,
    /** Artwork by [YearTitle.key], for the titles that have some. */
    val pictures: Map<String, String>
)

/** The source could not be read, so nothing is shown rather than part of a year. */
internal class YearSourceUnavailable(val source: TrackingProviderId?) : IOException("Year in Review source unavailable")

private const val PAGE_LIMIT = 250
private const val MAX_PAGES = 200
private const val LOOKED_UP_TITLES = 40
private const val LOOKUP_LIMIT_MS = 20_000L
private const val TRACKER_LOAD_LIMIT_MS = 30_000L

/** Fork: reads the year for Your Year in Review. */
class YearReviewLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val trackers: TrackingProgressProviderRegistry,
    private val traktSettings: TraktSettingsDataStore,
    private val watchedItems: WatchedItemsPreferences,
    private val traktAuth: TraktAuthService,
    private val traktApi: TraktApi,
    private val tmdbSettings: TmdbSettingsDataStore,
    private val enricher: MetaPreviewEnricher
) {
    internal suspend fun load(year: Int, zone: ZoneId): YearReviewPage = withContext(Dispatchers.IO) {
        val profileId = profileManager.activeProfileId.value
        val connected = trackers.providers().filter { it.isAuthenticated.first() }.mapTo(mutableSetOf()) { it.providerId }
        val chosen = traktSettings.getWatchProgressSource(profileId).providerId
        var best: Pair<TrackingProviderId?, YearReview>? = null
        for (source in yearSources(chosen, connected)) {
            val review = buildYearReview(plays(source, profileId, year, zone), year, zone)
            if (best == null || review.plays > best.second.plays) best = source to review
            if (review.plays >= YEAR_REVIEW_MIN_PLAYS) break
        }
        val (source, review) = best!!
        if (review.plays < YEAR_REVIEW_MIN_PLAYS) YearReviewPage(review, source, emptyList(), emptyMap())
        else decorate(review, source)
    }

    private suspend fun plays(source: TrackingProviderId?, profileId: Int, year: Int, zone: ZoneId): List<YearPlay> = when (source) {
        null -> watchedItems.getAllItems(profileId).mapNotNull { it.toYearPlay() }
        TrackingProviderId.TRAKT -> traktPlays(LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant())
        else -> trackers.provider(source)?.let { trackerPlays(it) } ?: throw YearSourceUnavailable(source)
    }

    private suspend fun trackerPlays(provider: TrackingProgressProvider): List<YearPlay> {
        val items = withTimeoutOrNull(TRACKER_LOAD_LIMIT_MS) {
            // A failed refresh still leaves what was loaded before; with nothing loaded the wait below gives up.
            try { provider.refresh(TrackingRefreshIntent.AUTOMATIC) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
            provider.remoteProgressLoaded.first { it }
            provider.watchedItems.first()
        } ?: throw YearSourceUnavailable(provider.providerId)
        return items.mapNotNull { it.toYearPlay() }
    }

    private suspend fun traktPlays(since: Instant): List<YearPlay> {
        val plays = mutableListOf<YearPlay>()
        for (page in 1..MAX_PAGES) {
            val response = traktAuth.executeAuthorizedRequest { header ->
                traktApi.getRecentHistory(authorization = header, page = page, limit = PAGE_LIMIT, startAt = since.toString())
            }
            if (response == null || !response.isSuccessful) throw YearSourceUnavailable(TrackingProviderId.TRAKT)
            val items = response.body().orEmpty()
            items.mapNotNullTo(plays) { it.toYearPlay() }
            // Trakt may send fewer than asked for, so its own page count decides when it gives one.
            val pages = response.headers()["X-Pagination-Page-Count"]?.toIntOrNull()
            if (items.isEmpty() || (if (pages != null) page >= pages else items.size < PAGE_LIMIT)) return plays
        }
        return plays
    }

    /** Artwork and genres; on a profile with an age limit, only titles known to fit are named. */
    private suspend fun decorate(review: YearReview, source: TrackingProviderId?): YearReviewPage {
        val shown = (review.titles.take(LOOKED_UP_TITLES) + listOfNotNull(review.first?.title, review.last?.title, review.biggestDay?.topShow))
            .distinctBy { it.key }
        val previews = shown.map { it.toPreview() }
        val gate = ratingLimitGateOrNull(context)
        val limit = gate?.activeLimit()
        val fitting = if (gate == null || limit == null) previews
            else orNull { gate.keepFitting(limit, previews) { it.id to it.apiType } }.orEmpty()
        val allowed = fitting.mapTo(mutableSetOf()) { it.yearKey }
        val safe = if (limit == null) review else review.copy(
            titles = review.titles.filter { it.key in allowed },
            biggestDay = review.biggestDay?.takeIf { it.topShow.key in allowed },
            first = review.first?.takeIf { it.title.key in allowed },
            last = review.last?.takeIf { it.title.key in allowed }
        )
        val settings = tmdbSettings.settings.value
        val looked = if (settings.enabled) orNull { enricher.enrich(fitting, settings) } ?: fitting else fitting
        val byId = looked.associateBy { it.yearKey }
        return YearReviewPage(
            review = safe,
            source = source,
            genres = topGenres(safe.titles.take(LOOKED_UP_TITLES), { byId[it.key]?.genres.orEmpty() }),
            pictures = looked.mapNotNull { item -> item.background?.takeIf(String::isNotBlank)?.let { item.yearKey to it } }.toMap()
        )
    }

    private suspend fun <T> orNull(work: suspend () -> T): T? = try {
        withTimeoutOrNull(LOOKUP_LIMIT_MS) { work() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

internal fun TraktHistoryItemDto.toYearPlay(): YearPlay? {
    val at = watchedAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: return null
    val movie = movie
    val show = show
    return when {
        movie != null -> normalizeContentId(movie.ids).takeIf(String::isNotBlank)?.let { id ->
            YearPlay(id, movie.title?.takeIf(String::isNotBlank) ?: id, true, null, null, at)
        }
        show != null && episode != null -> normalizeContentId(show.ids).takeIf(String::isNotBlank)?.let { id ->
            YearPlay(id, show.title?.takeIf(String::isNotBlank) ?: id, false, episode.season, episode.number, at)
        }
        else -> null
    }
}

private val MetaPreview.yearKey: String get() = "$apiType:$id"

private fun YearTitle.toPreview() = MetaPreview(
    id = contentId,
    type = if (isMovie) ContentType.MOVIE else ContentType.SERIES,
    name = title,
    poster = null,
    posterShape = PosterShape.POSTER,
    background = null,
    logo = null,
    description = null,
    releaseInfo = null,
    imdbRating = null,
    genres = emptyList()
)
