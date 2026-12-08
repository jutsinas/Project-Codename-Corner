package com.example.telemetry

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure geometric road-snapping, off-route detection, GPS outlier filtering,
 * and velocity dead-reckoning utilities for smooth Waze-style navigation.
 */
object RoadSnapper {

    private const val METERS_PER_DEG_LAT = 111_320.0

    data class PolylineSnapResult(
        val snappedLat: Double,
        val snappedLng: Double,
        val distanceMeters: Double,
        val segmentBearingDeg: Double,
        val segmentIndex: Int
    )

    /**
     * Projects (lat, lng) orthogonally onto the closest segment of [polyline].
     * Returns null if [polyline] has < 2 points or the closest point is farther than [maxSnapMeters].
     */
    fun snapToPolyline(
        lat: Double,
        lng: Double,
        polyline: List<Pair<Double, Double>>,
        maxSnapMeters: Double = 45.0
    ): PolylineSnapResult? {
        if (polyline.size < 2) return null
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        val metersPerDegLng = METERS_PER_DEG_LAT * cosLat

        var bestDist = Double.MAX_VALUE
        var bestLat = lat
        var bestLng = lng
        var bestBearing = 0.0
        var bestIdx = 0

        for (i in 0 until polyline.size - 1) {
            val (aLat, aLng) = polyline[i]
            val (bLat, bLng) = polyline[i + 1]

            val ax = (aLng - lng) * metersPerDegLng
            val ay = (aLat - lat) * METERS_PER_DEG_LAT
            val bx = (bLng - lng) * metersPerDegLng
            val by = (bLat - lat) * METERS_PER_DEG_LAT

            val abx = bx - ax
            val aby = by - ay
            val abLenSq = abx * abx + aby * aby

            val t = if (abLenSq < 1e-6) {
                0.0
            } else {
                // Vector from A to P (where P is origin 0,0) is (-ax, -ay)
                ((-ax * abx - ay * aby) / abLenSq).coerceIn(0.0, 1.0)
            }

            val projX = ax + t * abx
            val projY = ay + t * aby
            val dist = hypot(projX, projY)

            if (dist < bestDist) {
                bestDist = dist
                bestLat = aLat + t * (bLat - aLat)
                bestLng = aLng + t * (bLng - aLng)
                bestBearing = ((Math.toDegrees(atan2(abx, aby)) % 360.0) + 360.0) % 360.0
                bestIdx = i
            }
        }

        if (bestDist > maxSnapMeters) return null
        return PolylineSnapResult(
            snappedLat = bestLat,
            snappedLng = bestLng,
            distanceMeters = bestDist,
            segmentBearingDeg = bestBearing,
            segmentIndex = bestIdx
        )
    }

    /**
     * Computes exact perpendicular distance (meters) from (lat, lng) to the nearest segment of [polyline].
     */
    fun distanceToPolylineMeters(
        lat: Double,
        lng: Double,
        polyline: List<Pair<Double, Double>>
    ): Double {
        return snapToPolyline(lat, lng, polyline, maxSnapMeters = Double.MAX_VALUE)?.distanceMeters
            ?: Double.MAX_VALUE
    }

    /**
     * Rejects severe GPS multipath glitches / teleports when moving so the car puck never jumps.
     */
    fun isGpsJumpOutlier(
        prevLat: Double,
        prevLng: Double,
        prevTimestampMs: Long,
        newLat: Double,
        newLng: Double,
        newTimestampMs: Long,
        accuracyMeters: Float
    ): Boolean {
        if (prevTimestampMs <= 0L) return false
        val dtSec = ((newTimestampMs - prevTimestampMs) / 1000.0).coerceAtLeast(0.05)
        val distM = SectorSpeedEngine.haversineMeters(prevLat, prevLng, newLat, newLng)
        // Very poor accuracy fix while we already have a recent position
        if (accuracyMeters > 65f && dtSec < 5.0 && distM > 25.0) return true
        // Physically impossible teleport (> 340 km/h ~ 94 m/s) over short delta
        val impliedSpeedMps = distM / dtSec
        if (dtSec < 4.5 && distM > 65.0 && impliedSpeedMps > 94.0) return true
        return false
    }

    /**
     * Dead-reckoning step: projects (lat, lng) forward by [distanceMeters] along [bearingDeg].
     */
    fun projectAlongBearing(
        lat: Double,
        lng: Double,
        bearingDeg: Double,
        distanceMeters: Double
    ): Pair<Double, Double> {
        if (distanceMeters <= 0.01) return lat to lng
        val rad = Math.toRadians(bearingDeg)
        val northMeters = cos(rad) * distanceMeters
        val eastMeters = sin(rad) * distanceMeters
        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        val newLat = (lat + northMeters / METERS_PER_DEG_LAT).coerceIn(-85.0, 85.0)
        val newLng = (lng + eastMeters / (METERS_PER_DEG_LAT * cosLat)).coerceIn(-180.0, 180.0)
        return newLat to newLng
    }

    fun bearingBetweenDeg(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val cosLat = cos(Math.toRadians((lat1 + lat2) * 0.5)).coerceAtLeast(0.1)
        val dx = (lng2 - lng1) * METERS_PER_DEG_LAT * cosLat
        val dy = (lat2 - lat1) * METERS_PER_DEG_LAT
        return ((Math.toDegrees(atan2(dx, dy)) % 360.0) + 360.0) % 360.0
    }

    fun shortestAngleDiffDeg(fromDeg: Double, toDeg: Double): Double {
        var diff = ((toDeg - fromDeg) % 360.0 + 540.0) % 360.0 - 180.0
        if (diff < -180.0) diff += 360.0
        return diff
    }

    fun absAngleDiffDeg(aDeg: Double, bDeg: Double): Double =
        abs(shortestAngleDiffDeg(aDeg, bDeg))

    fun normalizeDeg(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    data class TrajectorySample(
        val lat: Double,
        val lng: Double,
        val timestampMs: Long
    )

    /**
     * Predicts the true driving direction from a multi-point trajectory buffer, GPS course,
     * and optional snapped road segment tangent bearing so the map never spins or wobbles on GPS inaccuracies.
     *
     * - When speed < 6 km/h, preserves [previousHeadingDeg] (prevents stationary/low-speed map spinning).
     * - Uses a baseline vector over 8..32 meters of real travel from [history] to filter out 1-second GPS lateral jitter.
     * - Aligns to the snapped road segment's forward or reverse tangent ([roadSegmentBearingDeg]) when moving along a road.
     * - Applies a turn-rate limiter based on elapsed time so sudden single-sample glitches cannot whip the camera around.
     */
    fun predictDrivingHeadingDeg(
        history: MutableList<TrajectorySample>,
        currentLat: Double,
        currentLng: Double,
        currentTimestampMs: Long,
        rawGpsHeadingDeg: Double,
        speedKmh: Int,
        previousHeadingDeg: Double,
        roadSegmentBearingDeg: Double? = null,
        isBidirectionalRoadSegment: Boolean = true
    ): Double {
        // 1. Update trajectory ring buffer when moved >= 3.2 meters from the last recorded point
        val lastSample = history.lastOrNull()
        if (lastSample == null) {
            history.add(TrajectorySample(currentLat, currentLng, currentTimestampMs))
        } else {
            val movedFromLast = SectorSpeedEngine.haversineMeters(
                lastSample.lat,
                lastSample.lng,
                currentLat,
                currentLng
            )
            if (movedFromLast >= 3.2) {
                history.add(TrajectorySample(currentLat, currentLng, currentTimestampMs))
                while (history.size > 14) {
                    history.removeAt(0)
                }
            }
        }

        // 2. At very low speed (< 6 km/h), freeze the driving heading so GPS noise or car magnetometer interference never spins the map
        if (speedKmh < 6) {
            return normalizeDeg(previousHeadingDeg)
        }

        // 3. Find an anchor point 9..35 meters behind current position for a stable net movement vector
        var trajectoryBearing: Double? = null
        var trajectoryDistMeters = 0.0
        for (i in history.indices.reversed()) {
            val pt = history[i]
            val ageMs = currentTimestampMs - pt.timestampMs
            if (ageMs > 18_000L) break
            val dist = SectorSpeedEngine.haversineMeters(pt.lat, pt.lng, currentLat, currentLng)
            if (dist >= 9.0) {
                trajectoryBearing = bearingBetweenDeg(pt.lat, pt.lng, currentLat, currentLng)
                trajectoryDistMeters = dist
                if (dist >= 16.0) break
            }
        }

        // 4. Blend raw GPS course with multi-meter trajectory vector
        val motionHeading = if (trajectoryBearing != null) {
            val rawDiff = absAngleDiffDeg(trajectoryBearing, rawGpsHeadingDeg)
            if (rawDiff <= 45.0 && speedKmh >= 18) {
                // Blend 65% stable trajectory vector + 35% instantaneous GPS Doppler bearing
                val d = shortestAngleDiffDeg(trajectoryBearing, rawGpsHeadingDeg)
                normalizeDeg(trajectoryBearing + d * 0.35)
            } else {
                // Trust multi-meter net displacement vector over noisy single-point bearing
                trajectoryBearing
            }
        } else if (speedKmh >= 14) {
            rawGpsHeadingDeg
        } else {
            // Haven't moved 9 meters yet at low speed -> keep previous heading steady
            return normalizeDeg(previousHeadingDeg)
        }

        // 5. If snapped to a road segment, align with the road's tangent direction
        val roadAlignedHeading = if (roadSegmentBearingDeg != null && !roadSegmentBearingDeg.isNaN()) {
            val candidateForward = normalizeDeg(roadSegmentBearingDeg)
            val candidateReverse = normalizeDeg(roadSegmentBearingDeg + 180.0)
            val chosenTangent = if (!isBidirectionalRoadSegment) {
                candidateForward
            } else {
                if (absAngleDiffDeg(motionHeading, candidateForward) <= absAngleDiffDeg(motionHeading, candidateReverse)) {
                    candidateForward
                } else {
                    candidateReverse
                }
            }
            val diffToRoad = shortestAngleDiffDeg(motionHeading, chosenTangent)
            if (abs(diffToRoad) <= 52.0) {
                // Lock 72% onto the road centerline tangent so the map stays parallel to the street
                normalizeDeg(motionHeading + diffToRoad * 0.72)
            } else {
                motionHeading
            }
        } else {
            motionHeading
        }

        // 6. Angular turn-rate limiter + deadband against previous heading
        val totalDelta = shortestAngleDiffDeg(previousHeadingDeg, roadAlignedHeading)
        val absDelta = abs(totalDelta)

        // Ignore micro-fluctuations under 3.0 degrees
        if (absDelta < 3.0) {
            return normalizeDeg(previousHeadingDeg)
        }

        // Require at least 11m of confirmed trajectory travel before allowing a U-turn (> 110 deg) flip
        if (absDelta > 110.0 && trajectoryDistMeters < 11.0) {
            return normalizeDeg(previousHeadingDeg + totalDelta.coerceIn(-22.0, 22.0))
        }

        val maxStepDeg = when {
            speedKmh >= 70 -> 28.0
            speedKmh >= 30 -> 42.0
            else -> 55.0
        }
        val clampedStep = totalDelta.coerceIn(-maxStepDeg, maxStepDeg)
        return normalizeDeg(previousHeadingDeg + clampedStep)
    }
}
