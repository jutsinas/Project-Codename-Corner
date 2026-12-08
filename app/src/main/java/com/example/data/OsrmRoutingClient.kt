package com.example.data

import android.util.Log
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Keyless OSRM road routing + Nominatim short reverse geocoding client for Waze-style navigation.
 */
object OsrmRoutingClient {
    private const val TAG = "OsrmRoutingClient"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val fastSnapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchDrivingRoute(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double,
        destinationLabel: String,
        stopPin: DestinationPin? = null
    ): Result<NavigationRoute> {
        return fetchDrivingRoutes(
            startLat = startLat,
            startLng = startLng,
            endLat = endLat,
            endLng = endLng,
            destinationLabel = destinationLabel,
            stopPin = stopPin
        ).mapCatching { routes ->
            routes.firstOrNull() ?: throw IllegalStateException("Tuščias maršrutas")
        }
    }

    /**
     * Fetches the primary driving route AND Waze-style alternative routes (plus optional intermediate stop).
     */
    suspend fun fetchDrivingRoutes(
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double,
        destinationLabel: String,
        stopPin: DestinationPin? = null
    ): Result<List<NavigationRoute>> = withContext(Dispatchers.IO) {
        var lastError: Exception? = null
        val coordSegment = if (stopPin != null) {
            String.format(
                Locale.US,
                "%.5f,%.5f;%.5f,%.5f;%.5f,%.5f",
                startLng, startLat,
                stopPin.longitude, stopPin.latitude,
                endLng, endLat
            )
        } else {
            String.format(
                Locale.US,
                "%.5f,%.5f;%.5f,%.5f",
                startLng, startLat,
                endLng, endLat
            )
        }
        val alternativesFlag = if (stopPin == null) "true" else "false"

        for (baseUrl in SelfHostedServerConfig.getOsrmBaseUrls()) {
            try {
                val url = "$baseUrl/route/v1/driving/$coordSegment?overview=full&geometries=geojson&steps=true&alternatives=$alternativesFlag"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                    .header("Accept", "application/json")
                    .build()

                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = IllegalStateException("Maršruto serveris nepasiekiamas (${resp.code})")
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    val root = JSONObject(body)
                    if (root.optString("code") != "Ok") {
                        lastError = IllegalStateException("Kelio maršrutas nerastas")
                        return@use
                    }
                    val routesArr = root.optJSONArray("routes")
                    if (routesArr == null || routesArr.length() == 0) {
                        lastError = IllegalStateException("Tuščias maršrutas")
                        return@use
                    }

                    val parsedRoutes = ArrayList<NavigationRoute>(routesArr.length())
                    for (rIdx in 0 until routesArr.length()) {
                        val routeObj = routesArr.optJSONObject(rIdx) ?: continue
                        val totalDistance = routeObj.optDouble("distance", 0.0)
                        val totalDuration = routeObj.optDouble("duration", 0.0)

                        val coords = routeObj.optJSONObject("geometry")?.optJSONArray("coordinates")
                        val rawPoints = ArrayList<Pair<Double, Double>>(coords?.length() ?: 0)
                        if (coords != null) {
                            for (i in 0 until coords.length()) {
                                val pt = coords.optJSONArray(i) ?: continue
                                if (pt.length() >= 2) {
                                    val lng = pt.optDouble(0, Double.NaN)
                                    val lat = pt.optDouble(1, Double.NaN)
                                    if (!lat.isNaN() && !lng.isNaN()) {
                                        rawPoints += (lat to lng)
                                    }
                                }
                            }
                        }
                        if (rawPoints.size < 2) {
                            rawPoints.clear()
                            rawPoints += (startLat to startLng)
                            if (stopPin != null) rawPoints += (stopPin.latitude to stopPin.longitude)
                            rawPoints += (endLat to endLng)
                        }

                        val stepsList = mutableListOf<RouteStep>()
                        val legSummaries = mutableListOf<String>()
                        val legs = routeObj.optJSONArray("legs")
                        if (legs != null) {
                            for (legIdx in 0 until legs.length()) {
                                val leg = legs.optJSONObject(legIdx) ?: continue
                                val legSum = leg.optString("summary", "").trim()
                                if (legSum.isNotBlank()) legSummaries += legSum
                                val stepsArr = leg.optJSONArray("steps") ?: continue
                                for (i in 0 until stepsArr.length()) {
                                    val s = stepsArr.optJSONObject(i) ?: continue
                                    val maneuver = s.optJSONObject("maneuver") ?: continue
                                    val mType = maneuver.optString("type", "continue")
                                    val mModifier = maneuver.optString("modifier", "")
                                    val exitNum = maneuver.optInt("exit", 0)
                                    val roadName = s.optString("name", "").trim()
                                        .ifBlank { s.optString("ref", "").trim() }
                                    val dist = s.optDouble("distance", 0.0)
                                    val loc = maneuver.optJSONArray("location")
                                    val stepLng = loc?.optDouble(0, endLng) ?: endLng
                                    val stepLat = loc?.optDouble(1, endLat) ?: endLat

                                    stepsList += RouteStep(
                                        instructionLt = formatLithuanianInstruction(mType, mModifier, exitNum, roadName),
                                        roadName = roadName.ifBlank { "Kelias" },
                                        distanceMeters = dist,
                                        maneuverType = mType,
                                        modifier = mModifier,
                                        locationLat = stepLat,
                                        locationLng = stepLng
                                    )
                                }
                            }
                        }

                        val summaryRoadLabel = legSummaries.joinToString(" • ").ifBlank {
                            stepsList
                                .filter { it.roadName.isNotBlank() && it.roadName != "Kelias" }
                                .sortedByDescending { it.distanceMeters }
                                .take(2)
                                .joinToString(" / ") { it.roadName }
                        }.take(54)

                        parsedRoutes += NavigationRoute(
                            destinationLabel = destinationLabel.ifBlank { "Pasirinktas taškas" },
                            destinationLat = endLat,
                            destinationLng = endLng,
                            points = SectorSpeedEngine.downsamplePolyline(rawPoints, maxPoints = 420),
                            totalDistanceMeters = totalDistance,
                            totalDurationSeconds = totalDuration,
                            steps = stepsList,
                            summaryRoadLabel = summaryRoadLabel,
                            stopPin = stopPin
                        )
                    }

                    if (parsedRoutes.isNotEmpty()) {
                        return@withContext Result.success(parsedRoutes)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "OSRM routing mirror $baseUrl failed: ${e.message}")
                lastError = e
            }
        }
        Result.failure(lastError ?: IllegalStateException("Maršruto serveris nepasiekiamas"))
    }

    suspend fun reverseGeocodeShort(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lng)
        for (baseUrl in SelfHostedServerConfig.getNominatimBaseUrls()) {
            try {
                val url = String.format(
                    Locale.US,
                    "%s/reverse?format=jsonv2&lat=%.5f&lon=%.5f&zoom=17&accept-language=lt",
                    baseUrl,
                    lat,
                    lng
                )
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val root = JSONObject(resp.body?.string().orEmpty())
                    val addr = root.optJSONObject("address")
                    val road = addr?.optString("road").orEmpty()
                        .ifBlank { addr?.optString("pedestrian").orEmpty() }
                        .ifBlank { root.optString("name").orEmpty() }
                    val house = addr?.optString("house_number").orEmpty()
                    val city = addr?.optString("city").orEmpty()
                        .ifBlank { addr?.optString("town").orEmpty() }
                        .ifBlank { addr?.optString("village").orEmpty() }
                        .ifBlank { addr?.optString("municipality").orEmpty() }

                    val streetPart = listOfNotNull(
                        road.takeIf { it.isNotBlank() },
                        house.takeIf { it.isNotBlank() }
                    ).joinToString(" ")
                    val combined = listOfNotNull(
                        streetPart.takeIf { it.isNotBlank() },
                        city.takeIf { it.isNotBlank() && it != streetPart }
                    ).joinToString(", ")

                    return@withContext combined.ifBlank {
                        root.optString("display_name", "").split(",").take(2).joinToString(",").trim()
                    }.ifBlank { fallback }.take(64)
                }
            } catch (e: Exception) {
                Log.d(TAG, "Reverse geocode mirror $baseUrl failed: ${e.message}")
            }
        }
        fallback
    }

    /**
     * Keyless Nominatim forward address search scoped to Lithuania for the top navigation search bar.
     */
    suspend fun searchAddressLithuania(query: String): List<AddressSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        for (baseUrl in SelfHostedServerConfig.getNominatimBaseUrls()) {
            try {
                val url = "$baseUrl/search?format=jsonv2&countrycodes=lt&limit=6&addressdetails=1&accept-language=lt&q=$encoded"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val arr = JSONArray(resp.body?.string().orEmpty())
                    val results = ArrayList<AddressSearchResult>(arr.length())
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val lat = obj.optString("lat").toDoubleOrNull() ?: continue
                        val lng = obj.optString("lon").toDoubleOrNull() ?: continue
                        val displayName = obj.optString("display_name", "").trim()
                        val addr = obj.optJSONObject("address")
                        val name = obj.optString("name", "").trim()
                        val road = addr?.optString("road").orEmpty().ifBlank { addr?.optString("pedestrian").orEmpty() }
                        val house = addr?.optString("house_number").orEmpty()
                        val city = addr?.optString("city").orEmpty()
                            .ifBlank { addr?.optString("town").orEmpty() }
                            .ifBlank { addr?.optString("village").orEmpty() }
                            .ifBlank { addr?.optString("municipality").orEmpty() }

                        val streetWithHouse = listOfNotNull(
                            road.takeIf { it.isNotBlank() },
                            house.takeIf { it.isNotBlank() }
                        ).joinToString(" ")

                        val shortTitle = when {
                            name.isNotBlank() && streetWithHouse.isNotBlank() && !name.equals(road, ignoreCase = true) -> name
                            streetWithHouse.isNotBlank() -> streetWithHouse
                            name.isNotBlank() -> name
                            else -> displayName.substringBefore(",").trim().ifBlank { "Adresas" }
                        }.take(60)

                        val subtitleParts = buildList {
                            if (streetWithHouse.isNotBlank() && streetWithHouse != shortTitle) add(streetWithHouse)
                            if (city.isNotBlank() && city != shortTitle) add(city)
                        }
                        val subtitle = subtitleParts.joinToString(", ").ifBlank {
                            displayName.split(",").drop(1).take(2).joinToString(",").trim()
                        }.take(80)

                        results += AddressSearchResult(
                            displayName = displayName.take(120),
                            shortTitle = shortTitle,
                            subtitle = subtitle,
                            lat = lat,
                            lng = lng
                        )
                    }
                    return@withContext results
                }
            } catch (e: Exception) {
                Log.d(TAG, "Address search mirror $baseUrl failed: ${e.message}")
            }
        }
        emptyList()
    }

    /**
     * Snaps a raw GPS coordinate to the nearest drivable road via OSRM nearest API.
     * Returns null if farther than [maxSnapMeters] so parking lots / off-road spots don't warp.
     */
    suspend fun snapToNearestRoad(
        lat: Double,
        lng: Double,
        maxSnapMeters: Double = 35.0
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        for (baseUrl in SelfHostedServerConfig.getOsrmBaseUrls()) {
            try {
                val url = String.format(
                    Locale.US,
                    "%s/nearest/v1/driving/%.5f,%.5f?number=1",
                    baseUrl,
                    lng,
                    lat
                )
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                    .header("Accept", "application/json")
                    .build()
                fastSnapClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val root = JSONObject(resp.body?.string().orEmpty())
                    if (root.optString("code") != "Ok") return@use
                    val wp = root.optJSONArray("waypoints")?.optJSONObject(0) ?: return@use
                    val distMeters = wp.optDouble("distance", Double.MAX_VALUE)
                    if (distMeters > maxSnapMeters) return@withContext null
                    val loc = wp.optJSONArray("location") ?: return@use
                    if (loc.length() < 2) return@use
                    val snappedLng = loc.optDouble(0, Double.NaN)
                    val snappedLat = loc.optDouble(1, Double.NaN)
                    if (snappedLat.isNaN() || snappedLng.isNaN()) return@use
                    return@withContext snappedLat to snappedLng
                }
            } catch (_: Exception) {
                // Try next mirror
            }
        }
        null
    }

    private fun formatLithuanianInstruction(
        type: String,
        modifier: String,
        exitNum: Int,
        roadName: String
    ): String {
        val onto = if (roadName.isNotBlank()) " į $roadName" else ""
        return when (type) {
            "depart" -> if (roadName.isNotBlank()) "Pradėkite važiuoti $roadName" else "Pradėkite kelionę"
            "arrive" -> "Atvykote į tikslą"
            "roundabout", "rotary" -> {
                if (exitNum > 0) "Žiede išvažiuokite $exitNum-u išvažiavimu$onto"
                else "Įvažiuokite į žiedą$onto"
            }
            "exit roundabout", "exit rotary" -> "Išvažiuokite iš žiedo$onto"
            "merge" -> "Įsiliekite į eismą$onto"
            "on ramp", "off ramp" -> when {
                modifier.contains("left") -> "Sukite kairėn į nuvažiavimą$onto"
                modifier.contains("right") -> "Sukite dešinėn į nuvažiavimą$onto"
                else -> "Važiuokite nuvažiavimu$onto"
            }
            "fork" -> when {
                modifier.contains("left") -> "Išsišakojime laikykitės kairės$onto"
                modifier.contains("right") -> "Išsišakojime laikykitės dešinės$onto"
                else -> "Laikykitės krypties$onto"
            }
            else -> when (modifier) {
                "left" -> "Pasukite kairėn$onto"
                "sharp left" -> "Staigiai pasukite kairėn$onto"
                "slight left" -> "Laikykitės kairės$onto"
                "right" -> "Pasukite dešinėn$onto"
                "sharp right" -> "Staigiai pasukite dešinėn$onto"
                "slight right" -> "Laikykitės dešinės$onto"
                "uturn" -> "Apsisukite$onto"
                else -> if (roadName.isNotBlank()) "Važiuokite tiesiai $roadName" else "Važiuokite tiesiai"
            }
        }
    }
}
