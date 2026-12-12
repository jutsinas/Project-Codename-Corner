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
 *    oneway carriageways, Lithuanian seasonal motorway/trunk rules, and settlement/urban vs rural classification).
 * 2. Multi-point road-ref-aware speed limit resolution for KTVIS average speed sectors.
 * 3. Automotive POIs: self-service & automatic car washes, fuel stations, parking & rest areas.
 */
object OsmRoadDataClient {
    private const val TAG = "OsmRoadDataClient"

    private const val DRIVABLE_HIGHWAY_REGEX =
        "^(motorway|motorway_link|trunk|trunk_link|primary|primary_link|secondary|secondary_link|tertiary|tertiary_link|unclassified|residential|living_street)$"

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
        "living_street"
    )

    private data class CityZone(
        val name: String,
        val lat: Double,
        val lng: Double,
        val radiusMeters: Double
    )

    // Built-up urban settlement cores across Lithuania where untagged streets have a 50 km/h legal limit
    private val lithuaniaUrbanCores = listOf(
        CityZone("Vilnius", 54.6872, 25.2797, 7800.0),
        CityZone("Kaunas", 54.8985, 23.9036, 6800.0),
        CityZone("Klaipėda", 55.7033, 21.1443, 5800.0),
        CityZone("Šiauliai", 55.9349, 23.3137, 4600.0),
        CityZone("Panevėžys", 55.7348, 24.3575, 4300.0),
        CityZone("Alytus", 54.3963, 24.0459, 3400.0),
        CityZone("Marijampolė", 54.5599, 23.3541, 3100.0),
        CityZone("Mažeikiai", 56.3094, 22.3414, 2900.0),
        CityZone("Jonava", 55.0722, 24.2794, 2600.0),
        CityZone("Utena", 55.4976, 25.5992, 2600.0),
        CityZone("Kėdainiai", 55.2883, 23.9744, 2600.0),
        CityZone("Telšiai", 55.9814, 22.2472, 2400.0),
        CityZone("Tauragė", 55.2522, 22.2897, 2400.0),
        CityZone("Ukmergė", 55.2494, 24.7561, 2400.0),
        CityZone("Visaginas", 55.5989, 26.4308, 2100.0),
        CityZone("Plungė", 55.9114, 21.8442, 2200.0),
        CityZone("Kretinga", 55.8897, 21.2444, 2200.0),
        CityZone("Palanga", 55.9175, 21.0686, 2600.0),
        CityZone("Šilutė", 55.3489, 21.4786, 2100.0),
        CityZone("Radviliškis", 55.8106, 23.5361, 2100.0),
        CityZone("Gargždai", 55.7128, 21.3944, 2000.0),
        CityZone("Druskininkai", 54.0153, 23.9725, 2500.0),
        CityZone("Rokiškis", 55.9586, 25.5861, 2000.0),
        CityZone("Biržai", 56.2008, 24.7542, 2000.0),
        CityZone("Elektrėnai", 54.7858, 24.6631, 1900.0),
        CityZone("Jurbarkas", 55.0778, 22.7661, 1900.0),
        CityZone("Vilkaviškis", 54.6517, 23.0322, 1800.0),
        CityZone("Raseiniai", 55.3814, 23.1169, 1800.0),
        CityZone("Anykščiai", 55.5256, 25.1025, 1800.0),
        CityZone("Prienai", 54.6361, 23.9469, 1700.0),
        CityZone("Joniškis", 56.2394, 23.6153, 1700.0),
        CityZone("Varėna", 54.2133, 24.5736, 1700.0),
        CityZone("Kaišiadorys", 54.8639, 24.4553, 1700.0),
        CityZone("Trakai", 54.6378, 24.9344, 1700.0),
        CityZone("Molėtai", 55.2289, 25.4167, 1600.0),
        CityZone("Širvintos", 55.0439, 24.9544, 1500.0),
        CityZone("Zarasai", 55.7317, 26.2456, 1600.0),
        CityZone("Kupiškis", 55.8392, 24.9767, 1600.0),
        CityZone("Pasvalys", 56.0603, 24.3986, 1600.0)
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

    @Volatile
    private var lastMatchedWayId: Long = 0L

    @Volatile
    private var lastMatchedRoadName: String = ""

    data class CachedRoadSnapResult(
        val lat: Double,
        val lng: Double,
        val segmentBearingDeg: Double,
        val isBidirectional: Boolean = true
    )

    fun isLithuaniaWinterSeason(): Boolean {
        val month = Calendar.getInstance().get(Calendar.MONTH)
        return month == Calendar.NOVEMBER ||
            month == Calendar.DECEMBER ||
            month == Calendar.JANUARY ||
            month == Calendar.FEBRUARY ||
            month == Calendar.MARCH
    }

    private fun isInsideLithuanianCityCore(lat: Double, lng: Double): Boolean {
        for (city in lithuaniaUrbanCores) {
            if (abs(lat - city.lat) > 0.085 || abs(lng - city.lng) > 0.14) continue
            val dist = SectorSpeedEngine.haversineMeters(lat, lng, city.lat, city.lng)
            if (dist <= city.radiusMeters) return true
        }
        return false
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

        val useHeading = !headingDeg.isNaN() && speedKmh >= 6
        var bestSnap: CachedRoadSnapResult? = null
        var bestSnapScore = Double.MAX_VALUE
        var bestSnapDist = Double.MAX_VALUE

        var bestSpeedInfo: RoadSpeedInfo? = null
        var bestSpeedScore = Double.MAX_VALUE

        val prevWayId = lastMatchedWayId
        val prevRoadName = lastMatchedRoadName

        for (seg in segments) {
            if (seg.points.size < 2) continue
            val snap = RoadSnapper.snapToPolyline(
                lat = lat,
                lng = lng,
                polyline = seg.points,
                maxSnapMeters = 52.0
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
                    alignedDiff <= 22.0 -> 0.0
                    alignedDiff <= 40.0 -> (alignedDiff - 22.0) * 0.95
                    else -> 28.0 + (alignedDiff - 40.0) * 2.85
                }

                // Strongly penalize driving opposite to a one-way carriageway (divided highways / bypasses)
                if (seg.onewayMode == 1 && forwardDiff > 98.0) {
                    wrongWayPenalty = 110.0
                } else if (seg.onewayMode == -1 && reverseDiff > 98.0) {
                    wrongWayPenalty = 110.0
                }
            }

            // Road class penalties: prevent parallel living streets or residential alleys from stealing main road speed
            val classPenalty = when {
                seg.highway == "living_street" -> if (speedKmh >= 32) 85.0 else 18.0
                seg.highway == "residential" && speedKmh >= 68 -> 48.0
                seg.highway.endsWith("_link") && speedKmh >= 65 && headingPenalty > 12.0 -> 38.0
                else -> 0.0
            }

            // Continuity bonus prevents brief cross-street flicker when driving straight through an intersection
            val continuityBonus = when {
                prevWayId != 0L && seg.wayId == prevWayId -> -4.5
                prevRoadName.isNotBlank() && seg.roadName == prevRoadName -> -3.5
                else -> 0.0
            }

            val snapScore = snap.distanceMeters + headingPenalty * 0.70 + wrongWayPenalty + classPenalty * 0.4 + continuityBonus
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

            val explicitBonus = if (!seg.isEstimated) 0.0 else 12.0
            val speedScore = snap.distanceMeters + headingPenalty + wrongWayPenalty + classPenalty + explicitBonus + continuityBonus

            if (snap.distanceMeters <= 42.0 && speedScore < bestSpeedScore) {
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

        if (bestSpeedInfo != null) {
            lastMatchedWayId = bestSpeedInfo.wayId
            lastMatchedRoadName = bestSpeedInfo.roadName
        }

        val finalSnap = if (bestSnapDist <= maxSnapMeters) bestSnap else null
        return finalSnap to bestSpeedInfo
    }

    /**
     * Fetches drivable street geometry & maxspeed tags within 400m around [lat], [lng] from Overpass,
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
            "[out:json][timeout:7];way(around:400,%.5f,%.5f)[\"highway\"~\"%s\"];out tags geom 140;",
            lat,
            lng,
            DRIVABLE_HIGHWAY_REGEX
        )
        val json = executeOverpass(query)
        val elements = json?.optJSONArray("elements")

        if (elements != null && elements.length() > 0) {
            val isWinter = isLithuaniaWinterSeason()
            val newlyParsed = ArrayList<CachedRoadSegment>(elements.length())

            // Pre-scan batch to detect whether this 400m neighborhood is an urban settlement (gyvenvietė)
            var urbanWaySignals = 0
            for (i in 0 until elements.length()) {
                val tags = elements.optJSONObject(i)?.optJSONObject("tags") ?: continue
                val hw = tags.optString("highway", "").lowercase(Locale.ROOT)
                val maxSpd = tags.optString("maxspeed", "").trim()
                if (hw == "residential" || hw == "living_street" ||
                    maxSpd == "50" || maxSpd == "30" || maxSpd == "40" ||
                    isLikelyUrbanLithuaniaStreet(tags)
                ) {
                    urbanWaySignals++
                }
            }
            val batchIsUrbanSettlement = urbanWaySignals >= 2 || isInsideLithuanianCityCore(lat, lng)

            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val tags = el.optJSONObject("tags") ?: continue
                val highway = tags.optString("highway", "").lowercase(Locale.ROOT)
                if (highway !in drivableHighways) continue

                val wayId = el.optLong("id", i.toLong())
                val resolved = resolveOsmTagsSpeedLimits(
                    tags = tags,
                    highway = highway,
                    isWinter = isWinter,
                    batchIsUrbanSettlement = batchIsUrbanSettlement
                ) ?: continue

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
                    // Prune ways far from current car (> ~2.4 km) and cap total size at 260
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
                    while (rollingRoadCache.size > 260) {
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
        isWinter: Boolean,
        batchIsUrbanSettlement: Boolean = false
    ): ResolvedTagLimits? {
        // 1. Check conditional seasonal tags first (e.g., "110 @ (Nov-Mar)" on Lithuanian A1/A2/A5)
        val condBase = parseConditionalMaxSpeed(tags.optString("maxspeed:conditional", ""), isWinter)
        val condFwd = parseConditionalMaxSpeed(tags.optString("maxspeed:forward:conditional", ""), isWinter)
        val condBwd = parseConditionalMaxSpeed(tags.optString("maxspeed:backward:conditional", ""), isWinter)

        // 2. Explicit maxspeed & directional tags
        val rawBase = parseMaxSpeedTag(tags.optString("maxspeed", ""), isWinter)
        val rawFwd = parseMaxSpeedTag(tags.optString("maxspeed:forward", ""), isWinter)
        val rawBwd = parseMaxSpeedTag(tags.optString("maxspeed:backward", ""), isWinter)

        // 3. Zone / source tags (e.g. zone:maxspeed=LT:urban, source:maxspeed=LT:rural, maxspeed:type=LT:urban)
        val zoneLimit = parseMaxSpeedTag(tags.optString("zone:maxspeed", ""), isWinter)
            ?: parseMaxSpeedTag(tags.optString("maxspeed:type", ""), isWinter)
            ?: parseMaxSpeedTag(tags.optString("source:maxspeed", ""), isWinter)
            ?: parseMaxSpeedTag(tags.optString("zone:traffic", ""), isWinter)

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

        // 4. Smart Lithuanian legal fallback with settlement/urban vs rural context detection
        val inferred = defaultLithuaniaLimitForHighway(
            highway = highway,
            tags = tags,
            isWinter = isWinter,
            batchIsUrbanSettlement = batchIsUrbanSettlement
        ) ?: return null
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
                val ref = step0?.optString("ref")?.trim().orEmpty()
                val name = step0?.optString("name")?.trim().orEmpty()
                val roadName = listOfNotNull(
                    ref.takeIf { it.isNotBlank() },
                    name.takeIf { it.isNotBlank() }
                ).joinToString(" • ")

                val isWinter = isLithuaniaWinterSeason()
                val inCity = isInsideLithuanianCityCore(lat, lng) || name.isNotBlank() && ref.isBlank()
                val snappedLimit = when {
                    medianKmh >= 112.0 -> if (isWinter) 110 else 130
                    medianKmh >= 96.0 -> if (isWinter) 100 else 110
                    inCity && medianKmh < 68.0 -> 50
                    medianKmh >= 62.0 -> 90
                    medianKmh >= 54.0 -> if (inCity) 70 else 90
                    medianKmh >= 34.0 -> 50
                    else -> 30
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

    data class SectorSampleQuery(
        val sectorId: String,
        val roadRef: String,
        val points: List<Pair<Double, Double>>
    )

    /**
     * Multi-point road-ref-aware OpenStreetMap speed limit resolver for KTVIS average speed sectors.
     * Samples 3 points (25%, 50%, 75%) along each sector and matches the sector's road number (`ref`)
     * so a single 70 km/h cross-street or short intersection sign never falsely lowers a 90 km/h sector.
     */
    suspend fun fetchBatchSectorSpeedLimits(
        queries: List<SectorSampleQuery>
    ): Map<String, Int> = withContext(Dispatchers.IO) {
        if (queries.isEmpty()) return@withContext emptyMap()
        val result = HashMap<String, Int>(queries.size)
        val isWinter = isLithuaniaWinterSeason()

        for (chunk in queries.chunked(20)) {
            val unionWays = buildString {
                for (q in chunk) {
                    for (pt in q.points) {
                        append(
                            String.format(
                                Locale.US,
                                "way(around:45,%.5f,%.5f)[\"highway\"~\"^(motorway|trunk|primary|secondary|tertiary|unclassified|residential)$\"];\n",
                                pt.first,
                                pt.second
                            )
                        )
                    }
                }
            }
            val query = "[out:json][timeout:12];(\n$unionWays);out tags center;"
            val json = executeOverpass(query) ?: continue
            val elements = json.optJSONArray("elements") ?: continue

            data class WaySample(
                val lat: Double,
                val lng: Double,
                val ref: String,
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
                val ref = tags.optString("ref", "").uppercase(Locale.ROOT).trim()
                val resolved = resolveOsmTagsSpeedLimits(
                    tags = tags,
                    highway = highway,
                    isWinter = isWinter,
                    batchIsUrbanSettlement = isInsideLithuanianCityCore(wLat, wLng)
                ) ?: continue

                ways += WaySample(
                    lat = wLat,
                    lng = wLng,
                    ref = ref,
                    limitKmh = resolved.baseLimitKmh,
                    hasExplicitMaxSpeed = !resolved.isEstimated,
                    highway = highway
                )
            }

            for (q in chunk) {
                val sampleLimits = mutableListOf<Int>()
                val targetRef = q.roadRef.uppercase(Locale.ROOT).trim()

                for (pt in q.points) {
                    var bestLimit: Int? = null
                    var bestScore = Double.MAX_VALUE
                    for (w in ways) {
                        if (abs(w.lat - pt.first) > 0.014 || abs(w.lng - pt.second) > 0.022) continue
                        val d = SectorSpeedEngine.haversineMeters(pt.first, pt.second, w.lat, w.lng)
                        if (d > 900.0) continue

                        val refMatches = targetRef.isNotBlank() &&
                            w.ref.split(";", ",", " ").any { it.trim().equals(targetRef, ignoreCase = true) }
                        val refMismatchPenalty = when {
                            refMatches -> -180.0
                            targetRef.isNotBlank() && w.ref.isNotBlank() -> 240.0
                            targetRef.isNotBlank() && w.highway in setOf("residential", "unclassified", "tertiary") -> 160.0
                            else -> 0.0
                        }
                        val explicitBonus = if (w.hasExplicitMaxSpeed) 0.0 else 45.0
                        val score = d + explicitBonus + refMismatchPenalty
                        if (score < bestScore) {
                            bestScore = score
                            bestLimit = w.limitKmh
                        }
                    }
                    if (bestLimit != null) {
                        sampleLimits += bestLimit
                    }
                }

                if (sampleLimits.isNotEmpty()) {
                    // Take the dominant (mode) speed limit across the 3 sector sample points,
                    // breaking ties in favor of the higher main-road limit so a single intersection doesn't skew the sector
                    val dominant = sampleLimits
                        .groupingBy { it }
                        .eachCount()
                        .entries
                        .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })
                        .first()
                        .key
                    result[q.sectorId] = dominant
                }
            }
        }
        result
    }

    /**
     * Fetches verified stationary speed camera nodes (`highway=speed_camera`) across Lithuania from OpenStreetMap
     * to cross-check and supplement KTVIS stationary speed camera locations and speed limits.
     */
    suspend fun fetchLithuaniaOsmSpeedCameras(): List<RoadAlert> = withContext(Dispatchers.IO) {
        try {
            val query = """
                [out:json][timeout:10];
                node["highway"="speed_camera"](53.88,20.90,56.46,26.88);
                out tags 400;
            """.trimIndent()
            val json = executeOverpass(query) ?: return@withContext emptyList()
            val elements = json.optJSONArray("elements") ?: return@withContext emptyList()
            val cameras = ArrayList<RoadAlert>(elements.length())
            val isWinter = isLithuaniaWinterSeason()

            for (i in 0 until elements.length()) {
                val el = elements.optJSONObject(i) ?: continue
                val lat = el.optDouble("lat", Double.NaN)
                val lng = el.optDouble("lon", Double.NaN)
                if (lat.isNaN() || lng.isNaN()) continue
                if (lat !in 53.88..56.46 || lng !in 20.90..26.88) continue

                val id = el.optLong("id", i.toLong())
                val tags = el.optJSONObject("tags") ?: JSONObject()
                val maxspeed = parseMaxSpeedTag(tags.optString("maxspeed", ""), isWinter)
                val name = tags.optString("name", "").ifBlank { tags.optString("description", "") }.trim()
                val ref = tags.optString("ref", "").trim()
                val noteParts = mutableListOf<String>()
                if (ref.isNotBlank()) noteParts += ref
                if (name.isNotBlank() && name != ref) noteParts += name
                if (maxspeed != null) noteParts += "Leistinas greitis: $maxspeed km/h"
                if (noteParts.isEmpty()) noteParts += "Stacionarus greičio matuoklis"

                cameras += RoadAlert(
                    id = "ktvis_osm_cam_$id",
                    reporterUid = KtvisRadarClient.KTVIS_OFFICIAL_UID,
                    reporterName = "KTVIS / OSM Lietuva",
                    reporterCar = if (maxspeed != null) "$maxspeed km/h matuoklis" else "Stacionarus matuoklis",
                    type = AlertType.SPEED_CAMERA.name,
                    note = noteParts.joinToString(" • ").take(140),
                    latitude = lat,
                    longitude = lng,
                    confirmCount = 1,
                    dismissCount = 0,
                    votedUids = emptyList(),
                    active = true
                )
            }
            cameras
        } catch (e: Exception) {
            Log.d(TAG, "OSM speed camera supplement skipped: ${e.message}")
            emptyList()
        }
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
            clean.contains("urban") -> return 50
            clean.contains("rural") -> return 90
            clean.contains("trunk") -> return if (isWinter) 100 else 110
            clean.contains("motorway") -> return if (isWinter) 110 else 130
            clean.contains("living_street") || clean == "walk" -> return 20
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
        isWinter: Boolean,
        batchIsUrbanSettlement: Boolean
    ): Int? {
        val surface = tags.optString("surface", "").lowercase(Locale.ROOT)
        val isGravel = surface in setOf("gravel", "unpaved", "dirt", "compacted", "fine_gravel", "sand", "ground")
        val isUrbanWay = batchIsUrbanSettlement || isLikelyUrbanLithuaniaStreet(tags)

        return when (highway) {
            "motorway" -> if (isWinter) 110 else 130
            "motorway_link" -> if (isUrbanWay) 70 else 90
            "trunk" -> if (isWinter) 100 else 110
            "trunk_link" -> if (isUrbanWay) 50 else 70
            "primary", "primary_link", "secondary", "secondary_link", "tertiary", "tertiary_link" -> {
                if (isUrbanWay) {
                    50
                } else if (isGravel) {
                    70
                } else {
                    90
                }
            }
            "unclassified" -> {
                if (isUrbanWay) 50 else if (isGravel) 70 else 90
            }
            "residential" -> 50
            "living_street" -> 20
            else -> null
        }
    }

    /**
     * Detects whether an untagged primary/secondary/tertiary/unclassified way is inside a Lithuanian
     * settlement (50 km/h) rather than an open rural road (90 km/h).
     */
    private fun isLikelyUrbanLithuaniaStreet(tags: JSONObject): Boolean {
        val name = tags.optString("name", "").lowercase(Locale.ROOT).trim()
        val ref = tags.optString("ref", "").trim()
        val lit = tags.optString("lit", "").lowercase(Locale.ROOT)
        val sidewalk = tags.optString("sidewalk", "").lowercase(Locale.ROOT)
        val sidewalkLeft = tags.optString("sidewalk:left", "").lowercase(Locale.ROOT)
        val sidewalkRight = tags.optString("sidewalk:right", "").lowercase(Locale.ROOT)
        val sidewalkBoth = tags.optString("sidewalk:both", "").lowercase(Locale.ROOT)
        val cycleway = tags.optString("cycleway", "").lowercase(Locale.ROOT)
        val junction = tags.optString("junction", "").lowercase(Locale.ROOT)
        val hasSidewalk = (sidewalk.isNotBlank() && sidewalk != "no" && sidewalk != "none") ||
            (sidewalkLeft.isNotBlank() && sidewalkLeft != "no") ||
            (sidewalkRight.isNotBlank() && sidewalkRight != "no") ||
            (sidewalkBoth.isNotBlank() && sidewalkBoth != "no")
        val hasCycleway = cycleway.isNotBlank() && cycleway != "no"

        val urbanNameMarkers = listOf(
            " g.", " gatv", " pr.", " prospekt", " al.", " alėj", " alej",
            " skg.", " skersgatv", " a.", " aikšt", " aikst", " krantin",
            " tiltas", " žiedas", " pl.", " plent", " takas", " kel."
        )
        if (urbanNameMarkers.any { name.contains(it) }) return true
        // In Lithuania, rural roads outside towns only have `ref` (e.g. "102", "A1") and no street `name`
        if (name.isNotBlank() && ref.isBlank()) return true
        if (hasSidewalk || hasCycleway) return true
        if (lit == "yes" && (ref.isBlank() || junction == "roundabout")) return true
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
