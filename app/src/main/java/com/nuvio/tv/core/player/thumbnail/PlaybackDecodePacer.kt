package com.nuvio.tv.core.player.thumbnail

/**
 * Paces 4K thumbnail decodes during playback so playback comes first. Dropped frames near a decode double the pause
 * between pictures and finally stop the coverage pass, and a stall near a decode stops decoding (one retry). Every window counts only drops since the last pace change.
 */
internal class PlaybackDecodePacer(private val basePaceMs: Long = 4_000L) {
    enum class Event { NONE, SLOWER, FASTER, STOPPED_DROPS, STOPPED_STALL, RESUMED_AFTER_STALL, RESUMED_AFTER_DROPS }

    companion object {
        const val MAX_LEVEL = 2
        const val BURST_WINDOW_MS = 20_000L
        const val BURST_DROPS = 3
        const val SUSTAINED_WINDOW_MS = 60_000L
        const val SUSTAINED_DROPS = 5
        const val STOP_DROPS_PER_MIN = 10
        const val ATTRIBUTION_MS = 20_000L
        const val RECOVER_MS = 120_000L
        const val STALL_RETRY_QUIET_MS = 5L * 60 * 1000
        const val MAX_STALL_STOPS = 2
        /** Uneven seconds near a decode within [UNEVEN_WINDOW_MS] that slow the pace by one level. */
        const val UNEVEN_SECONDS = 3
        const val UNEVEN_WINDOW_MS = 10_000L
        /** A pace that starts at no pause slows to this, then doubles. */
        const val FIRST_STEP_MS = 1_000L
        private const val MAX_DECODE_WINDOWS = 8
        /**
         * Fork: playing time away from any decode that gives the film's own drop rate. Some films drop frames by
         * themselves (a 94 Mbit/s 4K Blu-ray on a Box R: about 200 in 50 min); only drops above that rate near a
         * decode count, and a stop is lifted once the film keeps dropping as much without decodes.
         */
        const val OWN_RATE_MIN_MS = 60_000L
        const val OWN_RATE_WINDOW_MS = 5L * 60 * 1000
        /** Drops near decodes above this share of the film's own rate are the decodes'. */
        const val OWN_RATE_MARGIN = 1.5
        /** A drop stop is lifted when the film's own rate after it reaches this share of the rate that stopped it. */
        const val LIFT_SHARE = 0.5
        const val MAX_DROP_LIFTS = 3
        private const val MAX_TICK_GAP_MS = 5_000L
    }

    /** Fork: (time, ms since the last tick, drops, 1 when near a decode) for ticks outside [excluded] spans. */
    private val ticks = ArrayDeque<LongArray>()
    private var lastTickAt = 0L
    private var dropStoppedAt = 0L
    private var dropStopRatePerMin = 0.0
    var dropLifts = 0
        private set

    /** Drops per minute while playing away from decodes, since [since]; null until [OWN_RATE_MIN_MS] of it. */
    internal fun ownDropsPerMinute(since: Long = Long.MIN_VALUE): Double? {
        var ms = 0L
        var n = 0L
        for (t in ticks) if (t[0] > since && t[3] == 0L) { ms += t[1]; n += t[2] }
        return if (ms < OWN_RATE_MIN_MS) null else n * 60_000.0 / ms
    }

    /** Playing time near decodes since [since]. */
    private fun nearMsSince(since: Long): Long = ticks.filter { it[0] > since && it[3] == 1L }.sumOf { it[1] }

    /** Drops near decodes since [since] that the film's own rate does not account for. */
    private fun excess(counted: Long, since: Long): Long {
        val own = ownDropsPerMinute() ?: return counted
        val expected = own * nearMsSince(since) / 60_000.0 * OWN_RATE_MARGIN
        return (counted - kotlin.math.ceil(expected).toLong()).coerceAtLeast(0L)
    }

    /** 0 = [basePaceMs], each level doubles it. */
    var level = 0
        private set
    /** Pause after each picture. */
    val paceMs: Long get() = basePaceMs shl level

    /** Pause after each picture for a path whose own pace is [baseMs]; 0 stays 0 until frames suffer. */
    fun paceFor(baseMs: Long): Long = when {
        baseMs > 0L -> baseMs shl level
        level == 0 -> 0L
        else -> FIRST_STEP_MS shl (level - 1)
    }

    private val unevenSeconds = ArrayDeque<Long>()

    /**
     * Once a second: [uneven] when that second's frames reached the player tight or late (see [FilmFrameCadence]). [excluded] as for
     * [observeDrops]. Treated like dropped frames, so the pace slows, recovers and finally stops the same way.
     */
    fun observeUneven(nowMs: Long, uneven: Boolean, excluded: Boolean): Event {
        if (uneven && !excluded && nearDecode(nowMs)) {
            unevenSeconds.addLast(nowMs)
            lastCountedDropAt = nowMs
        }
        while (unevenSeconds.isNotEmpty() && nowMs - unevenSeconds.first() > UNEVEN_WINDOW_MS) unevenSeconds.removeFirst()
        if (stoppedByDrops) return Event.NONE
        val recent = unevenSeconds.count { it > levelChangedAt }
        if (recent < UNEVEN_SECONDS) return recover(nowMs)
        val why = "uneven frames in $recent of ${UNEVEN_WINDOW_MS / 1000} s"
        if (level >= MAX_LEVEL) {
            stoppedByDrops = true
            lastNote = why
            return Event.STOPPED_DROPS
        }
        level++
        levelChangedAt = nowMs
        lastNote = why
        return Event.SLOWER
    }
    val levelPaceMs: Long get() = basePaceMs shl level
    var stoppedByDrops = false
        private set
    var stoppedByStall = false
        private set
    var stallStops = 0
        private set
    var countedDrops = 0
        private set
    var ignoredDrops = 0
        private set
    /** Reason for the last event, for the log. */
    var lastNote = ""
        private set

    private var baseline = -1
    private var levelChangedAt = 0L
    private var lastCountedDropAt = 0L
    /** (time, drops) within the last [SUSTAINED_WINDOW_MS]. */
    private val drops = ArrayDeque<LongArray>()
    /** [start, end], end = -1 while decoding. */
    private val decodes = ArrayDeque<LongArray>()
    private var lastStallSeen = 0L
    private var stallStoppedAt = 0L

    /** [settleTarget]: the frame the user settled on, drops do not stop it. */
    fun allows(settleTarget: Boolean): Boolean = !stoppedByStall && (settleTarget || !stoppedByDrops)

    fun decodeStarted(nowMs: Long) {
        decodes.addLast(longArrayOf(nowMs, -1L))
        while (decodes.size > MAX_DECODE_WINDOWS) decodes.removeFirst()
    }

    fun decodeEnded(nowMs: Long) {
        decodes.lastOrNull()?.takeIf { it[1] < 0 }?.set(1, nowMs)
    }

    private fun nearDecode(t: Long): Boolean = decodes.any { w ->
        t >= w[0] && (w[1] < 0 || t - w[1] <= ATTRIBUTION_MS)
    }

    /**
     * [dropped]: the player's cumulative counter, < 0 = unknown. [excluded]: not playing, buffering, or just after a
     * seek or resume.
     */
    fun observeDrops(nowMs: Long, dropped: Int, excluded: Boolean): Event {
        if (dropped < 0) {
            baseline = -1
            return recover(nowMs)
        }
        // The counter restarts from 0 when the video renderer is re-enabled.
        if (baseline < 0 || dropped < baseline) {
            baseline = dropped
            return recover(nowMs)
        }
        val d = dropped - baseline
        baseline = dropped
        val near = nearDecode(nowMs)
        if (!excluded) {
            val dt = if (lastTickAt > 0L) (nowMs - lastTickAt).coerceIn(0L, MAX_TICK_GAP_MS) else 0L
            ticks.addLast(longArrayOf(nowMs, dt, d.toLong(), if (near) 1L else 0L))
            while (ticks.isNotEmpty() && nowMs - ticks.first()[0] > OWN_RATE_WINDOW_MS) ticks.removeFirst()
        }
        lastTickAt = nowMs
        if (d > 0) {
            if (!excluded && near) {
                drops.addLast(longArrayOf(nowMs, d.toLong()))
                countedDrops += d
                lastCountedDropAt = nowMs
            } else {
                ignoredDrops += d
            }
        }
        while (drops.isNotEmpty() && nowMs - drops.first()[0] > SUSTAINED_WINDOW_MS) drops.removeFirst()
        if (stoppedByDrops) return liftDropStop(nowMs)
        val windowStart = maxOf(levelChangedAt, nowMs - SUSTAINED_WINDOW_MS)
        val burstStart = maxOf(levelChangedAt, nowMs - BURST_WINDOW_MS)
        val counted = drops.filter { it[0] > levelChangedAt }.sumOf { it[1] }
        val perMinute = excess(counted, windowStart)
        val ownNote = ownDropsPerMinute()?.let { String.format(java.util.Locale.ROOT, ", the film drops %.1f a minute by itself", it) } ?: ""
        if (perMinute > STOP_DROPS_PER_MIN) {
            stoppedByDrops = true
            stopByDrops(nowMs, counted, windowStart)
            lastNote = "$perMinute dropped frames in ${SUSTAINED_WINDOW_MS / 1000} s$ownNote"
            return Event.STOPPED_DROPS
        }
        val burst = excess(drops.filter { it[0] > levelChangedAt && nowMs - it[0] <= BURST_WINDOW_MS }.sumOf { it[1] }, burstStart)
        val sustained = perMinute
        if (burst > BURST_DROPS || sustained > SUSTAINED_DROPS) {
            val why = if (burst > BURST_DROPS) "$burst dropped frames in ${BURST_WINDOW_MS / 1000} s"
            else "$sustained dropped frames in ${SUSTAINED_WINDOW_MS / 1000} s"
            if (level >= MAX_LEVEL) {
                stoppedByDrops = true
                stopByDrops(nowMs, counted, windowStart)
                lastNote = "$why at ${paceMs / 1000} s$ownNote"
                return Event.STOPPED_DROPS
            }
            level++
            levelChangedAt = nowMs
            lastNote = why
            return Event.SLOWER
        }
        return recover(nowMs)
    }

    private fun stopByDrops(nowMs: Long, counted: Long, since: Long) {
        dropStoppedAt = nowMs
        val nearMs = nearMsSince(since).coerceAtLeast(1_000L)
        dropStopRatePerMin = counted * 60_000.0 / nearMs
    }

    /**
     * Fork: decodes stopped for drops start again (at the slowest pace) once the film, with none of them, drops at least
     * [LIFT_SHARE] of the rate that stopped them: the drops were the film's own, not the decodes'.
     */
    private fun liftDropStop(nowMs: Long): Event {
        if (dropStoppedAt <= 0L || dropLifts >= MAX_DROP_LIFTS) return Event.NONE
        val own = ownDropsPerMinute(since = dropStoppedAt) ?: return Event.NONE
        if (own < dropStopRatePerMin * LIFT_SHARE) return Event.NONE
        stoppedByDrops = false
        dropLifts++
        dropStoppedAt = 0L
        level = MAX_LEVEL
        levelChangedAt = nowMs
        drops.clear()
        lastNote = String.format(java.util.Locale.ROOT,
            "the film drops %.1f frames a minute with no decodes, %.1f with them - its own drops (%d of %d)",
            own, dropStopRatePerMin, dropLifts, MAX_DROP_LIFTS)
        return Event.RESUMED_AFTER_DROPS
    }

    private fun recover(nowMs: Long): Event {
        if (stoppedByDrops || level == 0) return Event.NONE
        if (nowMs - maxOf(lastCountedDropAt, levelChangedAt) < RECOVER_MS) return Event.NONE
        level--
        levelChangedAt = nowMs
        lastNote = "${RECOVER_MS / 1000} s without dropped frames"
        return Event.FASTER
    }

    /** [stallAtMs]: start of the most recent stall, <= 0 = none. Each new stall is judged once. */
    fun observeStall(nowMs: Long, stallAtMs: Long): Event {
        if (stallAtMs > lastStallSeen) {
            lastStallSeen = stallAtMs
            if (!stoppedByStall && stallStops < MAX_STALL_STOPS && nearDecode(stallAtMs)) {
                stallStops++
                stoppedByStall = true
                stallStoppedAt = nowMs
                lastNote = "stall during or within ${ATTRIBUTION_MS / 1000} s after a decode ($stallStops of $MAX_STALL_STOPS)"
                return Event.STOPPED_STALL
            }
        }
        if (stoppedByStall && stallStops < MAX_STALL_STOPS &&
            nowMs - maxOf(stallStoppedAt, lastStallSeen) >= STALL_RETRY_QUIET_MS
        ) {
            stoppedByStall = false
            level = MAX_LEVEL
            levelChangedAt = nowMs
            lastNote = "${STALL_RETRY_QUIET_MS / 60_000} min without a stall - retrying at the slowest pace"
            return Event.RESUMED_AFTER_STALL
        }
        return Event.NONE
    }
}
