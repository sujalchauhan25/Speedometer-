package com.sujal.trainspeed

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.GnssMeasurementRequest
import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Foreground service: reads GPS-only speed + satellite status
 * and pushes it into [TripRepository].
 */
class SpeedService : Service() {

    companion object {
        private const val CHANNEL_ID = "speed_tracking"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, SpeedService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, SpeedService::class.java))
        }
    }

    private lateinit var locationManager: LocationManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var running = false
    private var lastNotificationAt = 0L

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            TripRepository.onLocation(location)
            maybeUpdateNotification()
        }

        override fun onProviderEnabled(provider: String) = TripRepository.setLocationOff(false)
        override fun onProviderDisabled(provider: String) = TripRepository.setLocationOff(true)

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
        }
    }

    private val gnssStatusCallback = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) = handleSatellites(status)
    }

    /** Registering this with full tracking keeps every satellite tracked (no duty cycling). */
    private val measurementsCallback = object : GnssMeasurementsEvent.Callback() {}

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val channel = NotificationChannel(CHANNEL_ID, "Speed tracking", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification("Searching for satellites…"), type)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        startTracking()
        running = true
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startTracking() {
        TripRepository.onTrackingStarted()
        TripRepository.setLocationOff(!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER))

        // GPS_PROVIDER = satellites only (no Wi-Fi / cell tower mixing)
        locationManager.requestLocationUpdates(
            LocationManager.GPS_PROVIDER, 500L, 0f, locationListener, Looper.getMainLooper()
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            locationManager.registerGnssStatusCallback(ContextCompat.getMainExecutor(this), gnssStatusCallback)
        } else {
            @Suppress("DEPRECATION")
            locationManager.registerGnssStatusCallback(gnssStatusCallback, mainHandler)
        }

        // Ask the chip to track all satellites all the time (Android 12+)
        var full = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            full = try {
                val request = GnssMeasurementRequest.Builder().setFullTracking(true).build()
                locationManager.registerGnssMeasurementsCallback(
                    request, ContextCompat.getMainExecutor(this), measurementsCallback
                )
            } catch (e: Exception) {
                false
            }
        }
        TripRepository.setFullTracking(full)
    }

    private fun handleSatellites(status: GnssStatus) {
        // A dual-frequency phone reports L1 and L5 of the same satellite separately,
        // so count unique (constellation, satellite id) pairs.
        val usedByKey = HashMap<Pair<Int, Int>, Boolean>()
        var l5Signals = 0
        for (i in 0 until status.satelliteCount) {
            if (status.getCn0DbHz(i) <= 0f) continue          // not actually heard
            val key = status.getConstellationType(i) to status.getSvid(i)
            val used = status.usedInFix(i)
            usedByKey[key] = (usedByKey[key] == true) || used
            if (used && status.hasCarrierFrequencyHz(i) && status.getCarrierFrequencyHz(i) < 1.3e9f) {
                l5Signals++                                   // L5 / E5a / B2a band (~1176 MHz)
            }
        }
        val groups = usedByKey.entries
            .groupBy { it.key.first }
            .map { (type, list) -> ConstellationCount(constellationName(type), list.size, list.count { it.value }) }
            .sortedWith(compareByDescending<ConstellationCount> { it.used }.thenByDescending { it.visible })

        TripRepository.onSatellites(usedByKey.size, usedByKey.values.count { it }, l5Signals, groups)
    }

    private fun constellationName(type: Int) = when (type) {
        GnssStatus.CONSTELLATION_GPS -> "GPS"
        GnssStatus.CONSTELLATION_GLONASS -> "GLONASS"
        GnssStatus.CONSTELLATION_GALILEO -> "Galileo"
        GnssStatus.CONSTELLATION_BEIDOU -> "BeiDou"
        GnssStatus.CONSTELLATION_IRNSS -> "NavIC"
        GnssStatus.CONSTELLATION_QZSS -> "QZSS"
        GnssStatus.CONSTELLATION_SBAS -> "SBAS"
        else -> "Other"
    }

    private fun buildNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_speed)
            .setContentTitle("Train Speedometer")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun maybeUpdateNotification() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastNotificationAt < 2000) return
        lastNotificationAt = now
        val s = TripRepository.state.value
        val text = String.format(
            Locale.US, "%.0f km/h  ·  %.2f km  ·  max %.0f km/h",
            s.speedKmh, s.distanceM / 1000.0, s.maxKmh
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        if (running) {
            locationManager.removeUpdates(locationListener)
            locationManager.unregisterGnssStatusCallback(gnssStatusCallback)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                locationManager.unregisterGnssMeasurementsCallback(measurementsCallback)
            }
            TripRepository.onTrackingStopped()
            running = false
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
