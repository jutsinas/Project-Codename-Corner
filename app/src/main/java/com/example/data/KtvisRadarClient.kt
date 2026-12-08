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
 * Properly parses KTVIS measurement directions (didėjantis km, mažėjantis km, abiem kryptimis),
 * orients single-direction sector polylines from entry gate -> exit gate, and resolves sector
 * speed limits via OSRM + OpenStreetMap when KTVIS omits explicit speed limit attributes.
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
                ?: return@withContext KtvisSyncResult(
                    emptyList(),
                    emptyList(),
                    "Nepavyko pasiekti KTVIS portalo (gis.ktvis.lt)"
                )

            val webmapId = appDataJson.optJSONObject("values")?.optString("webmap").orEmpty()
                .ifBlank { appDataJson.optString("webmap").orEmpty() }
            if (webmapId.isBlank()) {
                return@withContext KtvisSyncResult(
                    emptyList(),
                    emptyList(),
                    "KTVIS žemėlapio konfigūracija nerasta"
                )
            }

            val webmapJson = getJson("$PORTAL_BASE/sharing/rest/content/items/$webmapId/data?f=json")
                ?: return@withContext KtvisSyncResult(
                    emptyList(),
                    emptyList(),
                    "Nepavyko nuskaityti KTVIS sluoksnių"
                )

            val opLayers = webmapJson.optJSONArray("operationalLayers") ?: JSONArray()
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

                    val objId = extractObjectId(attrs, fIdx)
                    val isPolyline = geometryType.contains("Polyline", ignoreCase = true) || geom.has("paths")
                    val isPoint = geometryType.contains("Point", ignoreCase = true) || (geom.has("x") && geom.has("y"))

                    if (isPolyline) {
                        val paths = geom.optJSONArray("paths") ?: continue
                        val rawPoints = extractLongestPolyline(paths)
                        if (rawPoints.size >= 2) {
                            val (parsedDirection, directionNote) = parseDirection(attrs, layerTitle)
                            val baseSimplified = SectorSpeedEngine.downsamplePolyline(rawPoints, maxPoints = 64)
                            // KTVIS LRS polylines run along increasing road km; reverse vertices when measuring decreasing km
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
                            val speedLimit = explicitKtvisLimit ?: 90
                            val label = buildSectorName(attrs, layerTitle, objId)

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
                        val rawX = geom.optDouble("x", Double.NaN)
                        val rawY = geom.optDouble("y", Double.NaN)
                        val latLng = normalizeToWgs84(rawX, rawY) ?: continue
                        val note = buildPointNote(attrs, layerTitle)
                        radars += RoadAlert(
                            id = "ktvis_pt_${layerIdx}_$objId",
                            reporterUid = KTVIS_OFFICIAL_UID,
                            reporterName = "KTVIS (Via Lietuva)",
                            reporterCar = "Oficialus matuoklis",
                            type = AlertType.SPEED_CAMERA.name,
                            note = note,
                            latitude = latLng.first,
                            longitude = latLng.second,
                            confirmCount = 1,
                            dismissCount = 0,
                            votedUids = emptyList(),
                            active = true
                        )
                    }
                }
            }

            // Enrich KTVIS sector speed limits using OSRM route speed/road metadata + OpenStreetMap maxspeed tags
            // whenever KTVIS did not provide explicit speed data (or to refine road limits on A1..A21 / regional roads).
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

    /**
     * Parses KTVIS sector measurement direction from ArcGIS feature attributes and layer title.
     * Supports Lithuanian terms used in Via Lietuva / KTVIS datasets:
     * - "abiem kryptimis" / "abi" / "dvipusė" / "K+D" / "A ir B" -> BIDIRECTIONAL
     * - "mažėjantis kilometražas" / "mažėj." / "kairė" / "atgal" / km_nuo > km_iki -> REVERSE
     * - "didėjantis kilometražas" / "didėj." / "dešinė" / "pirmyn" / km_nuo < km_iki -> FORWARD
     */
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

        // 1. Explicit bidirectional check (highest priority so "didėj. ir mažėj." isn't misread as one-way)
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

        // 2. Explicit decreasing km / left-side / reverse direction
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

        // 3. Explicit increasing km / right-side / forward direction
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

        // 4. Fallback: compare start km vs end km if numeric attributes exist
        val kmStart = findFirstDoubleAttr(attrs, listOf("km_nuo", "pradzia_km", "nuo_km", "km_prad", "from_km"))
        val kmEnd = findFirstDoubleAttr(attrs, listOf("km_iki", "pabaiga_km", "iki_km", "km_pab", "to_km"))
        if (kmStart != null && kmEnd != null && abs(kmStart - kmEnd) > 0.05) {
            return if (kmStart > kmEnd) {
                SectorDirection.REVERSE to String.format(Locale.US, "Mažėjančio km (%.1f → %.1f km)", kmStart, kmEnd)
            } else {
                SectorDirection.FORWARD to String.format(Locale.US, "Didėjančio km (%.1f → %.1f km)", kmStart, kmEnd)
            }
        }

        // 5. Safe fallback when KTVIS feature omits direction metadata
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
     * Converts Esri (x, y) into (lat, lng). Handles WGS84 directly and Web Mercator (EPSG:3857) if returned.
     */
    private fun normalizeToWgs84(x: Double, y: Double): Pair<Double, Double>? {
        if (x.isNaN() || y.isNaN()) return null
        if (abs(x) <= 180.0 && abs(y) <= 90.0) {
            return y to x
        }
        // Web Mercator fallback (EPSG:3857 / 102100)
        if (abs(x) in 1_000_000.0..20_037_509.0 && abs(y) in 1_000_000.0..20_037_509.0) {
            val lng = (x / 20037508.34) * 180.0
            val latRad = 2.0 * atan(exp((y / 20037508.34) * PI)) - PI / 2.0
            val lat = latRad * 180.0 / PI
            if (lat in -85.0..85.0 && lng in -180.0..180.0) {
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
     * Strictly parses explicit speed limit fields (e.g. `leistinas_greitis`, `greicio_riba`, `maxspeed`, `vmax`, `70 km/h`)
     * WITHOUT accidentally matching layer titles like "Vidutinio greičio matuokliai" + road numbers like "102", "130", "141"!
     * Returns `null` when KTVIS did not provide explicit speed limit data so the caller can resolve it from OSRM.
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

            // 1. Direct numeric speed limit column (must NOT be layer/type/name column that contains road numbers like 102/130)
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

            // 2. Explicit "XX km/h" text inside notes/descriptions
            val kmhMatch = explicitKmhRegex.find(raw)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (kmhMatch != null && kmhMatch in validLimits) {
                return kmhMatch
            }
        }

        // Check layerTitle only if it explicitly writes "XX km/h"
        explicitKmhRegex.find(layerTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
            if (it in validLimits) return it
        }

        return null
    }

    /**
     * Resolves KTVIS sector speed limits using OSRM (`route/v1/driving` with `annotations=speed,duration,distance` & `steps=true`)
     * combined with OpenStreetMap `maxspeed` tags whenever KTVIS does not provide explicit speed limit data.
     */
    private suspend fun enrichSectorsWithOsrmAndOpenMapSpeedLimits(
        sectors: List<SpeedSector>,
        missingKtvisSpeedSectorIds: Set<String>
    ): List<SpeedSector> = coroutineScope {
        if (sectors.isEmpty()) return@coroutineScope sectors
        try {
            val midpoints = sectors.map { sec ->
                val pts = sec.decodedRoutePoints()
                val mid = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.5f)
                sec.id to mid
            }
            val osmLimits = try {
                OsmRoadDataClient.fetchBatchSectorSpeedLimits(midpoints)
            } catch (_: Exception) {
                emptyMap()
            }

            // For sectors where KTVIS omitted speed data, query OSRM in parallel chunks of 8
            val osrmLimits = mutableMapOf<String, Int>()
            val targetsForOsrm = sectors.filter { sec ->
                sec.id in missingKtvisSpeedSectorIds || osmLimits[sec.id] == null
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
                // When KTVIS didn't provide speed data, prefer OSRM's route-level speed evaluation
                // cross-checked with OSM maxspeed tags.
                val osrmLimit = osrmLimits[sec.id]
                val osmLimit = osmLimits[sec.id]
                val resolvedLimit = when {
                    sec.id in missingKtvisSpeedSectorIds -> osrmLimit ?: osmLimit
                    else -> osmLimit ?: osrmLimit
                }
                if (resolvedLimit != null && resolvedLimit in 30..130) {
                    sec.copy(
                        speedLimitKmh = resolvedLimit,
                        originalKtvisLimitKmh = resolvedLimit
                    )
                } else {
                    sec
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "OSRM + OSM speed limit enrichment skipped: ${e.message}")
            sectors
        }
    }

    /**
     * Queries OSRM along the KTVIS sector's entry -> midpoint -> exit coordinates to inspect
     * OSRM segment speeds (`annotations.speed`), step durations/distances, road `ref` (e.g. A1, A2, 102, 130),
     * and road `name` to derive the exact road speed limit.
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

            if (segmentSpeedsKmh.isEmpty()) {
                val totalDist = route0.optDouble("distance", 0.0)
                val totalDur = route0.optDouble("duration", 0.0)
                if (totalDist > 100.0 && totalDur > 1.0) {
                    segmentSpeedsKmh += ((totalDist / totalDur) * 3.6)
                }
            }

            if (segmentSpeedsKmh.isEmpty()) return null

            val sortedSpeeds = segmentSpeedsKmh.sorted()
            // 75th percentile speed represents the steady cruise speed along the sector in OSRM
            val p75Index = ((sortedSpeeds.size - 1) * 0.75).roundToInt().coerceIn(0, sortedSpeeds.lastIndex)
            val osrmCruiseKmh = sortedSpeeds[p75Index]

            val combinedRef = (refs.joinToString(" ") + " " + sector.name).uppercase(Locale.ROOT)
            val combinedName = (names.joinToString(" ") + " " + sector.name).lowercase(Locale.ROOT)

            val isMagistralinisA = Regex("\\bA([1-9]|1[0-9]|2[0-1])\\b").containsMatchIn(combinedRef)
            val isHighSpeedHighwayA = Regex("\\b(A1|A2|A5|A9|A11)\\b").containsMatchIn(combinedRef)
            val isRegionalOrKrasto = Regex("\\b([1-9]\\d{2,3})\\b").containsMatchIn(combinedRef) && !isMagistralinisA
            val isUrbanStreet = combinedName.contains(" g.") ||
                combinedName.contains(" gatv") ||
                combinedName.contains(" pr.") ||
                combinedName.contains(" prospekt") ||
                combinedName.contains(" al.")

            // Map OSRM's modeled cruise speed (which OSRM scales to ~85-95% of maxspeed) to Lithuanian legal limits
            val rawSnapped = when {
                osrmCruiseKmh >= 114.0 -> 130
                osrmCruiseKmh >= 98.0 -> 110
                osrmCruiseKmh >= 91.0 -> 100
                osrmCruiseKmh >= 74.0 -> 90
                osrmCruiseKmh >= 67.0 -> 80
                osrmCruiseKmh >= 56.0 -> 70
                osrmCruiseKmh >= 38.0 -> 50
                else -> 40
            }

            return when {
                // Krašto (101–233) & Rajoniniai (1001+) roads in Lithuania never exceed 90 km/h
                isRegionalOrKrasto -> rawSnapped.coerceIn(50, 90)
                // High-speed A-highways (A1, A2, A5, etc.)
                isHighSpeedHighwayA -> rawSnapped.coerceIn(70, 130)
                // Other A-roads (A3, A4, A6..A21)
                isMagistralinisA -> rawSnapped.coerceIn(50, 110)
                // Urban streets
                isUrbanStreet && rawSnapped > 80 -> 70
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

    private fun buildPointNote(attrs: JSONObject, layerTitle: String): String {
        val roadNum = findFirstAttr(attrs, listOf("kelio_nr", "kel_nr", "nr", "road_nr", "kelias"))
        val km = findFirstAttr(attrs, listOf("km", "kilometr", "vieta", "pavadinim", "apras"))
        val dir = findFirstAttr(attrs, listOf("kryptis", "kelio_kryptis", "puse"))
        val parts = listOfNotNull(
            roadNum?.takeIf { it.isNotBlank() },
            km?.takeIf { it.isNotBlank() && it != roadNum },
            dir?.takeIf { it.isNotBlank() && it != km && it != roadNum }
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
