package com.example.telemetry

import com.example.data.ActiveSectorProgress
import com.example.data.CompletedSectorResult
import com.example.data.SectorAlertLevel
import com.example.data.SectorDirection
import com.example.data.SpeedSector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object SectorSpeedEngine {
    private val _activeSector = MutableStateFlow<ActiveSectorProgress?>(null)
    val activeSector: StateFlow<ActiveSectorProgress?> = _activeSector.asStateFlow()

    private val _completedResult = MutableStateFlow<CompletedSectorResult?>(null)
    val completedResult: StateFlow<CompletedSectorResult?> = _completedResult.asStateFlow()

    private val _lastKnownLocation = MutableStateFlow<Pair<Double, Double>?>(null)
    val lastKnownLocation: StateFlow<Pair<Double, Double>?> = _lastKnownLocation.asStateFlow()

    private var trackedSector: SpeedSector? = null
    private var activeRoutePoints: List<Pair<Double, Double>> = emptyList()
    private var entryTimeMs: Long = 0L
    private var accumulatedMeters: Double = 0.0
    private var lastLat: Double? = null
    private var lastLng: Double? = null
    private var isSimMode: Boolean = false

    fun evaluateAlertLevel(averageSpeedKmh: Double, speedLimitKmh: Int): SectorAlertLevel {
        val delta = averageSpeedKmh - speedLimitKmh
        return when {
            delta <= 0.0 -> SectorAlertLevel.SAFE_GREEN
            delta <= 10.0 -> SectorAlertLevel.WARN_YELLOW
            else -> SectorAlertLevel.DANGER_RED_BLUE_FLASH
        }
    }

    fun startManualOrSimulatedSector(
        sector: SpeedSector,
        initialSpeedKmh: Int,
        simulationMode: Boolean
    ) {
        trackedSector = sector
        activeRoutePoints = sector.decodedRoutePoints()
        entryTimeMs = System.currentTimeMillis()
        accumulatedMeters = 0.0
        val startPt = activeRoutePoints.firstOrNull() ?: (sector.startLat to sector.startLng)
        lastLat = startPt.first
        lastLng = startPt.second
        isSimMode = simulationMode
        _completedResult.value = null

        val initialAvg = initialSpeedKmh.toDouble()
        _activeSector.value = ActiveSectorProgress(
            sector = sector,
            currentSpeedKmh = initialSpeedKmh,
            averageSpeedKmh = initialAvg,
            traveledMeters = 0.0,
            remainingMeters = sector.distanceMeters.toDouble(),
            elapsedSeconds = 0L,
            progressFraction = 0f,
            alertLevel = evaluateAlertLevel(initialAvg, sector.speedLimitKmh),
            simulationMode = simulationMode
        )
    }

    fun advanceSimulationStep(
        targetSpeedKmh: Int,
        stepSeconds: Double = 2.0
    ): Pair<Double, Double>? {
        val sector = trackedSector ?: return null
        if (!isSimMode) return null
        val stepMeters = (targetSpeedKmh / 3.6) * stepSeconds
        accumulatedMeters += stepMeters
        val total = sector.distanceMeters.toDouble().coerceAtLeast(100.0)
        val fraction = (accumulatedMeters / total).toFloat().coerceIn(0f, 1f)
        val elapsedSec = ((System.currentTimeMillis() - entryTimeMs) / 1000L).coerceAtLeast(1L)

        val prev = _activeSector.value
        val prevTimeWeighted = if (prev != null && prev.traveledMeters > 0.0 && prev.averageSpeedKmh > 0.1) {
            (prev.traveledMeters / (prev.averageSpeedKmh / 3.6))
        } else 0.0
        val effectiveTimeSec = prevTimeWeighted + stepSeconds
        val avgSpeed = if (effectiveTimeSec > 0.0) (accumulatedMeters / effectiveTimeSec) * 3.6 else targetSpeedKmh.toDouble()
        val level = evaluateAlertLevel(avgSpeed, sector.speedLimitKmh)

        val route = activeRoutePoints.ifEmpty { sector.decodedRoutePoints() }
        val (interpLat, interpLng) = interpolateAlongPolyline(route, fraction)

        if (fraction >= 1f) {
            finishSector(sector, avgSpeed, elapsedSec, simulationMode = true)
        } else {
            _activeSector.value = ActiveSectorProgress(
                sector = sector,
                currentSpeedKmh = targetSpeedKmh,
                averageSpeedKmh = avgSpeed,
                traveledMeters = accumulatedMeters,
                remainingMeters = (total - accumulatedMeters).coerceAtLeast(0.0),
                elapsedSeconds = elapsedSec,
                progressFraction = fraction,
                alertLevel = level,
                simulationMode = true
            )
        }
        return interpLat to interpLng
    }

    fun onRealGpsSample(
        latitude: Double,
        longitude: Double,
        currentSpeedKmh: Int,
        sectors: List<SpeedSector>,
        headingDeg: Double = Double.NaN,
        nowMs: Long = System.currentTimeMillis()
    ) {
        _lastKnownLocation.value = latitude to longitude
        if (isSimMode) return

        val active = trackedSector
        if (active == null) {
            // Directional auto-enter: checks entry gate + heading alignment (and both gates for BIDIRECTIONAL)
            var matchedSector: SpeedSector? = null
            var matchedPoints: List<Pair<Double, Double>> = emptyList()

            for (sector in sectors) {
                val pts = sector.decodedRoutePoints()
                if (pts.size < 2) continue

                val distToStart = haversineMeters(latitude, longitude, pts.first().first, pts.first().second)
                if (distToStart <= 120.0 && headingMatchesEntry(pts, headingDeg, currentSpeedKmh)) {
                    matchedSector = sector
                    matchedPoints = pts
                    break
                }

                if (sector.direction == SectorDirection.BIDIRECTIONAL) {
                    val reversed = pts.reversed()
                    val distToEnd = haversineMeters(latitude, longitude, reversed.first().first, reversed.first().second)
                    if (distToEnd <= 120.0 && headingMatchesEntry(reversed, headingDeg, currentSpeedKmh)) {
                        matchedSector = sector
                        matchedPoints = reversed
                        break
                    }
                }
            }

            if (matchedSector != null) {
                trackedSector = matchedSector
                activeRoutePoints = matchedPoints
                entryTimeMs = nowMs
                accumulatedMeters = 0.0
                lastLat = latitude
                lastLng = longitude
                _completedResult.value = null
                _activeSector.value = ActiveSectorProgress(
                    sector = matchedSector,
                    currentSpeedKmh = currentSpeedKmh,
                    averageSpeedKmh = currentSpeedKmh.toDouble(),
                    traveledMeters = 0.0,
                    remainingMeters = matchedSector.distanceMeters.toDouble(),
                    elapsedSeconds = 0L,
                    progressFraction = 0f,
                    alertLevel = evaluateAlertLevel(currentSpeedKmh.toDouble(), matchedSector.speedLimitKmh),
                    simulationMode = false
                )
            }
            return
        }

        val prevLat = lastLat
        val prevLng = lastLng
        if (prevLat != null && prevLng != null) {
            val deltaM = haversineMeters(prevLat, prevLng, latitude, longitude)
            if (deltaM in 1.0..600.0) {
                accumulatedMeters += deltaM
            }
        }
        lastLat = latitude
        lastLng = longitude

        val route = activeRoutePoints.ifEmpty { active.decodedRoutePoints() }
        val exitGate = route.last()
        val elapsedSec = ((nowMs - entryTimeMs) / 1000L).coerceAtLeast(1L)
        val distanceToEnd = haversineMeters(latitude, longitude, exitGate.first, exitGate.second)
        val total = active.distanceMeters.toDouble().coerceAtLeast(100.0)
        val avgSpeed = if (accumulatedMeters >= 20.0) {
            (accumulatedMeters / elapsedSec) * 3.6
        } else {
            currentSpeedKmh.toDouble()
        }
        val level = evaluateAlertLevel(avgSpeed, active.speedLimitKmh)

        if (distanceToEnd <= 120.0 && accumulatedMeters >= total * 0.4) {
            val finalDistance = maxOf(accumulatedMeters, total)
            val finalAvg = (finalDistance / elapsedSec) * 3.6
            finishSector(active, finalAvg, elapsedSec, simulationMode = false)
        } else if (accumulatedMeters > total * 1.65 && distanceToEnd > 500.0) {
            // Driver likely turned off the sector highway; clear gracefully
            cancelActiveSector()
        } else {
            val progress = ((total - distanceToEnd) / total).toFloat().coerceIn(0f, 0.99f)
            _activeSector.value = ActiveSectorProgress(
                sector = active,
                currentSpeedKmh = currentSpeedKmh,
                averageSpeedKmh = avgSpeed,
                traveledMeters = accumulatedMeters,
                remainingMeters = distanceToEnd,
                elapsedSeconds = elapsedSec,
                progressFraction = progress,
                alertLevel = level,
                simulationMode = false
            )
        }
    }

    private fun headingMatchesEntry(
        orientedPoints: List<Pair<Double, Double>>,
        headingDeg: Double,
        speedKmh: Int
    ): Boolean {
        if (speedKmh < 12 || headingDeg.isNaN() || orientedPoints.size < 2) return true
        val start = orientedPoints.first()
        val lookAheadIdx = orientedPoints.indexOfFirst { pt ->
            haversineMeters(start.first, start.second, pt.first, pt.second) >= 40.0
        }.let { if (it <= 0) orientedPoints.lastIndex else it }
        val target = orientedPoints[lookAheadIdx]
        val sectorBearing = bearingDegrees(start.first, start.second, target.first, target.second)
        return angleDeltaDegrees(headingDeg, sectorBearing) <= 75.0
    }

    private fun finishSector(
        sector: SpeedSector,
        finalAvgKmh: Double,
        elapsedSeconds: Long,
        simulationMode: Boolean
    ) {
        val level = evaluateAlertLevel(finalAvgKmh, sector.speedLimitKmh)
        _completedResult.value = CompletedSectorResult(
            sector = sector,
            finalAverageSpeedKmh = finalAvgKmh,
            deltaFromLimitKmh = finalAvgKmh - sector.speedLimitKmh,
            elapsedSeconds = elapsedSeconds,
            alertLevel = level,
            simulationMode = simulationMode
        )
        trackedSector = null
        activeRoutePoints = emptyList()
        isSimMode = false
        _activeSector.value = null
    }

    fun cancelActiveSector() {
        trackedSector = null
        activeRoutePoints = emptyList()
        isSimMode = false
        _activeSector.value = null
    }

    fun dismissCompletedResult() {
        _completedResult.value = null
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        val deg = Math.toDegrees(atan2(y, x))
        return (deg + 360.0) % 360.0
    }

    fun angleDeltaDegrees(a: Double, b: Double): Double {
        val diff = abs(((a - b + 540.0) % 360.0) - 180.0)
        return diff
    }

    fun polylineDistanceMeters(points: List<Pair<Double, Double>>): Double {
        if (points.size < 2) return 0.0
        var total = 0.0
        for (i in 0 until points.lastIndex) {
            total += haversineMeters(
                points[i].first,
                points[i].second,
                points[i + 1].first,
                points[i + 1].second
            )
        }
        return total
    }

    fun interpolateAlongPolyline(
        points: List<Pair<Double, Double>>,
        fraction: Float
    ): Pair<Double, Double> {
        if (points.isEmpty()) return 54.6872 to 25.2797
        if (points.size == 1 || fraction <= 0f) return points.first()
        if (fraction >= 1f) return points.last()

        val totalDist = polylineDistanceMeters(points)
        if (totalDist <= 0.1) return points.first()

        val targetDist = totalDist * fraction.coerceIn(0f, 1f)
        var traversed = 0.0
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val seg = haversineMeters(a.first, a.second, b.first, b.second)
            if (traversed + seg >= targetDist && seg > 0.0) {
                val localFrac = (targetDist - traversed) / seg
                return (a.first + (b.first - a.first) * localFrac) to
                    (a.second + (b.second - a.second) * localFrac)
            }
            traversed += seg
        }
        return points.last()
    }

    fun downsamplePolyline(
        points: List<Pair<Double, Double>>,
        maxPoints: Int = 180
    ): List<Pair<Double, Double>> {
        if (points.size <= maxPoints || maxPoints < 2) return points
        val result = ArrayList<Pair<Double, Double>>(maxPoints)
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        for (i in 0 until maxPoints - 1) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            result += points[idx]
        }
        result += points.last()
        return result
    }
}
