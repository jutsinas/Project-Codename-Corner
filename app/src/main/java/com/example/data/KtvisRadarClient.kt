package com.example.data

import android.util.Log
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.Dispatchers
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
                            val simplified = SectorSpeedEngine.downsamplePolyline(rawPoints, maxPoints = 70)
                            val start = simplified.first()
                            val end = simplified.last()
                            val distMeters = SectorSpeedEngine.polylineDistanceMeters(simplified)
                                .roundToInt()
                                .coerceIn(100, 100_000)
                            val speedLimit = extractSpeedLimit(attrs, layerTitle)
                            val label = buildSectorName(attrs, layerTitle, objId)

                            sectors += SpeedSector(
                                id = "ktvis_sec_${layerIdx}_$objId",
                                creatorUid = KTVIS_OFFICIAL_UID,
                                creatorName = "KTVIS (Via Lietuva)",
                                name = label,
                                startLat = start.first,
                                startLng = start.second,
                                endLat = end.first,
                                endLng = end.second,
                                routePoints = simplified.map { encodeLatLng(it.first, it.second) },
                                distanceMeters = distMeters,
                                speedLimitKmh = speedLimit,
                                active = true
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

            KtvisSyncResult(
                radars = radars.distinctBy { it.id },
                sectors = sectors.distinctBy { it.id },
                errorMessage = if (radars.isEmpty() && sectors.isEmpty()) {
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

    private fun getJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TrasaMotorsportApp/1.0 (Android)")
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

    private fun extractSpeedLimit(attrs: JSONObject, layerTitle: String): Int {
        val validLimits = setOf(30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130)
        val keys = attrs.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val kl = k.lowercase(Locale.ROOT)
            if (kl.contains("greit") || kl.contains("speed") || kl.contains("riba") || kl.contains("limit") || kl.contains("vmax")) {
                val raw = attrs.opt(k)?.toString() ?: continue
                val num = Regex("\\d{2,3}").find(raw)?.value?.toIntOrNull()
                if (num != null && num in validLimits) return num
            }
        }
        val titleNum = Regex("\\b(50|70|80|90|100|110|130)\\b").find(layerTitle)?.value?.toIntOrNull()
        return titleNum ?: 90
    }

    private fun buildSectorName(attrs: JSONObject, layerTitle: String, objId: String): String {
        val roadNum = findFirstAttr(attrs, listOf("kelio_nr", "kel_nr", "nr", "road_nr", "road_no", "kelias"))
        val roadName = findFirstAttr(attrs, listOf("pavadinim", "ruoz", "name", "title", "apras", "vieta", "kryptis"))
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
        val km = findFirstAttr(attrs, listOf("km", "kilometr", "vieta", "pavadinim", "apras", "kryptis"))
        val parts = listOfNotNull(
            roadNum?.takeIf { it.isNotBlank() },
            km?.takeIf { it.isNotBlank() && it != roadNum }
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
