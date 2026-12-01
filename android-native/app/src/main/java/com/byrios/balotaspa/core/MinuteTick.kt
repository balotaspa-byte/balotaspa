package com.byrios.balotaspa.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/** Milliseconds until 50 ms after the next server-time minute boundary. */
fun millisUntilNextMinute(now: Long = ServerTime.now()): Long = 60_000L - Math.floorMod(now, 60_000L) + 50L

/**
 * Port of useMinuteTick: a counter that increments at the start of every server minute and whenever
 * [refreshKey] changes (pass `AppStore.resumeTick` to refresh when the app returns to the foreground).
 * Read it inside composables that depend on the current time so they recompose.
 */
@Composable
fun rememberMinuteTick(refreshKey: Any? = null): Int {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshKey) {
        tick++
        while (true) {
            delay(millisUntilNextMinute())
            tick++
        }
    }
    return tick
}
