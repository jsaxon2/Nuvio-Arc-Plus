@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.yearreview

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.yearreview.YearMoment
import com.nuvio.tv.core.yearreview.YearReviewPage
import com.nuvio.tv.core.yearreview.YearTitle
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.scout.ScoutBackdrop
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.NumberFormat
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

internal enum class YearSlide { OPENING, TOTALS, SHOWS, GENRES, BINGE, MONTHS, FIRST_LAST, SUMMARY }

/** Only the screens this year has something for. */
internal fun yearSlides(page: YearReviewPage): List<YearSlide> = YearSlide.entries.filter { slide ->
    when (slide) {
        YearSlide.SHOWS -> page.review.topShows.isNotEmpty()
        YearSlide.GENRES -> page.genres.isNotEmpty()
        YearSlide.BINGE -> page.review.biggestDay != null
        YearSlide.FIRST_LAST -> page.review.first != null && page.review.last != null
        else -> true
    }
}

/** Fork: Your Year in Review. Left and Right move between the screens, OK goes on, Back leaves. */
@Composable
fun YearReviewScreen(viewModel: YearReviewViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val slides = remember(state) { (state as? YearReviewUiState.Ready)?.let { yearSlides(it.page) }.orEmpty() }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Box(
        Modifier
            .fillMaxSize()
            .background(NuvioTheme.colors.Background)
            .onKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionRight -> if (rtl) -1 else 1
                    Key.DirectionLeft -> if (rtl) 1 else -1
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> 1
                    Key.DirectionUp, Key.DirectionDown -> 0
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                    if (state is YearReviewUiState.Failed) {
                        if (event.key != Key.DirectionLeft && step == 1) viewModel.load()
                    } else if (slides.isNotEmpty()) {
                        index = (index + step).coerceIn(slides.indices)
                    }
                }
                true
            }
            .focusRequester(focus)
            .focusable()
            .semantics(mergeDescendants = true) {}
    ) {
        when (val now = state) {
            YearReviewUiState.Loading -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                LoadingIndicator()
                Text(stringResource(R.string.year_review_loading, viewModel.year.toString()), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextSecondary)
            }
            is YearReviewUiState.TooLittle -> Notice(
                stringResource(R.string.year_review_too_little),
                stringResource(R.string.year_review_too_little_sub, sourceName(now.source), viewModel.year.toString())
            )
            is YearReviewUiState.Failed -> Notice(
                stringResource(R.string.year_review_failed, sourceName(now.source)),
                stringResource(R.string.year_review_failed_sub)
            )
            is YearReviewUiState.Ready -> {
                val at = index.coerceIn(slides.indices)
                ScoutBackdrop(slidePicture(slides[at], now.page), wide = slides[at] == YearSlide.MONTHS)
                AnimatedContent(
                    targetState = slides[at],
                    transitionSpec = { fadeIn(tween(350, delayMillis = 120)) togetherWith fadeOut(tween(150)) },
                    label = "yearSlide",
                    modifier = Modifier.fillMaxSize()
                ) { slide -> Slide(slide, now.page, viewModel.soFar) }
                Row(
                    Modifier.align(Alignment.BottomStart).padding(start = 64.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    slides.indices.forEach { dot ->
                        Box(
                            Modifier
                                .size(width = if (dot == at) 24.dp else 8.dp, height = 8.dp)
                                .background(if (dot == at) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary.copy(alpha = .3f), CircleShape)
                        )
                    }
                }
            }
        }
    }
}

/** The artwork that goes with the words, else the next most watched title that has some. */
private fun slidePicture(slide: YearSlide, page: YearReviewPage): String? {
    val review = page.review
    val own = when (slide) {
        YearSlide.BINGE -> review.biggestDay?.topShow
        YearSlide.FIRST_LAST -> review.last?.title
        else -> null
    }
    own?.let { page.pictures[it.key] }?.let { return it }
    val pictured = review.titles.mapNotNull { page.pictures[it.key] }
    return pictured.getOrNull(slide.ordinal.takeIf { slide != YearSlide.SHOWS && it < pictured.size } ?: 0)
}

@Composable
private fun Slide(slide: YearSlide, page: YearReviewPage, soFar: Boolean) {
    val review = page.review
    Column(
        Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.Center
    ) {
        when (slide) {
            YearSlide.OPENING -> {
                Heading(stringResource(R.string.year_review_title))
                Text(review.year.toString(), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.Secondary)
                Detail(stringResource(if (soFar) R.string.year_review_opening_so_far else R.string.year_review_opening, sourceName(page.source)))
                Detail(stringResource(R.string.year_review_hint))
            }
            YearSlide.TOTALS -> {
                Heading(stringResource(R.string.year_review_totals))
                if (review.movies > 0) Big(review.movies, pluralStringResource(R.plurals.year_review_movies, review.movies))
                if (review.episodes > 0) Big(review.episodes, pluralStringResource(R.plurals.year_review_episodes, review.episodes))
                if (review.shows > 0) Detail(pluralStringResource(R.plurals.year_review_across, review.shows, number(review.shows)))
                Detail(stringResource(R.string.year_review_batches))
            }
            YearSlide.SHOWS -> {
                Heading(stringResource(R.string.year_review_shows))
                review.topShows.take(5).forEachIndexed { place, show -> Ranked(place + 1, show) }
            }
            YearSlide.GENRES -> {
                Heading(stringResource(R.string.year_review_genres))
                page.genres.forEachIndexed { place, genre ->
                    Text(genre, style = if (place == 0) MaterialTheme.typography.displayMedium else MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        color = if (place == 0) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary, maxLines = 1)
                }
                Detail(stringResource(R.string.year_review_genres_from))
            }
            YearSlide.BINGE -> review.biggestDay?.let { day ->
                Heading(stringResource(R.string.year_review_binge))
                Text(date(day.date), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary)
                Big(day.episodes, pluralStringResource(R.plurals.year_review_episodes, day.episodes))
                Detail(stringResource(R.string.year_review_binge_show, day.topShow.title, number(day.topShow.plays)))
            }
            YearSlide.MONTHS -> {
                review.busiestMonth?.let { Heading(stringResource(R.string.year_review_month, monthName(it, TextStyle.FULL_STANDALONE))) }
                Months(review.months, review.busiestMonth)
            }
            YearSlide.FIRST_LAST -> {
                review.first?.let { Heading(stringResource(R.string.year_review_first)); Moment(it) }
                Box(Modifier.height(24.dp))
                review.last?.let { Heading(stringResource(if (soFar) R.string.year_review_latest else R.string.year_review_last)); Moment(it) }
            }
            YearSlide.SUMMARY -> {
                Heading(stringResource(R.string.year_review_summary, review.year.toString()))
                Fact(stringResource(R.string.year_review_fact_watched), listOf(
                    review.movies.takeIf { it > 0 }?.let { number(it) + " " + pluralStringResource(R.plurals.year_review_movies, it) },
                    review.episodes.takeIf { it > 0 }?.let { number(it) + " " + pluralStringResource(R.plurals.year_review_episodes, it) }
                ).filterNotNull().joinToString(" • "))
                review.topShows.firstOrNull()?.let { Fact(stringResource(R.string.year_review_fact_show), it.title) }
                page.genres.firstOrNull()?.let { Fact(stringResource(R.string.year_review_fact_genre), it) }
                review.biggestDay?.let { Fact(stringResource(R.string.year_review_binge), date(it.date)) }
                review.busiestMonth?.let { Fact(stringResource(R.string.year_review_fact_month), monthName(it, TextStyle.FULL_STANDALONE)) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(
    text, style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextSecondary,
    modifier = Modifier.widthIn(max = 620.dp).padding(bottom = 12.dp)
)

@Composable
private fun Detail(text: String) = Text(
    text, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary,
    modifier = Modifier.widthIn(max = 520.dp).padding(top = 12.dp)
)

/** A number that counts up as its screen opens. */
@Composable
private fun Big(value: Int, unit: String) {
    val shown = remember(value) { Animatable(0f) }
    LaunchedEffect(value) { shown.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing)) }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(number((value * shown.value).toInt()), style = MaterialTheme.typography.displayLarge, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.Secondary, maxLines = 1)
        Text(unit, style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextPrimary, maxLines = 1, modifier = Modifier.padding(bottom = 8.dp))
    }
}

@Composable
private fun Ranked(place: Int, show: YearTitle) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(number(place), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.Secondary, modifier = Modifier.width(32.dp))
        Column(Modifier.widthIn(max = 480.dp)) {
            Text(show.title, style = MaterialTheme.typography.titleLarge, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(number(show.plays) + " " + pluralStringResource(R.plurals.year_review_episodes, show.plays), style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        }
    }
}

@Composable
private fun Moment(moment: YearMoment) {
    Text(moment.title.title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 560.dp))
    val episode = if (moment.season != null && moment.episode != null) stringResource(R.string.year_review_episode, moment.season, moment.episode) + " • " else ""
    Text(episode + date(moment.date), style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary)
}

@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = NuvioTheme.colors.TextSecondary)
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = NuvioTheme.colors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 560.dp))
    }
}

@Composable
private fun Months(months: List<Int>, busiest: Int?) {
    val grown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grown.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val most = months.max().coerceAtLeast(1)
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        months.forEachIndexed { index, count ->
            val top = index + 1 == busiest
            Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(number(count), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary, maxLines = 1)
                Box(
                    Modifier
                        .size(width = 30.dp, height = (220f * count / most * grown.value).dp.coerceAtLeast(3.dp))
                        .background(if (top) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextPrimary.copy(alpha = .35f), RoundedCornerShape(6.dp))
                )
                Text(monthName(index + 1, TextStyle.SHORT_STANDALONE), style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    color = if (top) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Notice(title: String, detail: String) = Column(
    Modifier.align(Alignment.Center).widthIn(max = 640.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    Text(title, style = MaterialTheme.typography.headlineSmall, color = NuvioTheme.colors.TextPrimary)
    Text(detail, style = MaterialTheme.typography.bodyLarge, color = NuvioTheme.colors.TextSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun sourceName(source: TrackingProviderId?): String = stringResource(
    when (source) {
        TrackingProviderId.TRAKT -> R.string.trakt_name
        TrackingProviderId.SIMKL -> R.string.simkl_name
        TrackingProviderId.MDBLIST -> R.string.mdblist_name
        TrackingProviderId.FLOPPY -> R.string.floppy_name
        TrackingProviderId.WETRAKR -> R.string.wetrakr_name
        null -> R.string.trakt_watch_progress_source_nuvio
    }
)

private fun number(value: Int): String = NumberFormat.getIntegerInstance().format(value)
private fun date(date: LocalDate): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
private fun monthName(month: Int, style: TextStyle): String = Month.of(month).getDisplayName(style, Locale.getDefault())
