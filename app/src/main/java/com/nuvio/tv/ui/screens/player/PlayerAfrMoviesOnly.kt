package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.FrameRateMatchingMode
import com.nuvio.tv.data.local.PlayerSettings

/** Fork: an episode of a show, not a film (Movies only for frame rate and resolution matching). */
internal fun PlayerRuntimeController.isEpisodePlayback(): Boolean {
    val type = contentType?.lowercase()
    return type == "series" || type == "tv" || (currentSeason != null && currentEpisode != null)
}

/**
 * Fork: the frame rate matching mode for what is playing. With Movies only on, an episode plays at the TV's
 * current mode: matching is off, which turns resolution matching off with it (it only runs with matching on).
 */
internal fun PlayerRuntimeController.effectiveFrameRateMatchingMode(settings: PlayerSettings): FrameRateMatchingMode =
    if (settings.afrMoviesOnly && isEpisodePlayback()) FrameRateMatchingMode.OFF else settings.frameRateMatchingMode
