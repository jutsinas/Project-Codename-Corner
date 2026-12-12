package com.example.data

import android.util.Log
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.roundToInt

data class KtvisSyncResult(
    val radars: List<RoadAlert>,
    val sectors: List<SpeedSector>,
    val errorMessage: String? = null
)

/**
 * Keyless ArcGIS Enterprise REST client for Via Lietuva / KTVIS public speed camera & sector portal:
 * https://gis.ktvis.lt/arcgis/apps/View/index.html?appid=c77224aca7924495932f6070bb897b23
 *
 * - Accurately resolves stationary speed camera coordinates across WGS84, Web Mercator (EPSG:3857),
 *   and Lithuanian LKS-94 (EPSG:3346), including multipoint features, and supplements with verified
 *   Lithuanian OpenStreetMap stationary speed cameras (deduplicated within 110m).
 * - Preserves KTVIS average speed sector polylines & directions, while resolving accurate Lithuanian
 *   speed limits across 3 sample points (25%, 50%, 75%) matched by road number (`ref`).
 */
object KtvisRadarClient {
    private const val TAG = "KtvisRadarClient"
    private const val PORTAL_BASE = "https://gis.ktvis.lt/arcgis"
    private const val KTVIS_APP_ID = "c77224aca7924495932f6070bb897b23"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun fetchOfficialRadarsAndSectors(): KtvisSyncResult = withContext(Dispatchers.IO) {
        try {
            val appDataJson = getJson("$PORTAL_BASE/sharing/rest/content/items/$KTVIS_APP_ID/data?f=json")
            val webmapId = appDataJson?.optJSONObject("values")?.optString("webmap").orEmpty()
                .ifBlank { appDataJson?.optString("webmap").orEmpty() }

            val webmapJson = if (webmapId.isNotBlank()) {
                getJson("$PORTAL_BASE/sharing/rest/content/items/$webmapId/data?f=json")
            } else null

            val opLayers = webmapJson?.optJSONArray("operationalLayers") ?: JSONArray()
            val queryTargets = mutableListOf<Pair<String, String>>() // (layerTitle, layerQueryBaseUrl)

            for (i in 0 until opLayers.length()) {
                val layerObj = opLayers.optJSONObject(i) ?: continue
                val title = layerObj.optString("title", "KTVIS")
                val rawUrl = normalizeUrl(layerObj.optString("url"))
                if (rawUrl.isBlank()) continue

                val trimmed = rawUrl.trimEnd('/')
                if (trimmed.matches(Regex(".*/(MapServer|FeatureServer)/\\d+$", RegexOption.IGNORE_CASE))) {
                    queryTargets += title to trimmed
                } else if (trimmed.endsWith("/MapServer", ignoreCase = true) ||
                    trimmed.endsWith("/FeatureServer", ignoreCase = true)
                ) {
                    val serviceMeta = getJson("$trimmed?f=json")
                    val sublayers = serviceMeta?.optJSONArray("layers")
                    if (sublayers != null && sublayers.length() > 0) {
                        for (j in 0 until sublayers.length()) {
                            val sub = sublayers.optJSONObject(j) ?: continue
                            val subId = sub.optInt("id", -1)
                            val subName = sub.optString("name", title)
                            if (subId >= 0) {
                                queryTargets += subName to "$trimmed/$subId"
                            }
                        }
                    }
                }
            }

            val radars = mutableListOf<RoadAlert>()
            val sectors = mutableListOf<SpeedSector>()
            val missingKtvisSpeedSectorIds = mutableSetOf<String>()

            queryTargets.distinctBy { it.second }.forEachIndexed { layerIdx, (layerTitle, layerUrl) ->
                val queryUrl =
                    "$layerUrl/query?where=1%3D1&outFields=*&outSR=4326&returnGeometry=true&resultRecordCount=1500&f=json"
                val layerResponse = getJson(queryUrl) ?: return@forEachIndexed
                if (layerResponse.has("error")) return@forEachIndexed

                val geometryType = layerResponse.optString("geometryType", "")
                val features = layerResponse.optJSONArray("features") ?: return@forEachIndexed

                for (fIdx in 0 until features.length()) {
                    val feature = features.optJSONObject(fIdx) ?: continue
                    val attrs = feature.optJSONObject("attributes") ?: JSONObject()
                    val geom = feature.optJSONObject("geometry") ?: continue

                    if (isFeatureInactiveOrRemoved(attrs)) continue

                    val objId = extractObjectId(attrs, fIdx)
                    val isPolyline = geometryType.contains("Polyline", ignoreCase = true) || geom.has("paths")
                    val isPoint = geometryType.contains("Point", ignoreCase = true) ||
                        (geom.has("x") && geom.has("y")) ||
                        geom.has("points")

                    if (isPolyline) {
                        val paths = geom.optJSONArray("paths") ?: continue
                        val rawPoints = extractLongestPolyline(paths)
                        if (rawPoints.size >= 2) {
                            val (parsedDirection, directionNote) = parseDirection(attrs, layerTitle)
                            val baseSimplified = SectorSpeedEngine.downsamplePolyline(rawPoints, maxPoints = 64)
                            val orientedPoints = if (parsedDirection == SectorDirection.REVERSE) {
                                baseSimplified.reversed()
                            } else {
                                baseSimplified
                            }
                            val start = orientedPoints.first()
                            val end = orientedPoints.last()
                            val distMeters = SectorSpeedEngine.polylineDistanceMeters(orientedPoints)
                                .roundToInt()
                                .coerceIn(100, 100_000)
                            val explicitKtvisLimit = extractExplicitKtvisSpeedLimit(attrs, layerTitle)
                            val sectorId = "ktvis_sec_${layerIdx}_$objId"
                            if (explicitKtvisLimit == null) {
                                missingKtvisSpeedSectorIds += sectorId
                            }
                            val label = buildSectorName(attrs, layerTitle, objId)
                            val fallbackDefault = inferDefaultLithuaniaSectorSpeed(label, start, end)
                            val speedLimit = explicitKtvisLimit ?: fallbackDefault

                            sectors += SpeedSector(
                                id = sectorId,
                                creatorUid = KTVIS_OFFICIAL_UID,
                                creatorName = "KTVIS (Via Lietuva)",
                                name = label,
                                startLat = start.first,
                                startLng = start.second,
                                endLat = end.first,
                                endLng = end.second,
                                routePoints = orientedPoints.map { encodeLatLng(it.first, it.second) },
                                distanceMeters = distMeters,
                                speedLimitKmh = speedLimit,
                                originalKtvisLimitKmh = speedLimit,
                                active = true,
                                direction = parsedDirection,
                                directionNote = directionNote
                            )
                        }
                    } else if (isPoint) {
                        val pointCoords = extractPointCoordinates(geom) ?: continue
                        if (!isInsideLithuania(pointCoords.first, pointCoords.second)) continue
                        val explicitLimit = extractExplicitKtvisSpeedLimit(attrs, layerTitle)
                        val note = buildPointNote(attrs, layerTitle, explicitLimit)
                        val isDuplicatePoint = radars.any { existing ->
                            SectorSpeedEngine.haversineMeters(
                                existing.latitude,
                                existing.longitude,
                                pointCoords.first,
                                pointCoords.second
                            ) < 35.0
                        }
                        if (!isDuplicatePoint) {
                            radars += RoadAlert(
                                id = "ktvis_pt_${layerIdx}_$objId",
                                reporterUid = KTVIS_OFFICIAL_UID,
                                reporterName = "KTVIS (Via Lietuva)",
                                reporterCar = if (explicitLimit != null) "$explicitLimit km/h matuoklis" else "Oficialus matuoklis",
                                type = AlertType.SPEED_CAMERA.name,
                                note = note,
                                latitude = pointCoords.first,
                                longitude = pointCoords.second,
                                confirmCount = 1,
                                dismissCount = 0,
                                votedUids = emptyList(),
                                active = true
                            )
                        }
                    }
                }
            }

            // Supplement stationary speed cameras with verified OpenStreetMap Lithuania speed_camera nodes
            // (covers municipal city radars in Vilnius, Kaunas, Klaipėda, etc. and validates exact road coordinates)
            val osmCameras = try {
                OsmRoadDataClient.fetchLithuaniaOsmSpeedCameras()
            } catch (_: Exception) {
                emptyList()
            }
            for (osmCam in osmCameras) {
                val alreadyInKtvis = radars.any { ktvisCam ->
                    SectorSpeedEngine.haversineMeters(
                        ktvisCam.latitude,
                        ktvisCam.longitude,
                        osmCam.latitude,
                        osmCam.longitude
                    ) <= 115.0
                }
                if (!alreadyInKtvis) {
                    radars += osmCam
                }
            }

            // Enrich KTVIS sector speed limits using 3-point ref-aware OpenStreetMap lookup + KET legal road rules
            val uniqueSectors = sectors.distinctBy { it.id }
            val enrichedSectors = enrichSectorsWithOsrmAndOpenMapSpeedLimits(
                sectors = uniqueSectors,
                missingKtvisSpeedSectorIds = missingKtvisSpeedSectorIds
            )

            KtvisSyncResult(
                radars = radars.distinctBy { it.id },
                sectors = enrichedSectors,
                errorMessage = if (radars.isEmpty() && enrichedSectors.isEmpty()) {
                    "KTVIS sluoksniuose matuoklių įrašų nerasta"
                } else null
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync KTVIS radar layers", e)
            KtvisSyncResult(
                radars = emptyList(),
                sectors = emptyList(),
                errorMessage = "KTVIS sinchronizacijos klaida: ${e.localizedMessage ?: "tinklo triktis"}"
            )
        }
    }

    private fun isFeatureInactiveOrRemoved(attrs: JSONObject): Boolean {
        val statusRaw = findFirstAttr(
            attrs,
            listOf("busena", "būsena", "status", "veikimas", "aktyvus")
        )?.lowercase(Locale.ROOT)?.trim() ?: return false
        val inactiveTokens = listOf("neveik", "išmont", "ismont", "panaik", "archyv", "neaktyv", "demont")
        return inactiveTokens.any { statusRaw.contains(it) }
    }

    private fun extractPointCoordinates(geom: JSONObject): Pair<Double, Double>? {
        val rawX = geom.optDouble("x", Double.NaN)
        val rawY = geom.optDouble("y", Double.NaN)
        if (!rawX.isNaN() && !rawY.isNaN()) {
            normalizeToWgs84(rawX, rawY)?.let { return it }
        }
        val pointsArr = geom.optJSONArray("points")
        if (pointsArr != null && pointsArr.length() > 0) {
            val pt0 = pointsArr.optJSONArray(0)
            if (pt0 != null && pt0.length() >= 2) {
                val px = pt0.optDouble(0, Double.NaN)
                val py = pt0.optDouble(1, Double.NaN)
                normalizeToWgs84(px, py)?.let { return it }
            }
        }
        return null
    }

    private fun isInsideLithuania(lat: Double, lng: Double): Boolean =
        lat in 53.88..56.46 && lng in 20.90..26.88

    private fun parseDirection(attrs: JSONObject, layerTitle: String): Pair<SectorDirection, String> {
        val dirRaw = findFirstAttr(
            attrs,
            listOf(
                "kryptis",
                "kelio_kryptis",
                "krypties",
                "eismo_krypt",
                "matavimo_krypt",
                "puse",
                "kelio_puse",
                "direction",
                "dir"
            )
        )
        val combinedText = buildString {
            if (!dirRaw.isNullOrBlank()) append(dirRaw).append(' ')
            findFirstAttr(attrs, listOf("apras", "pastab", "koment", "pavadinim", "ruoz"))?.let {
                append(it).append(' ')
            }
            append(layerTitle)
        }.lowercase(Locale.ROOT)

        val dirLower = dirRaw?.lowercase(Locale.ROOT)?.trim().orEmpty()

        val bidirectionalTokens = listOf(
            "abiem", "abipus", "dvipus", "both", "į abi", "i abi", "abi krypt",
            "k+d", "d+k", "k/d", "d/k", "a ir b", "a/b", "kairė ir dešinė", "kaire ir desine",
            "didėj. ir mažėj", "didej. ir mazej", "didėjanč. ir mažėjanč", "abiejuose"
        )
        if (bidirectionalTokens.any { dirLower.contains(it) || combinedText.contains(it) } ||
            ((combinedText.contains("didėj") || combinedText.contains("didej")) &&
                (combinedText.contains("mažėj") || combinedText.contains("mazej")))
        ) {
            val cleanNote = dirRaw?.takeIf { it.isNotBlank() } ?: "Abiem kryptimis"
            return SectorDirection.BIDIRECTIONAL to cleanNote
        }

        val reverseTokens = listOf(
            "mažėj", "mazej", "maž.", "maz.", "atgal", "priešing", "priesing",
            "kair", "b->a", "b - a", "km maž", "km maz", "decreasing", "reverse"
        )
        if (dirLower == "k" || dirLower == "k." || dirLower == "-" || (dirLower == "2" && combinedText.contains("krypt")) ||
            reverseTokens.any { dirLower.contains(it) || combinedText.contains(it) }
        ) {
            val cleanNote = dirRaw?.takeIf { it.isNotBlank() } ?: "Mažėjančio km kryptimi"
            return SectorDirection.REVERSE to cleanNote
        }

        val forwardTokens = listOf(
            "didėj", "didej", "did.", "pirmyn", "dešin", "desin",
            "a->b", "a - b", "km did", "increasing", "forward"
        )
        if (dirLower == "d" || dirLower == "d." || dirLower == "+" ||
            forwardTokens.any { dirLower.contains(it) || combinedText.contains(it) }
        ) {
            val cleanNote = dirRaw?.takeIf { it.isNotBlank() } ?: "Didėjančio km kryptimi"
            return SectorDirection.FORWARD to cleanNote
        }

        val kmStart = findFirstDoubleAttr(attrs, listOf("km_nuo", "pradzia_km", "nuo_km", "km_prad", "from_km"))
        val kmEnd = findFirstDoubleAttr(attrs, listOf("km_iki", "pabaiga_km", "iki_km", "km_pab", "to_km"))
        if (kmStart != null && kmEnd != null && abs(kmStart - kmEnd) > 0.05) {
            return if (kmStart > kmEnd) {
                SectorDirection.REVERSE to String.format(Locale.US, "Mažėjančio km (%.1f → %.1f km)", kmStart, kmEnd)
            } else {
                SectorDirection.FORWARD to String.format(Locale.US, "Didėjančio km (%.1f → %.1f km)", kmStart, kmEnd)
            }
        }

        return SectorDirection.BIDIRECTIONAL to "Abiem kryptimis"
    }

    private fun findFirstDoubleAttr(attrs: JSONObject, substrings: List<String>): Double? {
        val raw = findFirstAttr(attrs, substrings) ?: return null
        return raw.replace(",", ".").let { Regex("-?\\d+(?:\\.\\d+)?").find(it)?.value?.toDoubleOrNull() }
    }

    private fun getJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TRASAMotorsportApp/1.0 (Android)")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                if (!body.trimStart().startsWith("{")) return null
                JSONObject(body)
            }
        } catch (e: Exception) {
            Log.d(TAG, "GET $url failed: ${e.message}")
            null
        }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.removePrefix("http://")
            trimmed.startsWith("/") -> "https://gis.ktvis.lt$trimmed"
            else -> trimmed
        }
    }

    private fun extractLongestPolyline(paths: JSONArray): List<Pair<Double, Double>> {
        var best = emptyList<Pair<Double, Double>>()
        for (p in 0 until paths.length()) {
            val pathArr = paths.optJSONArray(p) ?: continue
            val pts = ArrayList<Pair<Double, Double>>(pathArr.length())
            for (k in 0 until pathArr.length()) {
                val coord = pathArr.optJSONArray(k) ?: continue
                if (coord.length() < 2) continue
                val x = coord.optDouble(0, Double.NaN)
                val y = coord.optDouble(1, Double.NaN)
                val latLng = normalizeToWgs84(x, y) ?: continue
                pts += latLng
            }
            if (pts.size > best.size) {
                best = pts
            }
        }
        return best
    }

    /**
     * Converts Esri (x, y) into WGS84 (lat, lng).
     * Handles WGS84 directly (including swapped lat/lng), Lithuanian LKS-94 (EPSG:3346), and Web Mercator (EPSG:3857).
     */
    private fun normalizeToWgs84(x: Double, y: Double): Pair<Double, Double>? {
        if (x.isNaN() || y.isNaN()) return null
        // 1. Standard WGS84 (x = lng 20..27, y = lat 53..57)
        if (y in 53.85..56.50 && x in 20.85..26.90) {
            return y to x
        }
        // Swapped WGS84 (x = lat, y = lng)
        if (x in 53.85..56.50 && y in 20.85..26.90) {
            return x to y
        }
        // 2. Lithuanian LKS-94 (EPSG:3346): Easting ~300,000..750,000, Northing ~5,950,000..6,300,000
        if (x in 250_000.0..780_000.0 && y in 5_900_000.0..6_350_000.0) {
            return EismoinfoClient.lks94ToWgs84(x, y)
        }
        if (y in 250_000.0..780_000.0 && x in 5_900_000.0..6_350_000.0) {
            return EismoinfoClient.lks94ToWgs84(y, x)
        }
        // 3. Web Mercator fallback (EPSG:3857 / 102100)
        if (abs(x) in 1_000_000.0..20_037_509.0 && abs(y) in 1_000_000.0..20_037_509.0) {
            val lng = (x / 20037508.34) * 180.0
            val latRad = 2.0 * atan(exp((y / 20037508.34) * PI)) - PI / 2.0
            val lat = latRad * 180.0 / PI
            if (isInsideLithuania(lat, lng)) {
                return lat to lng
            }
        }
        return null
    }

    private fun extractObjectId(attrs: JSONObject, fallbackIndex: Int): String {
        val keys = attrs.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.equals("OBJECTID", true) || k.equals("FID", true) || k.equals("ID", true)) {
                val v = attrs.opt(k)?.toString()?.trim()
                if (!v.isNullOrBlank() && v != "null") return v
            }
        }
        return fallbackIndex.toString()
    }

    /**
     * Strictly parses explicit speed limit fields (e.g. `leistinas_greitis`, `greicio_riba`, `maxspeed`, `vmax`, `90 km/h`)
     * WITHOUT matching road numbers like "102", "130", "141"!
     */
    private fun extractExplicitKtvisSpeedLimit(
        attrs: JSONObject,
        layerTitle: String
    ): Int? {
        val validLimits = setOf(30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130)
        val explicitSpeedKeys = setOf(
            "leistinas_greitis", "leist_greitis", "greicio_riba", "greičio_riba",
            "rib_greitis", "max_greitis", "maxspeed", "speed_limit", "speedlimit",
            "vmax", "riba_kmh", "greitis_kmh"
        )
        val explicitKmhRegex = Regex("\\b(30|40|50|60|70|80|90|100|110|120|130)\\s*(?:km\\s*/\\s*h|kmh)\\b", RegexOption.IGNORE_CASE)

        val keys = attrs.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val kl = k.lowercase(Locale.ROOT).trim()
            val raw = attrs.opt(k)?.toString()?.trim() ?: continue
            if (raw.isBlank() || raw.equals("null", ignoreCase = true)) continue

            if (kl in explicitSpeedKeys ||
                ((kl.contains("riba") || kl.contains("limit") || kl.contains("vmax") || kl == "greitis") &&
                    !kl.contains("vidutin") && !kl.contains("matuok") && !kl.contains("pavadin") && !kl.contains("kel"))
            ) {
                val cleanNum = raw.toDoubleOrNull()?.roundToInt()
                    ?: Regex("^\\s*(\\d{2,3})(?:\\s*km/?h)?\\s*$", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (cleanNum != null && cleanNum in validLimits) {
                    return cleanNum
                }
            }

            val kmhMatch = explicitKmhRegex.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (kmhMatch != null && kmhMatch in validLimits) {
                return kmhMatch
            }
        }

        explicitKmhRegex.find(layerTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            if (it in validLimits) return it
        }

        return null
    }

    private fun extractRoadRefFromSectorName(name: String): String {
        val clean = name.uppercase(Locale.ROOT)
        Regex("\\b(A[1-9]|A1[0-9]|A2[0-1])\\b").find(clean)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("^\\s*([1-9]\\d{2,3})\\b").find(clean)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("\\b([1-9]\\d{2,3})\\s*•").find(clean)?.groupValues?.getOrNull(1)?.let { return it }
        return ""
    }

    /**
     * Infers the legal Lithuanian KET default speed limit for a KTVIS sector based on road number and season.
     */
    private fun inferDefaultLithuaniaSectorSpeed(
        sectorName: String,
        start: Pair<Double, Double>,
        end: Pair<Double, Double>
    ): Int {
        val isWinter = OsmRoadDataClient.isLithuaniaWinterSeason()
        val ref = extractRoadRefFromSectorName(sectorName)
        val lowerName = sectorName.lowercase(Locale.ROOT)
        val isUrbanStreet = lowerName.contains(" g.") ||
            lowerName.contains(" gatv") ||
            lowerName.contains(" pr.") ||
            lowerName.contains(" prospekt") ||
            lowerName.contains(" al.")

        if (isUrbanStreet && !lowerName.contains("aplinkkel")) {
            return 50
        }
        return when (ref) {
            "A2" -> if (isWinter) 110 else 130
            "A1" -> {
                // West of Kaunas (~23.85° E) A1 is motorway (130/110); East of Kaunas (Vilnius-Kaunas) is expressway (110/100)
                val midLng = (start.second + end.second) / 2.0
                if (midLng < 23.82) {
                    if (isWinter) 110 else 130
                } else {
                    if (isWinter) 100 else 110
                }
            }
            "A5" -> {
                // Southern A5 motorway section toward Polish border / Marijampolė
                val midLat = (start.first + end.first) / 2.0
                if (midLat < 54.72) {
                    if (isWinter) 110 else 130
                } else {
                    90
                }
            }
            else -> 90
        }
    }

    /**
     * Resolves KTVIS sector speed limits using 3-point ref-aware OpenStreetMap maxspeed tags
     * cross-checked with Lithuanian KET road classification rules.
     */
    private suspend fun enrichSectorsWithOsrmAndOpenMapSpeedLimits(
        sectors: List<SpeedSector>,
        missingKtvisSpeedSectorIds: Set<String>
    ): List<SpeedSector> = coroutineScope {
        if (sectors.isEmpty()) return@coroutineScope sectors
        try {
            val sampleQueries = sectors.map { sec ->
                val pts = sec.decodedRoutePoints()
                val p25 = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.25f)
                val p50 = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.50f)
                val p75 = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.75f)
                val ref = extractRoadRefFromSectorName(sec.name)
                OsmRoadDataClient.SectorSampleQuery(
                    sectorId = sec.id,
                    roadRef = ref,
                    points = listOf(p25, p50, p75)
                )
            }

            val osmLimits = try {
                OsmRoadDataClient.fetchBatchSectorSpeedLimits(sampleQueries)
            } catch (_: Exception) {
                emptyMap()
            }

            // Query OSRM only for sectors where both KTVIS and 3-point OSM had no match
            val osrmLimits = mutableMapOf<String, Int>()
            val targetsForOsrm = sectors.filter { sec ->
                sec.id in missingKtvisSpeedSectorIds && osmLimits[sec.id] == null
            }

            targetsForOsrm.chunked(8).forEach { batch ->
                val results = batch.map { sec ->
                    async(Dispatchers.IO) {
                        sec.id to resolveSectorSpeedLimitViaOsrm(sec)
                    }
                }.awaitAll()
                results.forEach { (id, limit) ->
                    if (limit != null && limit in 30..130) {
                        osrmLimits[id] = limit
                    }
                }
            }

            sectors.map { sec ->
                if (sec.id !in missingKtvisSpeedSectorIds) {
                    // Explicit KTVIS speed attribute was present
                    sec
                } else {
                    val osmLimit = osmLimits[sec.id]
                    val osrmLimit = osrmLimits[sec.id]
                    val ketFallback = inferDefaultLithuaniaSectorSpeed(
                        sectorName = sec.name,
                        start = sec.startLat to sec.startLng,
                        end = sec.endLat to sec.endLng
                    )
                    val resolvedLimit = osmLimit ?: osrmLimit ?: ketFallback
                    if (resolvedLimit in 30..130) {
                        sec.copy(
                            speedLimitKmh = resolvedLimit,
                            originalKtvisLimitKmh = resolvedLimit
                        )
                    } else {
                        sec
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "OSRM + OSM speed limit enrichment skipped: ${e.message}")
            sectors
        }
    }

    /**
     * Fallback OSRM speed resolver calibrated to Lithuanian KET legal limits (accounting for OSRM's ~78% ETA scaling on rural roads).
     */
    private fun resolveSectorSpeedLimitViaOsrm(sector: SpeedSector): Int? {
        return try {
            val pts = sector.decodedRoutePoints()
            val start = pts.firstOrNull() ?: (sector.startLat to sector.startLng)
            val mid = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.5f)
            val end = pts.lastOrNull() ?: (sector.endLat to sector.endLng)

            val base = SelfHostedServerConfig.getOsrmBaseUrls().firstOrNull()?.trimEnd('/')
                ?: "https://router.project-osrm.org"
            val coords = String.format(
                Locale.US,
                "%.5f,%.5f;%.5f,%.5f;%.5f,%.5f",
                start.second, start.first,
                mid.second, mid.first,
                end.second, end.first
            )
            val url = "$base/route/v1/driving/$coords?overview=false&steps=true&annotations=speed,duration,distance"
            val root = getJson(url) ?: return null
            val routes = root.optJSONArray("routes") ?: return null
            if (routes.length() == 0) return null
            val route0 = routes.getJSONObject(0)
            val legs = route0.optJSONArray("legs") ?: return null

            val segmentSpeedsKmh = mutableListOf<Double>()
            val refs = mutableListOf<String>()
            val names = mutableListOf<String>()

            for (l in 0 until legs.length()) {
                val leg = legs.optJSONObject(l) ?: continue
                val annotation = leg.optJSONObject("annotation")
                val speedsArr = annotation?.optJSONArray("speed")
                if (speedsArr != null) {
                    for (s in 0 until speedsArr.length()) {
                        val mps = speedsArr.optDouble(s, Double.NaN)
                        if (!mps.isNaN() && mps > 1.0) {
                            segmentSpeedsKmh += (mps * 3.6)
                        }
                    }
                }
                val steps = leg.optJSONArray("steps")
                if (steps != null) {
                    for (st in 0 until steps.length()) {
                        val stepObj = steps.optJSONObject(st) ?: continue
                        val ref = stepObj.optString("ref").trim()
                        if (ref.isNotBlank()) refs += ref
                        val name = stepObj.optString("name").trim()
                        if (name.isNotBlank()) names += name
                        val dist = stepObj.optDouble("distance", 0.0)
                        val dur = stepObj.optDouble("duration", 0.0)
                        if (dist > 80.0 && dur > 1.0 && speedsArr == null) {
                            segmentSpeedsKmh += ((dist / dur) * 3.6)
                        }
                    }
                }
            }

            if (segmentSpeedsKmh.isEmpty()) return null

            val sortedSpeeds = segmentSpeedsKmh.sorted()
            val p75Index = ((sortedSpeeds.size - 1) * 0.75).roundToInt().coerceIn(0, sortedSpeeds.lastIndex)
            val osrmCruiseKmh = sortedSpeeds[p75Index]

            val combinedRef = (refs.joinToString(" ") + " " + sector.name).uppercase(Locale.ROOT)
            val combinedName = (names.joinToString(" ") + " " + sector.name).lowercase(Locale.ROOT)
            val isWinter = OsmRoadDataClient.isLithuaniaWinterSeason()

            val isMagistralinisA = Regex("\\bA([1-9]|1[0-9]|2[0-1])\\b").containsMatchIn(combinedRef)
            val isHighSpeedHighwayA = Regex("\\b(A1|A2|A5)\\b").containsMatchIn(combinedRef)
            val isRegionalOrKrasto = Regex("\\b([1-9]\\d{2,3})\\b").containsMatchIn(combinedRef) && !isMagistralinisA
            val isUrbanStreet = (combinedName.contains(" g.") ||
                combinedName.contains(" gatv") ||
                combinedName.contains(" pr.") ||
                combinedName.contains(" prospekt") ||
                combinedName.contains(" al.")) && !combinedName.contains("aplinkkel")

            // Calibrated to OSRM car.lua speed profile (where rural 90 km/h roads model at 62..78 km/h ETA speed)
            val rawSnapped = when {
                osrmCruiseKmh >= 110.0 -> if (isWinter) 110 else 130
                osrmCruiseKmh >= 94.0 -> if (isWinter) 100 else 110
                osrmCruiseKmh >= 60.0 -> if (isUrbanStreet) 70 else 90
                osrmCruiseKmh >= 50.0 -> if (isUrbanStreet) 50 else 70
                else -> 50
            }

            return when {
                isRegionalOrKrasto -> rawSnapped.coerceIn(70, 90)
                isHighSpeedHighwayA -> rawSnapped.coerceIn(90, 130)
                isMagistralinisA -> rawSnapped.coerceIn(70, 110)
                isUrbanStreet -> rawSnapped.coerceIn(50, 80)
                else -> rawSnapped.coerceIn(50, 90)
            }
        } catch (e: Exception) {
            Log.d(TAG, "OSRM sector speed lookup failed for ${sector.id}: ${e.message}")
            null
        }
    }

    private fun buildSectorName(attrs: JSONObject, layerTitle: String, objId: String): String {
        val roadNum = findFirstAttr(attrs, listOf("kelio_nr", "kel_nr", "nr", "road_nr", "road_no", "kelias"))
        val roadName = findFirstAttr(attrs, listOf("pavadinim", "ruoz", "name", "title", "apras", "vieta"))
        val parts = listOfNotNull(
            roadNum?.takeIf { it.isNotBlank() },
            roadName?.takeIf { it.isNotBlank() && it != roadNum }
        )
        return when {
            parts.isNotEmpty() -> parts.joinToString(" • ").take(72)
            layerTitle.isNotBlank() -> "$layerTitle #$objId".take(72)
            else -> "KTVIS sektorius #$objId"
        }
    }

    private fun buildPointNote(attrs: JSONObject, layerTitle: String, explicitLimit: Int?): String {
        val roadNum = findFirstAttr(attrs, listOf("kelio_nr", "kel_nr", "nr", "road_nr", "kelias"))
        val km = findFirstAttr(attrs, listOf("km", "kilometr", "vieta", "pavadinim", "apras"))
        val dir = findFirstAttr(attrs, listOf("kryptis", "kelio_kryptis", "puse"))
        val limitLabel = explicitLimit?.let { "Leistinas greitis: $it km/h" }
        val parts = listOfNotNull(
            roadNum?.takeIf { it.isNotBlank() },
            km?.takeIf { it.isNotBlank() && it != roadNum },
            dir?.takeIf { it.isNotBlank() && it != km && it != roadNum },
            limitLabel
        )
        return if (parts.isNotEmpty()) {
            parts.joinToString(" • ").take(140)
        } else {
            layerTitle.ifBlank { "Oficialus KTVIS greičio matuoklis" }.take(140)
        }
    }

    private fun findFirstAttr(attrs: JSONObject, substrings: List<String>): String? {
        val allKeys = mutableListOf<String>()
        val it = attrs.keys()
        while (it.hasNext()) allKeys += it.next()
        for (sub in substrings) {
            val match = allKeys.firstOrNull { it.lowercase(Locale.ROOT).contains(sub) } ?: continue
            val value = attrs.opt(match)?.toString()?.trim()
            if (!value.isNullOrBlank() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return null
    }

    fun encodeLatLng(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.5f,%.5f", lat, lng)

    const val KTVIS_OFFICIAL_UID = "ktvis_official"
}
