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
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Keyless OpenStreetMap / Overpass + OSRM fallback client providing:
 * 1. High-accuracy heading-aware road speed limits (explicit maxspeed, directional maxspeed:forward/backward,
 *    oneway carriageways, Lithuanian seasonal motorway/trunk rules, and urban vs rural classification).
 * 2. Automotive POIs: self-service & automatic car washes, fuel stations, parking & rest areas.
 */
object OsmRoadDataClient {
    private const val TAG = "OsmRoadDataClient"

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
        val wayId: Long,
        val points: List<Pair<Double, Double>>,
        val baseLimitKmh: Int,
        val forwardLimitKmh: Int?,
        val backwardLimitKmh: Int?,
        val onewayMode: Int, // 0 = bidirectional, 1 = forward only, -1 = reverse only
        val roadName: String,
        val isEstimated: Boolean,
        val highway: String,
        val sourceLabel: String
    )

    private val cacheLock = Any()
    private val rollingRoadCache = LinkedHashMap<Long, CachedRoadSegment>(256, 0.75f, true)

    @Volatile
    private var cachedRoadSegments: List<CachedRoadSegment> = emptyList()

    data class CachedRoadSnapResult(
        val lat: Double,
        val lng: Double,
        val segmentBearingDeg: Double,
        val isBidirectional: Boolean = true
    )

    private fun isLithuaniaWinterSeason(): Boolean {
        val month = Calendar.getInstance().get(Calendar.MONTH)
        // Nov (10), Dec (11), Jan (0), Feb (1), Mar (2)
        return month == Calendar.NOVEMBER ||
            month == Calendar.DECEMBER ||
            month == Calendar.JANUARY ||
            month == Calendar.FEBRUARY ||
            month == Calendar.MARCH
    }

    /**
     * Synchronously snaps [lat], [lng] onto the best heading-aligned cached road polyline and resolves
     * its directional speed limit with 0 ms latency on every GPS sample.
     */
    fun snapAndResolveSpeedFromCache(
        lat: Double,
        lng: Double,
        headingDeg: Double = Double.NaN,
        speedKmh: Int = 0,
        maxSnapMeters: Double = 38.0
    ): Pair<CachedRoadSnapResult?, RoadSpeedInfo?> {
        val segments = cachedRoadSegments
        if (segments.isEmpty()) return null to null

        val useHeading = !headingDeg.isNaN() && speedKmh >= 7
        var bestSnap: CachedRoadSnapResult? = null
        var bestSnapScore = Double.MAX_VALUE
        var bestSnapDist = Double.MAX_VALUE

        var bestSpeedInfo: RoadSpeedInfo? = null
        var bestSpeedScore = Double.MAX_VALUE

        for (seg in segments) {
            if (seg.points.size < 2) continue
            val snap = RoadSnapper.snapToPolyline(
                lat = lat,
                lng = lng,
                polyline = seg.points,
                maxSnapMeters = 62.0
            ) ?: continue

            val forwardBearing = RoadSnapper.normalizeDeg(snap.segmentBearingDeg)
            val reverseBearing = RoadSnapper.normalizeDeg(snap.segmentBearingDeg + 180.0)

            var headingPenalty = 0.0
            var wrongWayPenalty = 0.0
            var isTravelingForward = true

            if (useHeading) {
                val forwardDiff = RoadSnapper.absAngleDiffDeg(headingDeg, forwardBearing)
                val reverseDiff = RoadSnapper.absAngleDiffDeg(headingDeg, reverseBearing)
                isTravelingForward = forwardDiff <= reverseDiff
                val alignedDiff = minOf(forwardDiff, reverseDiff)

                headingPenalty = when {
                    alignedDiff <= 25.0 -> 0.0
                    alignedDiff <= 45.0 -> (alignedDiff - 25.0) * 0.75
                    else -> 22.0 + (alignedDiff - 45.0) * 2.5
                }

                // Strongly penalize driving opposite to a one-way carriageway (divided highways / bypasses)
                if (seg.onewayMode == 1 && forwardDiff > 105.0) {
                    wrongWayPenalty = 95.0
                } else if (seg.onewayMode == -1 && reverseDiff > 105.0) {
                    wrongWayPenalty = 95.0
                }
            }

            // Road class penalties: prevent parallel service lanes or residential side streets from stealing highway speed
            val classPenalty = when {
                seg.highway == "service" -> if (speedKmh >= 40) 115.0 else 70.0
                seg.highway == "living_street" && speedKmh >= 45 -> 75.0
                seg.highway == "residential" && speedKmh >= 75 -> 48.0
                seg.highway.endsWith("_link") && speedKmh >= 75 && headingPenalty > 15.0 -> 35.0
                else -> 0.0
            }

            val snapScore = snap.distanceMeters + headingPenalty * 0.65 + wrongWayPenalty + classPenalty * 0.4
            if (snap.distanceMeters <= maxSnapMeters && snapScore < bestSnapScore) {
                bestSnapScore = snapScore
                bestSnapDist = snap.distanceMeters
                val chosenBearing = if (seg.onewayMode == -1) reverseBearing else forwardBearing
                bestSnap = CachedRoadSnapResult(
                    lat = snap.snappedLat,
                    lng = snap.snappedLng,
                    segmentBearingDeg = chosenBearing,
                    isBidirectional = seg.onewayMode == 0
                )
            }

            val directionalLimit = if (useHeading) {
                if (isTravelingForward) {
                    seg.forwardLimitKmh ?: seg.baseLimitKmh
                } else {
                    seg.backwardLimitKmh ?: seg.baseLimitKmh
                }
            } else {
                seg.baseLimitKmh
            }

            val explicitBonus = if (!seg.isEstimated) 0.0 else 16.0
            val speedScore = snap.distanceMeters + headingPenalty + wrongWayPenalty + classPenalty + explicitBonus

            if (snap.distanceMeters <= 48.0 && speedScore < bestSpeedScore) {
                bestSpeedScore = speedScore
                bestSpeedInfo = RoadSpeedInfo(
                    limitKmh = directionalLimit,
                    roadName = seg.roadName,
                    isEstimated = seg.isEstimated,
                    sourceLabel = seg.sourceLabel,
                    wayId = seg.wayId
                )
            }
        }

        val finalSnap = if (bestSnapDist <= maxSnapMeters) bestSnap else null
        return finalSnap to bestSpeedInfo
    }

    /**
     * Fetches road geometry & maxspeed tags within 450m around [lat], [lng] from Overpass,
     * merges into the rolling spatial cache, and returns the heading-aligned speed limit.
     * Falls back to OSRM segment speed if Overpass mirrors are temporarily unavailable.
     */
    suspend fun fetchRoadSpeedLimit(
        lat: Double,
        lng: Double,
        headingDeg: Double = Double.NaN,
        speedKmh: Int = 0
    ): RoadSpeedInfo? = withContext(Dispatchers.IO) {
        val query = String.format(
            Locale.US,
            "[out:json][timeout:7];way(around:450,%.5f,%.5f)[highway];out tags geom 85;",
            lat,
            lng
        )
        val json = executeOverpass(query)
        val elements = json?.optJSONArray("elements")

        if (elements != null && elements.length() > 0) {
            val isWinter = isLithuaniaWinterSeason()
            val newlyParsed = ArrayList<CachedRoadSegment>(elements.length())

            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val highway = tags.optString("highway", "").lowercase(Locale.ROOT)
                if (highway !in drivableHighways) continue

                val wayId = el.optLong("id", i.toLong())
                val resolved = resolveOsmTagsSpeedLimits(tags, highway, isWinter) ?: continue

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
                if (pts.size < 2) continue

                val onewayRaw = tags.optString("oneway", "").lowercase(Locale.ROOT).trim()
                val junctionRaw = tags.optString("junction", "").lowercase(Locale.ROOT).trim()
                val onewayMode = when {
                    onewayRaw == "-1" || onewayRaw == "reverse" -> -1
                    onewayRaw == "yes" || onewayRaw == "true" || onewayRaw == "1" -> 1
                    onewayRaw == "no" -> 0
                    highway == "motorway" || junctionRaw == "roundabout" -> 1
                    else -> 0
                }

                newlyParsed += CachedRoadSegment(
                    wayId = wayId,
                    points = pts,
                    baseLimitKmh = resolved.baseLimitKmh,
                    forwardLimitKmh = resolved.forwardLimitKmh,
                    backwardLimitKmh = resolved.backwardLimitKmh,
                    onewayMode = onewayMode,
                    roadName = roadName,
                    isEstimated = resolved.isEstimated,
                    highway = highway,
                    sourceLabel = resolved.sourceLabel
                )
            }

            if (newlyParsed.isNotEmpty()) {
                synchronized(cacheLock) {
                    for (seg in newlyParsed) {
                        rollingRoadCache[seg.wayId] = seg
                    }
                    // Prune ways far from current car (> ~2.4 km) and cap total size at 240
                    val iter = rollingRoadCache.entries.iterator()
                    while (iter.hasNext()) {
                        val entry = iter.next()
                        val firstPt = entry.value.points.firstOrNull()
                        if (firstPt != null &&
                            (abs(firstPt.first - lat) > 0.025 || abs(firstPt.second - lng) > 0.040)
                        ) {
                            iter.remove()
                        }
                    }
                    while (rollingRoadCache.size > 240) {
                        val oldestKey = rollingRoadCache.entries.firstOrNull()?.key ?: break
                        rollingRoadCache.remove(oldestKey)
                    }
                    cachedRoadSegments = rollingRoadCache.values.toList()
                }
            }
        }

        // Resolve using the exact same heading-aware directional scorer over the rolling cache
        val cachedResult = snapAndResolveSpeedFromCache(
            lat = lat,
            lng = lng,
            headingDeg = headingDeg,
            speedKmh = speedKmh
        ).second

        if (cachedResult != null) {
            return@withContext cachedResult
        }

        // Last-resort fallback: query OSRM driving speed along current road when Overpass is unreachable
        fetchOsrmFallbackSpeedLimit(lat, lng, headingDeg)
    }

    private data class ResolvedTagLimits(
        val baseLimitKmh: Int,
        val forwardLimitKmh: Int?,
        val backwardLimitKmh: Int?,
        val isEstimated: Boolean,
        val sourceLabel: String
    )

    private fun resolveOsmTagsSpeedLimits(
        tags: JSONObject,
        highway: String,
        isWinter: Boolean
    ): ResolvedTagLimits? {
        // 1. Check conditional seasonal tags first (e.g., "110 @ (Nov-Mar)" on Lithuanian A1/A2/A5)
        val condBase = parseConditionalMaxSpeed(tags.optString("maxspeed:conditional", ""), isWinter)
        val condFwd = parseConditionalMaxSpeed(tags.optString("maxspeed:forward:conditional", ""), isWinter)
        val condBwd = parseConditionalMaxSpeed(tags.optString("maxspeed:backward:conditional", ""), isWinter)

        // 2. Explicit maxspeed & directional tags
        val rawBase = parseMaxSpeedTag(tags.optString("maxspeed", ""), isWinter)
        val rawFwd = parseMaxSpeedTag(tags.optString("maxspeed:forward", ""), isWinter)
        val rawBwd = parseMaxSpeedTag(tags.optString("maxspeed:backward", ""), isWinter)

        // 3. Zone / source tags (e.g. zone:maxspeed=LT:urban, source:maxspeed=LT:rural)
        val zoneLimit = parseMaxSpeedTag(tags.optString("zone:maxspeed", ""), isWinter)
            ?: parseMaxSpeedTag(tags.optString("maxspeed:type", ""), isWinter)
            ?: parseMaxSpeedTag(tags.optString("source:maxspeed", ""), isWinter)

        val effFwd = condFwd ?: rawFwd
        val effBwd = condBwd ?: rawBwd
        val explicitBase = condBase ?: rawBase ?: zoneLimit ?: effFwd ?: effBwd

        if (explicitBase != null) {
            val src = when {
                condBase != null || condFwd != null || condBwd != null -> "OSM (sezoninis)"
                rawBase != null || rawFwd != null || rawBwd != null -> "OSM ženklas"
                else -> "OSM zona"
            }
            return ResolvedTagLimits(
                baseLimitKmh = explicitBase,
                forwardLimitKmh = effFwd ?: explicitBase,
                backwardLimitKmh = effBwd ?: explicitBase,
                isEstimated = false,
                sourceLabel = src
            )
        }

        // 4. Smart Lithuanian legal fallback with urban vs rural context detection
        val inferred = defaultLithuaniaLimitForHighway(highway, tags, isWinter) ?: return null
        return ResolvedTagLimits(
            baseLimitKmh = inferred,
            forwardLimitKmh = null,
            backwardLimitKmh = null,
            isEstimated = true,
            sourceLabel = "KET numatytasis"
        )
    }

    /**
     * Parses OSM `maxspeed:conditional` strings such as:
     * - "110 @ (Nov-Mar)" / "110 @ (Nov 1-Mar 31)" / "100 @ (Nov-Mar)"
     * - "130 @ (Apr-Oct)" / "110 @ (Apr 1-Oct 31)"
     */
    private fun parseConditionalMaxSpeed(raw: String, isWinter: Boolean): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isBlank() || !clean.contains("@")) return null

        val parts = clean.split(";")
        for (part in parts) {
            val segments = part.split("@")
            if (segments.size < 2) continue
            val speed = parseMaxSpeedTag(segments[0], isWinter) ?: continue
            val cond = segments[1]

            val matchesWinter = cond.contains("nov") || cond.contains("dec") || cond.contains("jan") ||
                cond.contains("feb") || cond.contains("mar") || cond.contains("winter")
            val matchesSummer = cond.contains("apr") || cond.contains("may") || cond.contains("jun") ||
                cond.contains("jul") || cond.contains("aug") || cond.contains("sep") ||
                cond.contains("oct") || cond.contains("summer")

            if (isWinter && matchesWinter && !matchesSummer) return speed
            if (!isWinter && matchesSummer && !matchesWinter) return speed
        }
        return null
    }

    /**
     * Fallback using OSRM driving route over 120m along current bearing when Overpass is temporarily unavailable.
     */
    private fun fetchOsrmFallbackSpeedLimit(
        lat: Double,
        lng: Double,
        headingDeg: Double
    ): RoadSpeedInfo? {
        return try {
            val bearing = if (headingDeg.isNaN()) 0.0 else headingDeg
            val target = RoadSnapper.projectAlongBearing(lat, lng, bearing, 120.0)
            val base = SelfHostedServerConfig.getOsrmBaseUrls().firstOrNull()?.trimEnd('/')
                ?: "https://router.project-osrm.org"
            val coords = String.format(Locale.US, "%.5f,%.5f;%.5f,%.5f", lng, lat, target.second, target.first)
            val url = "$base/route/v1/driving/$coords?overview=false&steps=true&annotations=speed"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val root = JSONObject(body)
                val route0 = root.optJSONArray("routes")?.optJSONObject(0) ?: return null
                val leg0 = route0.optJSONArray("legs")?.optJSONObject(0) ?: return null
                val speeds = leg0.optJSONObject("annotation")?.optJSONArray("speed")
                val speedList = mutableListOf<Double>()
                if (speeds != null) {
                    for (i in 0 until speeds.length()) {
                        val mps = speeds.optDouble(i, Double.NaN)
                        if (!mps.isNaN() && mps > 1.0) speedList += mps * 3.6
                    }
                }
                if (speedList.isEmpty()) return null
                val medianKmh = speedList.sorted()[speedList.size / 2]
                val step0 = leg0.optJSONArray("steps")?.optJSONObject(0)
                val roadName = listOfNotNull(
                    step0?.optString("ref")?.takeIf { it.isNotBlank() },
                    step0?.optString("name")?.takeIf { it.isNotBlank() }
                ).joinToString(" • ")

                val isWinter = isLithuaniaWinterSeason()
                val snappedLimit = when {
                    medianKmh >= 112.0 -> if (isWinter) 110 else 130
                    medianKmh >= 97.0 -> if (isWinter) 100 else 110
                    medianKmh >= 76.0 -> 90
                    medianKmh >= 65.0 -> 80
                    medianKmh >= 55.0 -> 70
                    medianKmh >= 36.0 -> 50
                    medianKmh >= 24.0 -> 30
                    else -> 20
                }
                RoadSpeedInfo(
                    limitKmh = snappedLimit,
                    roadName = roadName,
                    isEstimated = true,
                    sourceLabel = "OSRM"
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Batch-resolves OpenStreetMap / openmap.lt `maxspeed` values for KTVIS speed sectors.
     */
    suspend fun fetchBatchSectorSpeedLimits(
        sectorMidpoints: List<Pair<String, Pair<Double, Double>>>
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (sectorMidpoints.isEmpty()) return@withContext emptyMap()
        val result = HashMap<String, Int>(sectorMidpoints.size)
        val isWinter = isLithuaniaWinterSeason()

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
                val resolved = resolveOsmTagsSpeedLimits(tags, highway, isWinter) ?: continue

                ways += WaySample(
                    lat = wLat,
                    lng = wLng,
                    limitKmh = resolved.baseLimitKmh,
                    hasExplicitMaxSpeed = !resolved.isEstimated,
                    highway = highway
                )
            }

            for ((sectorId, mid) in chunk) {
                var bestLimit: Int? = null
                var bestScore = Double.MAX_VALUE
                for (w in ways) {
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

    private fun parseMaxSpeedTag(raw: String, isWinter: Boolean): Int? {
        val clean = raw.trim().lowercase(Locale.ROOT)
        if (clean.isBlank() || clean == "none" || clean == "signals" || clean == "variable") return null
        when {
            clean == "lt:urban" || clean == "urban" || clean.endsWith(":urban") -> return 50
            clean == "lt:rural" || clean == "rural" || clean.endsWith(":rural") -> return 90
            clean == "lt:trunk" || clean.endsWith(":trunk") -> return if (isWinter) 100 else 110
            clean == "lt:motorway" || clean.endsWith(":motorway") -> return if (isWinter) 110 else 130
            clean == "lt:living_street" || clean == "walk" || clean.endsWith(":living_street") -> return 20
            clean.contains("zone30") || clean.contains("zone:30") -> return 30
            clean.contains("zone40") || clean.contains("zone:40") -> return 40
            clean.contains("zone20") || clean.contains("zone:20") -> return 20
        }
        val num = Regex("\\b(\\d{2,3})\\b").find(clean)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: return null
        return num.takeIf { it in 10..140 }
    }

    private fun defaultLithuaniaLimitForHighway(
        highway: String,
        tags: JSONObject,
        isWinter: Boolean
    ): Int? {
        val surface = tags.optString("surface", "").lowercase(Locale.ROOT)
        val isGravel = surface in setOf("gravel", "unpaved", "dirt", "compacted", "fine_gravel", "sand", "ground")

        return when (highway) {
            "motorway" -> if (isWinter) 110 else 130
            "motorway_link" -> 90
            "trunk" -> if (isWinter) 100 else 110
            "trunk_link" -> 70
            "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link" -> {
                if (isLikelyUrbanLithuaniaStreet(tags)) {
                    50
                } else if (isGravel) {
                    70
                } else {
                    90
                }
            }
            "unclassified", "road" -> {
                if (isLikelyUrbanLithuaniaStreet(tags)) 50 else if (isGravel) 70 else 70
            }
            "residential" -> 50
            "living_street", "service" -> 20
            else -> null
        }
    }

    /**
     * Detects whether an untagged primary/secondary/tertiary way is inside a Lithuanian city/town (50 km/h)
     * rather than an open rural highway (90 km/h).
     */
    private fun isLikelyUrbanLithuaniaStreet(tags: JSONObject): Boolean {
        val name = tags.optString("name", "").lowercase(Locale.ROOT).trim()
        val ref = tags.optString("ref", "").trim()
        val lit = tags.optString("lit", "").lowercase(Locale.ROOT)
        val sidewalk = tags.optString("sidewalk", "").lowercase(Locale.ROOT)
        val sidewalkLeft = tags.optString("sidewalk:left", "").lowercase(Locale.ROOT)
        val sidewalkRight = tags.optString("sidewalk:right", "").lowercase(Locale.ROOT)
        val cycleway = tags.optString("cycleway", "").lowercase(Locale.ROOT)
        val hasSidewalk = (sidewalk.isNotBlank() && sidewalk != "no" && sidewalk != "none") ||
            (sidewalkLeft.isNotBlank() && sidewalkLeft != "no") ||
            (sidewalkRight.isNotBlank() && sidewalkRight != "no")
        val hasCycleway = cycleway.isNotBlank() && cycleway != "no"

        val urbanNameMarkers = listOf(
            " g.", " gatv", " pr.", " prospekt", " al.", " alėj", " alej",
            " skg.", " skersgatv", " a.", " aikšt", " aikst", " krantin", " tiltas", " žiedas"
        )
        val hasUrbanStreetName = urbanNameMarkers.any { name.contains(it) }

        if (hasUrbanStreetName) return true
        if (lit == "yes" && (hasSidewalk || hasCycleway || ref.isBlank())) return true
        if (hasSidewalk && ref.isBlank()) return true
        return false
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
