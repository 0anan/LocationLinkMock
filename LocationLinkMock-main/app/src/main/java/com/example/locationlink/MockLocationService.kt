package com.example.locationlink

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.*
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat

class MockLocationService : Service() {

    private lateinit var lm: LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
    private val active = mutableListOf<String>()
    private var lat = 0.0
    private var lng = 0.0

    private val pusher = object : Runnable {
        override fun run() {
            var ok = true
            active.toList().forEach { if (!push(it)) ok = false }
            // If a push failed (provider got dropped), rebuild providers once and carry on.
            if (!ok) {
                Log.w(TAG, "push failed, rebuilding providers")
                if (!setupProviders(showError = false)) {
                    stopSelf()
                    return
                }
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lat = intent?.getDoubleExtra("lat", 0.0) ?: 0.0
        lng = intent?.getDoubleExtra("lng", 0.0) ?: 0.0
        curLat = lat
        curLng = lng
        error = null

        // Calling startForeground again with the same id just refreshes the notification text
        // (this also happens when a new link is set while the service is already running).
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        else startForeground(1, n)

        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        handler.removeCallbacks(pusher)

        // Only build the test providers if they don't exist yet. When the person pastes a new
        // link while running we keep the same providers and just change the coordinates, because
        // removing and re-adding them makes apps like Google Maps stop listening.
        if (active.size != providers.size) {
            if (!setupProviders(showError = true)) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        running = true
        handler.post(pusher)
        return START_NOT_STICKY
    }

    private fun setupProviders(showError: Boolean): Boolean {
        clearProviders()
        try {
            for (p in providers) {
                try { lm.removeTestProvider(p) } catch (_: Exception) {}
                lm.addTestProvider(p, false, false, false, false, true, true, true,
                    Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
                lm.setTestProviderEnabled(p, true)
                active.add(p)
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "not the mock location app", e)
            error = "Select Location Link as the mock location app (Developer options)"
            clearProviders()
            if (showError) {
                Toast.makeText(this, "Select this app as the mock location app first", Toast.LENGTH_LONG).show()
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {}
            }
            return false
        } catch (e: Exception) {
            Log.e(TAG, "addTestProvider failed", e)
            error = "Mock location failed: ${e.message}"
            clearProviders()
            if (showError)
                Toast.makeText(this, "Mock location failed: ${e.message}", Toast.LENGTH_LONG).show()
            return false
        }
        return true
    }

    private fun push(provider: String): Boolean {
        val loc = Location(provider).apply {
            latitude = lat
            longitude = lng
            altitude = 0.0
            accuracy = 5f
            speed = 0f
            bearing = 0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (Build.VERSION.SDK_INT >= 26) {
                verticalAccuracyMeters = 5f
                speedAccuracyMetersPerSecond = 1f
                bearingAccuracyDegrees = 10f
            }
        }
        return try {
            lm.setTestProviderLocation(provider, loc)
            true
        } catch (e: Exception) {
            Log.w(TAG, "setTestProviderLocation failed for $provider", e)
            false
        }
    }

    private fun clearProviders() {
        if (!::lm.isInitialized) return
        active.forEach { try { lm.removeTestProvider(it) } catch (_: Exception) {} }
        active.clear()
    }

    private fun buildNotification(): Notification {
        val ch = "mock_loc"
        // Notification channels exist only on Android 8.0 (API 26) and newer.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(ch, "Mock location", NotificationManager.IMPORTANCE_LOW))
        }
        return NotificationCompat.Builder(this, ch)
            .setContentTitle("Mock location active")
            .setContentText("%.5f, %.5f".format(lat, lng))
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(pusher)
        clearProviders()
        super.onDestroy()
    }

    override fun onBind(i: Intent?): IBinder? = null

    companion object {
        private const val TAG = "LocationLink"
        // Read by MainActivity to show whether the mock is really ON.
        @Volatile var running = false
        @Volatile var curLat = 0.0
        @Volatile var curLng = 0.0
        @Volatile var error: String? = null
    }
}
