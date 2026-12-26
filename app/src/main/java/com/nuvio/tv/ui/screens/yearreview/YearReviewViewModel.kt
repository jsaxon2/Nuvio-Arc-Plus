package com.nuvio.tv.ui.screens.yearreview

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.yearreview.YEAR_REVIEW_MIN_PLAYS
import com.nuvio.tv.core.yearreview.YearReviewLoader
import com.nuvio.tv.core.yearreview.YearReviewPage
import com.nuvio.tv.core.yearreview.YearSourceUnavailable
import com.nuvio.tv.core.yearreview.yearToReview
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface YearReviewUiState {
    data object Loading : YearReviewUiState
    data class Ready(val page: YearReviewPage) : YearReviewUiState
    data class TooLittle(val source: TrackingProviderId?) : YearReviewUiState
    data class Failed(val source: TrackingProviderId?) : YearReviewUiState
}

@HiltViewModel
class YearReviewViewModel @Inject constructor(private val loader: YearReviewLoader) : ViewModel() {
    val year: Int = yearToReview(LocalDate.now())
    /** The year is still running, so the page says "so far". */
    val soFar: Boolean = year == LocalDate.now().year

    private val _uiState = MutableStateFlow<YearReviewUiState>(YearReviewUiState.Loading)
    internal val uiState: StateFlow<YearReviewUiState> = _uiState.asStateFlow()

    init { load() }

    fun load() {
        _uiState.value = YearReviewUiState.Loading
        viewModelScope.launch {
            _uiState.value = try {
                val page = loader.load(year, ZoneId.systemDefault())
                if (page.review.plays < YEAR_REVIEW_MIN_PLAYS) YearReviewUiState.TooLittle(page.source) else YearReviewUiState.Ready(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("YearReview", "Could not read the year: ${e.javaClass.simpleName}")
                YearReviewUiState.Failed((e as? YearSourceUnavailable)?.source)
            }
        }
    }
}
