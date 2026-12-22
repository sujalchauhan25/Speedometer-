package com.sujal.trainspeed

import android.location.Location
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Satellites of one system (GPS, NavIC, Galileo ...) */
data class ConstellationCount(val name: String, val visible: Int, val used: Int)

/** Everything the screen shows. */
data class SpeedState(
    val tracking: Boolean = false,
    val hasFix: Boolean = false,
    val locationOff: Boolean = false,
    val speedKmh: Float = 0f,
    val speedAccuracyKmh: Float? = null,
    val maxKmh: Float = 0f,
    val distanceM: Double = 0.0,
    val elapsedMs: Long = 0L,
    val satVisible: Int = 0,
    val satUsed: Int = 0,
    val l5Used: Int = 0,
    val fullTracking: Boolean = false,
    val constellations: List<ConstellationCount> = emptyList(),
) {
    /** Average over the whole trip time (stops included). */
    val avgKmh: Float
        get() = if (elapsedMs > 0) (distanceM / (elapsedMs / 1000.0) * 3.6).toFloat() else 0f
}

/**
 * Single source of truth shared by the service (writes) and the UI (reads).
 * All calls happen on the main thread.
 */
object TripRepository {

    /** Below this (m/s ≈ 1.4 km/h) the train is treated as standing still. */
    private const val STOP_THRESHOLD_MS = 0.4f

    /** A speed reading is trusted for "max speed" only if its error is below this (m/s). */
    private const val MAX_TRUSTED_SPEED_ERROR_MS = 1.5f

    /** No GPS update for this long = fix lost. */
    private const val FIX_TIMEOUT_MS = 3000L

    /** Gaps longer than this use straight-line distance instead of speed × time. */
    private const val MAX_INTEGRATION_GAP_S = 5.0

    private val _state = MutableStateFlow(SpeedState())
    val state: StateFlow<SpeedState> = _state.asStateFlow()

    private var prevLocation: Location? = null
    private var prevSpeed = 0f
    private var accumulatedMs = 0L
    private var segmentStart: Long? = null
    private var lastFixAt = 0L

    private fun elapsedNow(now: Long) = accumulatedMs + (segmentStart?.let { now - it } ?: 0L)

    fun onTrackingStarted() {
        prevLocation = null
        segmentStart = null
        _state.update { it.copy(tracking = true, hasFix = false) }
    }

    fun onTrackingStopped() {
        segmentStart?.let { accumulatedMs += SystemClock.elapsedRealtime() - it }
        segmentStart = null
        prevLocation = null
        _state.update {
            it.copy(
                tracking = false, hasFix = false, speedKmh = 0f, speedAccuracyKmh = null,
                elapsedMs = accumulatedMs, satVisible = 0, satUsed = 0, l5Used = 0,
                constellations = emptyList(),
            )
        }
    }

    fun reset() {
        prevLocation = null
        prevSpeed = 0f
        accumulatedMs = 0L
        segmentStart = null
        _state.update { it.copy(maxKmh = 0f, distanceM = 0.0, elapsedMs = 0L) }
    }

    fun onLocation(loc: Location) {
        val now = SystemClock.elapsedRealtime()
        if (segmentStart == null) segmentStart = now   // trip clock starts at first fix
        lastFixAt = now

        // Doppler speed from the GNSS chip (m/s)
        val raw = if (loc.hasSpeed()) loc.speed else 0f
        val speedError = if (loc.hasSpeedAccuracy()) loc.speedAccuracyMetersPerSecond else null
        val speed = if (raw < STOP_THRESHOLD_MS) 0f else raw

        // Distance: trapezoid rule on speed (smoother than position jumps)
        var addM = 0.0
        prevLocation?.let { p ->
            val dt = (loc.elapsedRealtimeNanos - p.elapsedRealtimeNanos) / 1e9
            if (dt > 0 && dt <= MAX_INTEGRATION_GAP_S) {
                addM = (prevSpeed + speed) / 2.0 * dt
            } else if (dt > MAX_INTEGRATION_GAP_S && loc.accuracy < 30f && p.accuracy < 30f) {
                addM = p.distanceTo(loc).toDouble()      // after a tunnel / signal gap
            }
        }
        prevLocation = loc
        prevSpeed = speed

        val kmh = speed * 3.6f
        val trustedForMax = speedError == null || speedError <= MAX_TRUSTED_SPEED_ERROR_MS

        _state.update { s ->
            s.copy(
                hasFix = true,
                speedKmh = kmh,
                speedAccuracyKmh = speedError?.times(3.6f),
                distanceM = s.distanceM + addM,
                maxKmh = if (trustedForMax && kmh > s.maxKmh) kmh else s.maxKmh,
                elapsedMs = elapsedNow(now),
            )
        }
    }

    fun onSatellites(visible: Int, used: Int, l5Used: Int, groups: List<ConstellationCount>) {
        _state.update { it.copy(satVisible = visible, satUsed = used, l5Used = l5Used, constellations = groups) }
    }

    fun setLocationOff(off: Boolean) = _state.update { it.copy(locationOff = off) }

    fun setFullTracking(on: Boolean) = _state.update { it.copy(fullTracking = on) }

    /** Called every second by the UI: advances the trip clock and detects lost fix. */
    fun tick() {
        val now = SystemClock.elapsedRealtime()
        _state.update { s ->
            val fix = s.tracking && lastFixAt > 0 && now - lastFixAt < FIX_TIMEOUT_MS
            s.copy(elapsedMs = elapsedNow(now), hasFix = fix)
        }
    }
}
