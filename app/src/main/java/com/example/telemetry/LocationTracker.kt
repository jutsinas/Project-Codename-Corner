package com.example.telemetry

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Looper
import android.view.Surface
import android.view.WindowManager
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs
import kotlin.math.roundToInt

data class GpsSample(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Int,
    val speedMps: Double,
    val heading: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

class LocationTracker(context: Context) {
    private val appContext = context.applicationContext
    private val client = LocationServices.getFusedLocationProviderClient(appContext)
    private val sensorManager = appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager

    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(intervalMs: Long = 1000L): Flow<GpsSample> = callbackFlow {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(400L)
            .setMinUpdateDistanceMeters(0f)
            .setWaitForAccurateLocation(false)
            .build()

        var prevLat: Double? = null
        var prevLng: Double? = null
        var prevTimeMs: Long = 0L
        var lastHeading: Double = 0.0

        fun emitLocation(
            lat: Double,
            lng: Double,
            rawSpeedMps: Float?,
            rawBearing: Float?,
            accuracy: Float
        ) {
            val nowMs = System.currentTimeMillis()
            val pLat = prevLat
            val pLng = prevLng
            val dtSec = if (prevTimeMs > 0L) ((nowMs - prevTimeMs) / 1000.0).coerceIn(0.2, 10.0) else 0.0
            val movedMeters = if (pLat != null && pLng != null) {
                SectorSpeedEngine.haversineMeters(pLat, pLng, lat, lng)
            } else 0.0

            val computedSpeedMps = when {
                rawSpeedMps != null && rawSpeedMps >= 0f -> rawSpeedMps.toDouble()
                dtSec > 0.0 && movedMeters in 1.5..200.0 -> movedMeters / dtSec
                else -> 0.0
            }
            val kmh = (computedSpeedMps * 3.6).roundToInt().coerceIn(0, 400)

            val resolvedHeading = when {
                rawBearing != null && computedSpeedMps >= 1.2 -> rawBearing.toDouble()
                pLat != null && pLng != null && movedMeters >= 2.2 -> {
                    SectorSpeedEngine.bearingDegrees(pLat, pLng, lat, lng)
                }
                else -> lastHeading
            }

            if (movedMeters >= 1.5 || prevLat == null) {
                prevLat = lat
                prevLng = lng
                prevTimeMs = nowMs
            }
            lastHeading = resolvedHeading

            trySend(
                GpsSample(
                    latitude = lat,
                    longitude = lng,
                    speedKmh = kmh,
                    speedMps = computedSpeedMps,
                    heading = resolvedHeading,
                    accuracyMeters = accuracy,
                    timestampMs = nowMs
                )
            )
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                emitLocation(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    rawSpeedMps = if (loc.hasSpeed()) loc.speed else null,
                    rawBearing = if (loc.hasBearing()) loc.bearing else null,
                    accuracy = if (loc.hasAccuracy()) loc.accuracy else 15f
                )
            }
        }

        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                emitLocation(
                    lat = loc.latitude,
                    lng = loc.longitude,
                    rawSpeedMps = if (loc.hasSpeed()) loc.speed else null,
                    rawBearing = if (loc.hasBearing()) loc.bearing else null,
                    accuracy = if (loc.hasAccuracy()) loc.accuracy else 20f
                )
            }
        }

        client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        awaitClose { client.removeLocationUpdates(callback) }
    }

    /**
     * Streams smoothed device compass azimuth in degrees [0..360) using hardware Sensor.TYPE_ROTATION_VECTOR
     * (with fallback to accelerometer + magnetic field) so Drive Mode rotates smoothly both by compass
     * orientation at low speeds / turns and by GPS movement vector at driving speeds.
     */
    fun observeCompassAzimuth(): Flow<Double> = callbackFlow {
        val sm = sensorManager
        if (sm == null) {
            awaitClose { }
            return@callbackFlow
        }

        val rotationSensor = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = if (rotationSensor == null) sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) else null
        val magSensor = if (rotationSensor == null) sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) else null

        val rotMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        val gravity = FloatArray(3)
        val geomag = FloatArray(3)
        var hasGravity = false
        var hasGeomag = false
        var filteredAzimuthDeg = Double.NaN
        var lastEmitMs = 0L

        fun currentDisplayRotation(): Int {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    appContext.display?.rotation ?: Surface.ROTATION_0
                } else {
                    @Suppress("DEPRECATION")
                    windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
                }
            } catch (_: Exception) {
                Surface.ROTATION_0
            }
        }

        fun emitAzimuthFromMatrix() {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastEmitMs < 45L) return
            val rotation = currentDisplayRotation()
            val (axisX, axisY) = when (rotation) {
                Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
                Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
                Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
                else -> SensorManager.AXIS_X to SensorManager.AXIS_Z
            }
            val remapped = SensorManager.remapCoordinateSystem(rotMatrix, axisX, axisY, remappedMatrix)
            SensorManager.getOrientation(if (remapped) remappedMatrix else rotMatrix, orientation)
            val rawDeg = ((Math.toDegrees(orientation[0].toDouble()) + 360.0) % 360.0)

            filteredAzimuthDeg = if (filteredAzimuthDeg.isNaN()) {
                rawDeg
            } else {
                val delta = (((rawDeg - filteredAzimuthDeg) + 540.0) % 360.0) - 180.0
                if (abs(delta) < 0.35) return
                ((filteredAzimuthDeg + delta * 0.22 + 360.0) % 360.0)
            }
            lastEmitMs = nowMs
            trySend(filteredAzimuthDeg)
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                        emitAzimuthFromMatrix()
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasGravity = true
                        if (hasGeomag && SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomag)) {
                            emitAzimuthFromMatrix()
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomag, 0, 3)
                        hasGeomag = true
                        if (hasGravity && SensorManager.getRotationMatrix(rotMatrix, null, gravity, geomag)) {
                            emitAzimuthFromMatrix()
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotationSensor != null) {
            sm.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else if (accelSensor != null && magSensor != null) {
            sm.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
            sm.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
        }

        awaitClose {
            sm.unregisterListener(listener)
        }
    }
}
