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
        destinationLabel: String
    ): Result<NavigationRoute> = withContext(Dispatchers.IO) {
        try {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f?overview=full&geometries=geojson&steps=true",
                startLng,
                startLat,
                endLng,
                endLat
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .header("Accept", "application/json")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Maršruto serveris nepasiekiamas (${resp.code})")
                    )
                }
                val body = resp.body?.string().orEmpty()
                val root = JSONObject(body)
                if (root.optString("code") != "Ok") {
                    return@withContext Result.failure(IllegalStateException("Kelio maršrutas nerastas"))
                }
                val routes = root.optJSONArray("routes")
                val routeObj = routes?.optJSONObject(0)
                    ?: return@withContext Result.failure(IllegalStateException("Tuščias maršrutas"))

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
                    rawPoints += (endLat to endLng)
                }

                val stepsList = mutableListOf<RouteStep>()
                val legs = routeObj.optJSONArray("legs")
                val firstLeg = legs?.optJSONObject(0)
                val stepsArr = firstLeg?.optJSONArray("steps")
                if (stepsArr != null) {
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

                Result.success(
                    NavigationRoute(
                        destinationLabel = destinationLabel.ifBlank { "Pasirinktas taškas" },
                        destinationLat = endLat,
                        destinationLng = endLng,
                        points = SectorSpeedEngine.downsamplePolyline(rawPoints, maxPoints = 420),
                        totalDistanceMeters = totalDistance,
                        totalDurationSeconds = totalDuration,
                        steps = stepsList
                    )
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "OSRM routing failed", e)
            Result.failure(e)
        }
    }

    suspend fun reverseGeocodeShort(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lng)
        try {
            val url = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.5f&lon=%.5f&zoom=17&accept-language=lt",
                lat,
                lng
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext fallback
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

                combined.ifBlank {
                    root.optString("display_name", "").split(",").take(2).joinToString(",").trim()
                }.ifBlank { fallback }.take(64)
            }
        } catch (e: Exception) {
            Log.d(TAG, "Reverse geocode failed: ${e.message}")
            fallback
        }
    }

    /**
     * Keyless Nominatim forward address search scoped to Lithuania for the top navigation search bar.
     */
    suspend fun searchAddressLithuania(query: String): List<AddressSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        try {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&countrycodes=lt&limit=6&addressdetails=1&accept-language=lt&q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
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
                results
            }
        } catch (e: Exception) {
            Log.d(TAG, "Address search failed: ${e.message}")
            emptyList()
        }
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
        try {
            val url = String.format(
                Locale.US,
                "https://router.project-osrm.org/nearest/v1/driving/%.5f,%.5f?number=1",
                lng,
                lat
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .header("Accept", "application/json")
                .build()
            fastSnapClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val root = JSONObject(resp.body?.string().orEmpty())
                if (root.optString("code") != "Ok") return@withContext null
                val wp = root.optJSONArray("waypoints")?.optJSONObject(0) ?: return@withContext null
                val distMeters = wp.optDouble("distance", Double.MAX_VALUE)
                if (distMeters > maxSnapMeters) return@withContext null
                val loc = wp.optJSONArray("location") ?: return@withContext null
                if (loc.length() < 2) return@withContext null
                val snappedLng = loc.optDouble(0, Double.NaN)
                val snappedLat = loc.optDouble(1, Double.NaN)
                if (snappedLat.isNaN() || snappedLng.isNaN()) return@withContext null
                snappedLat to snappedLng
            }
        } catch (e: Exception) {
            null
        }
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
