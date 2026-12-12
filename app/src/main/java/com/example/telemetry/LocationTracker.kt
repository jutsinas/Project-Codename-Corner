package com.example.telemetry

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import com.google.android.gms.location.Granularity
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
            .setMinUpdateIntervalMillis(450L)
            .setMinUpdateDistanceMeters(0f)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setWaitForAccurateLocation(false)
            .build()

        var prevLat: Double? = null
        var prevLng: Double? = null
        var prevFixElapsedNs: Long = 0L
        var prevWallTimeMs: Long = 0L
        var lastGoodGpsMs: Long = 0L
        var lastHeading: Double = 0.0
        var filteredSpeedMps: Double = 0.0
        var hasSpeedState = false
        val recentSpeedWindow = ArrayDeque<Double>(4)

        fun emitLocation(loc: Location, isInitialCachedFix: Boolean) {
            val nowMs = System.currentTimeMillis()
            val fixAgeMs = nowMs - loc.time
            if (isInitialCachedFix && (fixAgeMs < -5000L || fixAgeMs > 6000L)) {
                // Ignore stale lastLocation speed/fix on startup so speedometer doesn't flash an old value
                return
            }

            val accuracy = if (loc.hasAccuracy()) loc.accuracy else 18f
            // Reject sudden coarse Wi-Fi/Cell triangulation jumps when fine GPS was recently active
            if (accuracy > 32f && (nowMs - lastGoodGpsMs) < 7000L) {
                return
            }
            if (accuracy <= 16f) {
                lastGoodGpsMs = nowMs
            }

            val lat = loc.latitude
            val lng = loc.longitude
            val fixElapsedNs = loc.elapsedRealtimeNanos
            val dtSec = when {
                prevFixElapsedNs > 0L && fixElapsedNs > prevFixElapsedNs ->
                    ((fixElapsedNs - prevFixElapsedNs) / 1_000_000_000.0).coerceIn(0.25, 10.0)
                prevWallTimeMs > 0L && nowMs > prevWallTimeMs ->
                    ((nowMs - prevWallTimeMs) / 1000.0).coerceIn(0.25, 10.0)
                else -> 0.0
            }

            // Deduplicate near-simultaneous fused callbacks (< 220ms apart)
            if (prevFixElapsedNs > 0L && fixElapsedNs > prevFixElapsedNs &&
                (fixElapsedNs - prevFixElapsedNs) < 220_000_000L
            ) {
                return
            }

            val pLat = prevLat
            val pLng = prevLng
            val movedMeters = if (pLat != null && pLng != null) {
                SectorSpeedEngine.haversineMeters(pLat, pLng, lat, lng)
            } else 0.0

            val hasDoppler = loc.hasSpeed() && !isInitialCachedFix
            val rawDopplerMps = if (hasDoppler) loc.speed.toDouble().coerceAtLeast(0.0) else null
            val speedAccMps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && loc.hasSpeedAccuracy()) {
                loc.speedAccuracyMetersPerSecond.toDouble().coerceAtLeast(0.1)
            } else {
                1.5
            }

            val geomSpeedMps = if (pLat != null && pLng != null && dtSec >= 0.35 && movedMeters <= 95.0 * dtSec) {
                movedMeters / dtSec
            } else {
                null
            }

            // Stationary deadzone: eliminate false 3-10 km/h speed jitter when parked or stopped at traffic lights
            val noiseFloorMeters = maxOf(1.6, accuracy * 0.24)
            val isStationary = (rawDopplerMps != null && rawDopplerMps < 0.72 && (geomSpeedMps == null || geomSpeedMps < 1.35)) ||
                (rawDopplerMps == null && movedMeters < noiseFloorMeters) ||
                (dtSec >= 0.7 && movedMeters < 0.85 && (rawDopplerMps == null || rawDopplerMps < 1.15))

            val fusedInstantSpeedMps = when {
                isStationary -> 0.0
                rawDopplerMps != null && geomSpeedMps != null -> {
                    when {
                        // Fused callback sometimes reports 0.0 Doppler on a secondary provider while car is moving
                        rawDopplerMps < 0.4 && geomSpeedMps > 3.2 && accuracy <= 15f && filteredSpeedMps > 2.5 -> {
                            geomSpeedMps * 0.75 + filteredSpeedMps * 0.25
                        }
                        // Doppler spike far above physical distance traveled over a clean >= 0.7s interval
                        dtSec >= 0.7 && accuracy <= 14f && abs(rawDopplerMps - geomSpeedMps) > maxOf(4.2, speedAccMps * 2.2) -> {
                            // Blend toward geometric displacement speed to suppress single-sample multipath spikes
                            rawDopplerMps * 0.42 + geomSpeedMps * 0.58
                        }
                        // High-confidence GNSS Doppler (most accurate real-time vehicle speed sensor)
                        speedAccMps <= 1.6 && accuracy <= 16f -> {
                            rawDopplerMps * 0.84 + geomSpeedMps * 0.16
                        }
                        else -> {
                            rawDopplerMps * 0.65 + geomSpeedMps * 0.35
                        }
                    }
                }
                rawDopplerMps != null -> rawDopplerMps
                geomSpeedMps != null && accuracy <= 22f -> geomSpeedMps
                else -> if (hasSpeedState && dtSec < 2.0) filteredSpeedMps * 0.8 else 0.0
            }

            // Vehicle physics acceleration & deceleration limiter (prevents impossible 1-second jumps)
            val physicsBoundedMps = if (hasSpeedState && dtSec > 0.0 && !isStationary) {
                val maxAccelStep = 5.4 * dtSec // ~19.4 km/h per second max acceleration
                val maxDecelStep = 8.8 * dtSec // ~31.6 km/h per second max hard braking
                fusedInstantSpeedMps.coerceIn(
                    (filteredSpeedMps - maxDecelStep).coerceAtLeast(0.0),
                    filteredSpeedMps + maxAccelStep
                )
            } else {
                fusedInstantSpeedMps
            }

            // Short 3-sample median-weighted stabilizer + adaptive EMA
            if (isStationary) {
                recentSpeedWindow.clear()
                filteredSpeedMps = if (filteredSpeedMps < 1.1) 0.0 else filteredSpeedMps * 0.32
                if (filteredSpeedMps < 0.65) filteredSpeedMps = 0.0
            } else {
                if (recentSpeedWindow.size >= 3) {
                    recentSpeedWindow.removeFirst()
                }
                recentSpeedWindow.addLast(physicsBoundedMps)
                val medianMps = if (recentSpeedWindow.size == 3) {
                    val s = recentSpeedWindow.sorted()
                    s[1] * 0.45 + physicsBoundedMps * 0.55
                } else {
                    physicsBoundedMps
                }

                if (!hasSpeedState) {
                    filteredSpeedMps = medianMps
                    hasSpeedState = true
                } else {
                    val deltaMps = abs(medianMps - filteredSpeedMps)
                    val alpha = when {
                        // Fast response during real acceleration or braking
                        deltaMps >= 2.2 -> 0.68
                        deltaMps >= 1.0 -> 0.52
                        // Smooth, rock-steady readout while cruising at constant speed
                        else -> 0.34
                    }
                    filteredSpeedMps += (medianMps - filteredSpeedMps) * alpha
                }
            }

            val cleanSpeedMps = if (filteredSpeedMps < 0.55) 0.0 else filteredSpeedMps
            val kmh = (cleanSpeedMps * 3.6).roundToInt().coerceIn(0, 380)

            val rawBearing = if (loc.hasBearing()) loc.bearing else null
            val resolvedHeading = when {
                rawBearing != null && cleanSpeedMps >= 1.3 -> rawBearing.toDouble()
                pLat != null && pLng != null && movedMeters >= 2.2 -> {
                    SectorSpeedEngine.bearingDegrees(pLat, pLng, lat, lng)
                }
                else -> lastHeading
            }

            prevLat = lat
            prevLng = lng
            prevFixElapsedNs = if (fixElapsedNs > 0L) fixElapsedNs else SystemClock.elapsedRealtimeNanos()
            prevWallTimeMs = nowMs
            lastHeading = resolvedHeading

            trySend(
                GpsSample(
                    latitude = lat,
                    longitude = lng,
                    speedKmh = kmh,
                    speedMps = cleanSpeedMps,
                    heading = resolvedHeading,
                    accuracyMeters = accuracy,
                    timestampMs = nowMs
                )
            )
        }

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                emitLocation(loc = loc, isInitialCachedFix = false)
            }
        }

        client.lastLocation.addOnSuccessListener { loc ->
            if (loc != null) {
                emitLocation(loc = loc, isInitialCachedFix = true)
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
