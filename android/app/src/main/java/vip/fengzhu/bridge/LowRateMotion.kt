package vip.fengzhu.bridge

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

// One endless Compose animation redraws the screen on every display refresh. Five
// breathing status dots in the list kept more than one CPU core busy (2026-12-26).
// Endless motion therefore moves on a few times a second, on ticks that all users
// share, so any number of dots costs one redraw. The browser page does the same in
// loop-motion.js. Animations that end keep the display's own rate.
internal const val LOW_RATE_TICK_MS = 1000L / 12

internal fun untilNextTick(nowMs: Long): Long = LOW_RATE_TICK_MS - nowMs % LOW_RATE_TICK_MS

/** 0..1, then again from 0. */
internal fun loopPhase(nowMs: Long, periodMs: Int): Float = (nowMs % periodMs) / periodMs.toFloat()

/** Eased from 0 to 1 in [halfMs] and back in the same time. */
internal fun breathPhase(nowMs: Long, halfMs: Int): Float {
    val phase = loopPhase(nowMs, halfMs * 2) * 2f
    return FastOutSlowInEasing.transform(if (phase <= 1f) phase else 2f - phase)
}

/** Read the value only while drawing or placing, so a tick never recomposes. */
@Composable
internal fun rememberLowRateClock(active: Boolean = true): State<Long> {
    val clock = remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner, active) {
        if (active) owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(untilNextTick(SystemClock.uptimeMillis()))
                clock.longValue = SystemClock.uptimeMillis()
            }
        }
    }
    return clock
}
