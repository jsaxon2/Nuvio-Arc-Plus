package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * Fork: holding Back on a Home row can jump to the row's last card instead of opening the sidebar.
 * Home says when a row has focus; the activity asks for the jump while it holds the Back key.
 */
object HomeRowEndJump {
    /** The user's setting; off keeps hold-Back opening the sidebar. */
    @Volatile var enabled = false
    /** True while Home has a row focused and can take the jump. */
    val available = mutableStateOf(false)
    /** Bumped once per held Back; Home jumps when it changes. */
    val requests = mutableIntStateOf(0)

    fun request(): Boolean {
        if (!enabled || !available.value) return false
        requests.intValue++
        return true
    }
}
