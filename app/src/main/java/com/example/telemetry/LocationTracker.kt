package com.example.telemetry

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.roundToInt

data class GpsSample(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Int,
    val heading: Double,
    val timestampMs: Long
)

class LocationTracker(context: Context) {
    private val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(intervalMs: Long = 2500L): Flow<GpsSample> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(1200L)
            .setMinUpdateDistanceMeters(3f)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val kmh = if (loc.hasSpeed()) (loc.speed * 3.6f).roundToInt().coerceIn(0, 400) else 0
                val bearing = if (loc.hasBearing()) loc.bearing.toDouble() else 0.0
                trySend(
                    GpsSample(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        speedKmh = kmh,
                        heading = bearing,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
        }

        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                val kmh = if (loc.hasSpeed()) (loc.speed * 3.6f).roundToInt().coerceIn(0, 400) else 0
                trySend(
                    GpsSample(
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        speedKmh = kmh,
                        heading = if (loc.hasBearing()) loc.bearing.toDouble() else 0.0,
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
        }

        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }
}
