package com.byrios.balotaspa.core

import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Server-corrected clock (port of serverTime.ts). The offset comes from the HTTP `Date` header of
 * [TIME_URL]; until the first successful sync [now] equals the device clock.
 */
object ServerTime {
    private const val TIME_URL = "https://www.google.com/generate_204"
    private const val TIMEOUT_MS = 10_000
    private const val SYNC_INTERVAL_MS = 5L * 60 * 1000
    private const val SAMPLES = 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var inFlight: Deferred<Boolean>? = null
    private var periodicJob: Job? = null

    @Volatile
    var offsetMs: Long = 0L
        private set

    /** Device time (epoch ms) of the last successful sync, or null. */
    @Volatile
    var lastSyncAt: Long? = null
        private set

    fun now(): Long = System.currentTimeMillis() + offsetMs

    /** Synchronizes the offset; concurrent calls share the same request. Returns false on failure. */
    suspend fun sync(): Boolean {
        val request = synchronized(lock) {
            inFlight?.takeIf { it.isActive } ?: scope.async { requestSync() }.also { inFlight = it }
        }
        return try {
            request.await()
        } finally {
            synchronized(lock) { if (inFlight === request && request.isCompleted) inFlight = null }
        }
    }

    /** Syncs now and every 5 minutes (like startServerTimeSync). Safe to call more than once. */
    fun startPeriodicSync() {
        synchronized(lock) {
            if (periodicJob?.isActive == true) return
            periodicJob = scope.launch {
                while (isActive) {
                    sync()
                    delay(SYNC_INTERVAL_MS)
                }
            }
        }
    }

    fun stopPeriodicSync() {
        synchronized(lock) {
            periodicJob?.cancel()
            periodicJob = null
        }
    }

    private fun requestSync(): Boolean {
        var best: Pair<Long, Long>? = null
        repeat(SAMPLES) {
            val sample = runCatching { sample() }
                .onFailure { Log.w("BalotasPa", "Server time sync failed: ${it.message}") }
                .getOrNull()
            if (sample != null && (best == null || sample.second < best!!.second)) best = sample
        }
        val chosen = best ?: return false
        offsetMs = chosen.first
        lastSyncAt = System.currentTimeMillis()
        return true
    }

    /** Returns (offset, round-trip time) or null when the response has no usable Date header. */
    private fun sample(): Pair<Long, Long>? {
        val connection = (URL("$TIME_URL?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = false
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            val sentAt = System.currentTimeMillis()
            val code = connection.responseCode
            val receivedAt = System.currentTimeMillis()
            if (code !in 200..299) return null
            val header = connection.getHeaderField("Date") ?: return null
            val serverMs = ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
            // The Date header has 1 s resolution; take the middle of that second.
            val offset = serverMs + 500 - (sentAt + receivedAt) / 2
            return offset to (receivedAt - sentAt)
        } finally {
            connection.disconnect()
        }
    }
}
