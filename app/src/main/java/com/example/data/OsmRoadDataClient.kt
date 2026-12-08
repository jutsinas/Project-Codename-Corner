package com.example.data

import android.util.Log
import com.example.telemetry.RoadSnapper
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Keyless OpenStreetMap / Overpass client providing:
 * 1. Automatic road speed limits matching openmap.lt / speed.openmap.lt OSM maxspeed tags.
 * 2. Automotive POIs: self-service & automatic car washes, fuel stations, parking & rest areas.
 */
object OsmRoadDataClient {
    private const val TAG = "OsmRoadDataClient"
    private val OVERPASS_ENDPOINTS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private val drivableHighways = setOf(
        "motorway", "motorway_link",
        "trunk", "trunk_link",
        "primary", "primary_link",
        "secondary", "secondary_link",
        "tertiary", "tertiary_link",
        "unclassified", "residential",
        "living_street", "road", "service"
    )

    private data class CachedRoadSegment(
        val points: List<Pair<Double, Double>>,
        val limitKmh: Int,
        val roadName: String,
        val isEstimated: Boolean,
        val highway: String
    )

    @Volatile
    private var cachedRoadSegments: List<CachedRoadSegment> = emptyList()

    data class CachedRoadSnapResult(
        val lat: Double,
        val lng: Double,
        val segmentBearingDeg: Double
    )

    /**
     * Synchronously snaps [lat], [lng] onto the nearest cached road polyline and resolves its speed limit
     * and road tangent bearing with 0 ms latency on every GPS sample—even when no route is set!
     */
    fun snapAndResolveSpeedFromCache(
        lat: Double,
        lng: Double,
        maxSnapMeters: Double = 36.0
    ): Pair<CachedRoadSnapResult?, RoadSpeedInfo?> {
        val segments = cachedRoadSegments
        if (segments.isEmpty()) return null to null

        var bestSnap: CachedRoadSnapResult? = null
        var bestSnapDist = Double.MAX_VALUE
        var bestSpeedInfo: RoadSpeedInfo? = null
        var bestSpeedScore = Double.MAX_VALUE

        for (seg in segments) {
            if (seg.points.size < 2) continue
            val snap = RoadSnapper.snapToPolyline(
                lat = lat,
                lng = lng,
                polyline = seg.points,
                maxSnapMeters = 60.0
            ) ?: continue
            if (snap.distanceMeters < bestSnapDist) {
                bestSnapDist = snap.distanceMeters
                bestSnap = CachedRoadSnapResult(
                    lat = snap.snappedLat,
                    lng = snap.snappedLng,
                    segmentBearingDeg = snap.segmentBearingDeg
                )
            }
            val explicitBonus = if (!seg.isEstimated) 0.0 else 18.0
            val servicePenalty = if (seg.highway == "service") 65.0 else 0.0
            val score = snap.distanceMeters + explicitBonus + servicePenalty
            if (snap.distanceMeters <= 48.0 && score < bestSpeedScore) {
                bestSpeedScore = score
                bestSpeedInfo = RoadSpeedInfo(
                    limitKmh = seg.limitKmh,
                    roadName = seg.roadName,
                    isEstimated = seg.isEstimated
                )
            }
        }

        val finalSnap = if (bestSnapDist <= maxSnapMeters) bestSnap else null
        return finalSnap to bestSpeedInfo
    }

    suspend fun fetchRoadSpeedLimit(lat: Double, lng: Double): RoadSpeedInfo? = withContext(Dispatchers.IO) {
        val query = String.format(
            Locale.US,
            "[out:json][timeout:6];way(around:160,%.5f,%.5f)[highway];out tags geom 28;",
            lat,
            lng
        )
        val json = executeOverpass(query) ?: return@withContext snapAndResolveSpeedFromCache(lat, lng).second
        val elements = json.optJSONArray("elements") ?: return@withContext snapAndResolveSpeedFromCache(lat, lng).second

        var bestCandidate: RoadSpeedInfo? = null
        var bestScore = Double.MAX_VALUE
        val parsedSegments = ArrayList<CachedRoadSegment>(elements.length())

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            val tags = el.optJSONObject("tags") ?: continue
            val highway = tags.optString("highway", "").lowercase(Locale.ROOT)
            if (highway !in drivableHighways) continue

            val explicitLimit = parseMaxSpeedTag(tags.optString("maxspeed", ""))
                ?: parseMaxSpeedTag(tags.optString("maxspeed:forward", ""))
                ?: parseMaxSpeedTag(tags.optString("maxspeed:backward", ""))
            val fallbackLimit = defaultLithuaniaLimitForHighway(highway)
            val limit = explicitLimit ?: fallbackLimit ?: continue

            val roadName = listOfNotNull(
                tags.optString("ref").takeIf { it.isNotBlank() },
                tags.optString("name").takeIf { it.isNotBlank() }
            ).joinToString(" • ")

            val geomArr = el.optJSONArray("geometry")
            val pts = ArrayList<Pair<Double, Double>>(geomArr?.length() ?: 0)
            if (geomArr != null) {
                for (gIdx in 0 until geomArr.length()) {
                    val gObj = geomArr.optJSONObject(gIdx) ?: continue
                    val gLat = gObj.optDouble("lat", Double.NaN)
                    val gLng = gObj.optDouble("lon", Double.NaN)
                    if (!gLat.isNaN() && !gLng.isNaN()) {
                        pts += (gLat to gLng)
                    }
                }
            }

            if (pts.size >= 2) {
                parsedSegments += CachedRoadSegment(
                    points = pts,
                    limitKmh = limit,
                    roadName = roadName,
                    isEstimated = explicitLimit == null,
                    highway = highway
                )
            }

            val dist = if (pts.size >= 2) {
                RoadSnapper.distanceToPolylineMeters(lat, lng, pts)
            } else {
                val center = el.optJSONObject("center")
                if (center != null) {
                    SectorSpeedEngine.haversineMeters(
                        lat,
                        lng,
                        center.optDouble("lat", lat),
                        center.optDouble("lon", lng)
                    )
                } else {
                    25.0
                }
            }

            // Prefer explicit maxspeed tags and primary/trunk/motorway roads over tiny service lanes
            val explicitBonus = if (explicitLimit != null) 0.0 else 22.0
            val servicePenalty = if (highway == "service") 90.0 else 0.0
            val score = dist + explicitBonus + servicePenalty

            if (score < bestScore) {
                bestScore = score
                bestCandidate = RoadSpeedInfo(
                    limitKmh = limit,
                    roadName = roadName,
                    isEstimated = explicitLimit == null
                )
            }
        }
        if (parsedSegments.isNotEmpty()) {
            cachedRoadSegments = parsedSegments
        }
        bestCandidate
    }

    /**
     * Batch-resolves OpenStreetMap / openmap.lt `maxspeed` values for KTVIS speed sectors.
     * Queries drivable highway ways around sector midpoints in compact Overpass batches and matches each
     * sector midpoint to its closest primary/trunk/motorway/regional road segment.
     */
    suspend fun fetchBatchSectorSpeedLimits(
        sectorMidpoints: List<Pair<String, Pair<Double, Double>>>
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (sectorMidpoints.isEmpty()) return@withContext emptyMap()
        val result = HashMap<String, Int>(sectorMidpoints.size)

        // Process in chunks of 45 midpoints per Overpass request so queries stay small and fast
        for (chunk in sectorMidpoints.chunked(45)) {
            val unionWays = chunk.joinToString("\n") { (_, latLng) ->
                String.format(
                    Locale.US,
                    "way(around:40,%.5f,%.5f)[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential)$\"];",
                    latLng.first,
                    latLng.second
                )
            }
            val query = "[out:json][timeout:10];(\n$unionWays\n);out tags center;"
            val json = executeOverpass(query) ?: continue
            val elements = json.optJSONArray("elements") ?: continue

            data class WaySample(
                val lat: Double,
                val lng: Double,
                val limitKmh: Int,
                val hasExplicitMaxSpeed: Boolean,
                val highway: String
            )

            val ways = ArrayList<WaySample>(elements.length())
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val center = el.optJSONObject("center") ?: continue
                val wLat = center.optDouble("lat", Double.NaN)
                val wLng = center.optDouble("lon", Double.NaN)
                if (wLat.isNaN() || wLng.isNaN()) continue

                val highway = tags.optString("highway", "").lowercase(Locale.ROOT)
                val explicitLimit = parseMaxSpeedTag(tags.optString("maxspeed", ""))
                    ?: parseMaxSpeedTag(tags.optString("maxspeed:forward", ""))
                    ?: parseMaxSpeedTag(tags.optString("maxspeed:backward", ""))
                val fallbackLimit = defaultLithuaniaLimitForHighway(highway)
                val limit = explicitLimit ?: fallbackLimit ?: continue

                ways += WaySample(
                    lat = wLat,
                    lng = wLng,
                    limitKmh = limit,
                    hasExplicitMaxSpeed = explicitLimit != null,
                    highway = highway
                )
            }

            for ((sectorId, mid) in chunk) {
                var bestLimit: Int? = null
                var bestScore = Double.MAX_VALUE
                for (w in ways) {
                    // Quick lat/lng bounding box pre-filter (~1.2 km)
                    if (abs(w.lat - mid.first) > 0.012 || abs(w.lng - mid.second) > 0.018) continue
                    val d = SectorSpeedEngine.haversineMeters(mid.first, mid.second, w.lat, w.lng)
                    if (d > 850.0) continue
                    val explicitBonus = if (w.hasExplicitMaxSpeed) 0.0 else 65.0
                    val score = d + explicitBonus
                    if (score < bestScore) {
                        bestScore = score
                        bestLimit = w.limitKmh
                    }
                }
                if (bestLimit != null) {
                    result[sectorId] = bestLimit
                }
            }
        }
        result
    }

    suspend fun fetchAutomotivePois(
        south: Double,
        west: Double,
        north: Double,
        east: Double
    ): Result<List<AutomotivePoi>> = withContext(Dispatchers.IO) {
        try {
            // Clamp bounding box span to keep Overpass queries fast and lightweight
            val centerLat = (south + north) / 2.0
            val centerLng = (west + east) / 2.0
            val halfLat = ((north - south) / 2.0).coerceIn(0.015, 0.095)
            val halfLng = ((east - west) / 2.0).coerceIn(0.025, 0.145)

            val s = (centerLat - halfLat).coerceIn(-85.0, 85.0)
            val n = (centerLat + halfLat).coerceIn(-85.0, 85.0)
            val w = (centerLng - halfLng).coerceIn(-180.0, 180.0)
            val e = (centerLng + halfLng).coerceIn(-180.0, 180.0)

            val query = String.format(
                Locale.US,
                """
                [out:json][timeout:10];
                (
                  nwr["amenity"="car_wash"](%.5f,%.5f,%.5f,%.5f);
                  nwr["amenity"="fuel"](%.5f,%.5f,%.5f,%.5f);
                  nwr["amenity"="parking"]["access"!="private"](%.5f,%.5f,%.5f,%.5f);
                  nwr["highway"~"^(rest_area|services)$"](%.5f,%.5f,%.5f,%.5f);
                );
                out center 220;
                """.trimIndent(),
                s, w, n, e,
                s, w, n, e,
                s, w, n, e,
                s, w, n, e
            )

            val json = executeOverpass(query)
                ?: return@withContext Result.failure(IllegalStateException("Nepavyko pasiekti OpenStreetMap serverio"))
            val elements = json.optJSONArray("elements") ?: return@withContext Result.success(emptyList())

            val parsed = mutableListOf<AutomotivePoi>()
            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val center = el.optJSONObject("center")
                val lat = if (el.has("lat")) el.optDouble("lat", Double.NaN) else center?.optDouble("lat", Double.NaN) ?: Double.NaN
                val lng = if (el.has("lon")) el.optDouble("lon", Double.NaN) else center?.optDouble("lon", Double.NaN) ?: Double.NaN
                if (lat.isNaN() || lng.isNaN()) continue

                val amenity = tags.optString("amenity", "").lowercase(Locale.ROOT)
                val highway = tags.optString("highway", "").lowercase(Locale.ROOT)
                val rawName = tags.optString("name", "").trim()
                val brand = tags.optString("brand", "").ifBlank { tags.optString("operator", "") }.trim()
                val openingHours = tags.optString("opening_hours", "").trim()

                val poiType = when {
                    amenity == "car_wash" -> classifyCarWash(tags, rawName, brand)
                    amenity == "fuel" -> AutomotivePoiType.FUEL
                    amenity == "parking" || highway == "rest_area" || highway == "services" -> AutomotivePoiType.PARKING_REST
                    else -> continue
                }

                // Skip unnamed tiny parking areas when we already have many results
                if (poiType == AutomotivePoiType.PARKING_REST &&
                    rawName.isBlank() &&
                    highway.isBlank() &&
                    tags.optString("capacity").isBlank() &&
                    tags.optString("fee").isBlank()
                ) {
                    if (parsed.count { it.type == AutomotivePoiType.PARKING_REST } >= 35) continue
                }

                val displayName = when {
                    rawName.isNotBlank() -> rawName
                    brand.isNotBlank() -> "$brand (${poiType.shortLabelLt})"
                    highway == "rest_area" || highway == "services" -> "Poilsio aikštelė"
                    else -> poiType.labelLt
                }

                val detailsParts = mutableListOf<String>()
                if (poiType == AutomotivePoiType.CAR_WASH_SELF) detailsParts += "Savitarnos plovykla"
                if (poiType == AutomotivePoiType.CAR_WASH_AUTO) detailsParts += "Automatinė / tunelinė"
                if (poiType == AutomotivePoiType.FUEL) {
                    val fuels = buildList {
                        if (tags.optString("fuel:octane_95") == "yes") add("95")
                        if (tags.optString("fuel:octane_98") == "yes") add("98")
                        if (tags.optString("fuel:diesel") == "yes") add("Dyzelinas")
                        if (tags.optString("fuel:lpg") == "yes") add("LPG")
                        if (tags.optString("fuel:electricity") == "yes") add("EV")
                    }
                    if (fuels.isNotEmpty()) detailsParts += "Kuras: ${fuels.joinToString(", ")}"
                }
                if (poiType == AutomotivePoiType.PARKING_REST) {
                    val fee = tags.optString("fee", "")
                    if (fee == "no") detailsParts += "Nemokama"
                    else if (fee == "yes") detailsParts += "Mokama"
                    val cap = tags.optString("capacity", "")
                    if (cap.isNotBlank()) detailsParts += "Vietų: $cap"
                }

                val id = "${el.optString("type", "n")}_${el.optLong("id", i.toLong())}"
                // Deduplicate same-type OSM node+way pairs within 25m
                val isDup = parsed.any { existing ->
                    existing.type == poiType &&
                        abs(existing.latitude - lat) < 0.00025 &&
                        abs(existing.longitude - lng) < 0.00035
                }
                if (!isDup) {
                    parsed += AutomotivePoi(
                        id = id,
                        name = displayName.take(64),
                        type = poiType,
                        latitude = lat,
                        longitude = lng,
                        brand = brand.take(40),
                        openingHours = openingHours.take(48),
                        details = detailsParts.joinToString(" • ").take(100)
                    )
                }
            }
            Result.success(parsed)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch OSM automotive POIs", e)
            Result.failure(e)
        }
    }

    private fun classifyCarWash(tags: JSONObject, name: String, brand: String): AutomotivePoiType {
        val selfTag = tags.optString("self_service", "").lowercase(Locale.ROOT)
        val autoTag = tags.optString("automated", "")
            .ifBlank { tags.optString("automatic", "") }
            .lowercase(Locale.ROOT)
        val combined = "$name $brand ${tags.optString("description", "")}".lowercase(Locale.ROOT)

        return when {
            selfTag == "yes" || selfTag == "only" -> AutomotivePoiType.CAR_WASH_SELF
            autoTag == "yes" || autoTag == "only" -> AutomotivePoiType.CAR_WASH_AUTO
            combined.contains("tunel") || combined.contains("pro bro") || combined.contains("probro") ||
                combined.contains("automatin") || combined.contains("portal") || combined.contains("express") ->
                AutomotivePoiType.CAR_WASH_AUTO
            combined.contains("savitarn") || combined.contains("plaunu pats") || combined.contains("h2auto") ||
                combined.contains("self") ->
                AutomotivePoiType.CAR_WASH_SELF
            selfTag == "no" -> AutomotivePoiType.CAR_WASH_AUTO
            else -> AutomotivePoiType.CAR_WASH_SELF
        }
    }

    private fun parseMaxSpeedTag(raw: String): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isBlank() || clean == "none" || clean == "signals") return null
        when (clean) {
            "lt:urban", "urban" -> return 50
            "lt:rural", "rural" -> return 90
            "lt:trunk" -> return 110
            "lt:motorway" -> return 130
            "lt:living_street", "walk" -> return 20
        }
        val num = Regex("\\d{2,3}").find(clean)?.value?.toIntOrNull() ?: return null
        return num.takeIf { it in 10..140 }
    }

    private fun defaultLithuaniaLimitForHighway(highway: String): Int? = when (highway) {
        "motorway", "motorway_link" -> 130
        "trunk", "trunk_link" -> 110
        "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link" -> 90
        "unclassified", "residential", "road" -> 50
        "living_street", "service" -> 20
        else -> null
    }

    private fun executeOverpass(query: String): JSONObject? {
        for (endpoint in SelfHostedServerConfig.getOverpassEndpoints()) {
            try {
                val formBody = FormBody.Builder()
                    .add("data", query)
                    .build()
                val req = Request.Builder()
                    .url(endpoint)
                    .post(formBody)
                    .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string() ?: return@use
                    if (body.trimStart().startsWith("{")) {
                        return JSONObject(body)
                    }
                }
            } catch (e: Exception) {
                Log.d(TAG, "Overpass mirror $endpoint failed: ${e.message}")
            }
        }
        return null
    }
}
