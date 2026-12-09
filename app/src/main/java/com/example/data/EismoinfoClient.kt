package com.example.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

data class EismoinfoSyncResult(
    val items: List<EismoinfoItem>,
    val errorMessage: String? = null
)

/**
 * Live public data client for Lithuania's official road traffic information portal eismoinfo.lt (AB "Via Lietuva").
 *
 * Fetches all real-time layers directly from eismoinfo.lt backend APIs and Via Lietuva ArcGIS REST services:
 * - Kelio darbai ir eismo ribojimai (temporary speed limits, lane closures, roadworks, restrictions)
 * - Kelių oro sąlygų stotelės - KOS (air temp, road surface temp, wind, road grip/surface state, precipitation)
 * - Kelio vaizdo kameros - CCTV (camera stations with live snapshot image URLs)
 * - Eismo sąlygos ir įvykiai (winter/surface driving conditions & active road incidents)
 * - Eismo intensyvumas ir srautas (traffic counters: vehicles/hour and average traffic speed)
 *
 * Supports WGS84 (EPSG:4326), Web Mercator (EPSG:3857), and exact Lithuanian LKS-94 (EPSG:3346) inverse projection.
 */
object EismoinfoClient {
    private const val TAG = "EismoinfoClient"
    private const val BASE_URL = "https://eismoinfo.lt"
    private const val USER_AGENT = "TRASAMotorsportApp/1.0 (Android)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(14, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun fetchAllLiveEismoinfoData(): EismoinfoSyncResult = withContext(Dispatchers.IO) {
        try {
            val allItems = coroutineScope {
                val camerasDeferred = async { fetchCameras() }
                val weatherDeferred = async { fetchWeatherStations() }
                val restrictionsDeferred = async { fetchTrafficRestrictions() }
                val conditionsDeferred = async { fetchDrivingConditions() }
                val intensityDeferred = async { fetchTrafficIntensity() }
                val gisDeferred = async { fetchViaLietuvaGisLayers() }

                val results = awaitAll(
                    camerasDeferred,
                    weatherDeferred,
                    restrictionsDeferred,
                    conditionsDeferred,
                    intensityDeferred,
                    gisDeferred
                )
                results.flatten()
            }

            // Deduplicate while preferring richer items (more telemetry fields / polylines)
            val deduped = LinkedHashMap<String, EismoinfoItem>(allItems.size)
            for (item in allItems) {
                val key = "${item.category.name}_${(item.latitude * 1000).roundToInt()}_${(item.longitude * 1000).roundToInt()}_${item.roadNumber}"
                val existing = deduped[key]
                if (existing == null || itemRichnessScore(item) > itemRichnessScore(existing)) {
                    deduped[key] = item
                }
            }

            val finalList = deduped.values.toList()
            EismoinfoSyncResult(
                items = finalList,
                errorMessage = if (finalList.isEmpty()) {
                    "Nepavyko pasiekti eismoinfo.lt tiesioginių duomenų"
                } else null
            )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to sync eismoinfo.lt data", e)
            EismoinfoSyncResult(
                items = emptyList(),
                errorMessage = "eismoinfo.lt sinchronizacijos klaida: ${e.localizedMessage ?: "tinklo triktis"}"
            )
        }
    }

    private fun itemRichnessScore(item: EismoinfoItem): Int {
        var score = 0
        if (item.polylinePoints.size >= 2) score += 4
        if (item.imageUrl.isNotBlank()) score += 4
        if (item.airTempC != null) score += 2
        if (item.roadTempC != null) score += 2
        if (item.speedLimitKmh != null) score += 3
        if (item.avgTrafficSpeedKmh != null) score += 2
        if (item.details.isNotBlank()) score += 1
        return score
    }

    // -------------------------------------------------------------------------
    // 1. Kelio kameros (CCTV)
    // -------------------------------------------------------------------------
    private fun fetchCameras(): List<EismoinfoItem> {
        val urls = listOf(
            "$BASE_URL/eismoinfo-backend/camera-info-table?pageNumber=0&pageSize=400",
            "$BASE_URL/eismoinfo-backend-v2/camera-info-table?pageNumber=0&pageSize=400",
            "$BASE_URL/eismoinfo-backend/layer-static-features/CAMERA",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/CAMERA",
            "$BASE_URL/eismoinfo-backend/feature-info/cameras"
        )
        for (url in urls) {
            val raw = getRawJson(url) ?: continue
            val records = extractRecordsArray(raw)
            if (records.isEmpty()) continue
            val parsed = records.mapIndexedNotNull { idx, obj -> parseCameraRecord(obj, idx) }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseCameraRecord(obj: JSONObject, idx: Int): EismoinfoItem? {
        val props = mergeFeatureProps(obj)
        val (latLng, _) = extractGeometry(obj, props)
        val (lat, lng) = latLng ?: return null

        val rawId = firstNonBlank(props, listOf("id", "cameraId", "camera_id", "code", "objectId", "OBJECTID"))
            ?: "cam_$idx"
        val roadNr = firstNonBlank(props, listOf("roadNr", "roadNumber", "kelioNr", "kelio_nr", "road", "nr")).orEmpty()
        val roadKm = firstNonBlank(props, listOf("km", "roadKm", "kilometras", "kelioKm", "kelio_km")).orEmpty()
        val name = firstNonBlank(
            props,
            listOf("name", "pavadinimas", "roadName", "kelioPavadinimas", "location", "vieta", "title")
        ) ?: buildRoadLabel(roadNr, roadKm, "Kelio kamera")

        val directImg = firstNonBlank(
            props,
            listOf("image", "imageUrl", "imgUrl", "photoUrl", "snapshotUrl", "url", "lastImageUrl")
        )?.let { normalizeEismoinfoImageUrl(it) }.orEmpty()

        val primaryImg = directImg.ifBlank {
            "$BASE_URL/eismoinfo-backend/image-provider/camera/last?id=$rawId"
        }
        val fallbackImg = "$BASE_URL/eismoinfo-backend-v2/image-provider/camera/last?id=$rawId"

        val updated = formatTimestampLike(
            firstNonBlank(props, listOf("date", "updatedAt", "timestamp", "captureDate", "lastUpdated", "data")).orEmpty()
        )
        val direction = firstNonBlank(props, listOf("direction", "kryptis", "cameraDirection")).orEmpty()
        val details = listOfNotNull(
            roadNr.takeIf { it.isNotBlank() }?.let { "Kelias $it" },
            roadKm.takeIf { it.isNotBlank() }?.let { "${it.trim()} km" },
            direction.takeIf { it.isNotBlank() }?.let { "Kryptis: $it" }
        ).joinToString(" • ")

        return EismoinfoItem(
            id = "eismo_cam_$rawId",
            category = EismoinfoCategory.ROAD_CAMERAS,
            title = name.take(72),
            subtitle = buildRoadLabel(roadNr, roadKm, "Kelio kamera (eismoinfo.lt)"),
            roadNumber = roadNr,
            roadKm = roadKm,
            details = details.ifBlank { "Tiesioginė eismoinfo.lt kelio kamera" },
            latitude = lat,
            longitude = lng,
            imageUrl = primaryImg,
            fallbackImageUrl = fallbackImg,
            updatedAtLabel = updated
        )
    }

    // -------------------------------------------------------------------------
    // 2. Kelių oro sąlygų stotelės (KOS / Weather Stations)
    // -------------------------------------------------------------------------
    private fun fetchWeatherStations(): List<EismoinfoItem> {
        val urls = listOf(
            "$BASE_URL/eismoinfo-backend/weather-info-table?pageNumber=0&pageSize=400",
            "$BASE_URL/eismoinfo-backend-v2/weather-info-table?pageNumber=0&pageSize=400",
            "$BASE_URL/eismoinfo-backend/feature-info/osl",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/OSL",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/KOS",
            "$BASE_URL/eismoinfo-backend/weather-conditions"
        )
        for (url in urls) {
            val raw = getRawJson(url) ?: continue
            val records = extractRecordsArray(raw)
            if (records.isEmpty()) continue
            val parsed = records.mapIndexedNotNull { idx, obj -> parseWeatherRecord(obj, idx) }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseWeatherRecord(obj: JSONObject, idx: Int): EismoinfoItem? {
        val props = mergeFeatureProps(obj)
        val (latLng, _) = extractGeometry(obj, props)
        val (lat, lng) = latLng ?: return null

        val rawId = firstNonBlank(props, listOf("id", "stationId", "code", "objectId", "OBJECTID")) ?: "kos_$idx"
        val roadNr = firstNonBlank(props, listOf("roadNr", "roadNumber", "kelioNr", "kelio_nr", "road", "nr")).orEmpty()
        val roadKm = firstNonBlank(props, listOf("km", "roadKm", "kilometras", "kelio_km")).orEmpty()
        val name = firstNonBlank(
            props,
            listOf("name", "stationName", "pavadinimas", "location", "vieta", "roadName", "title")
        ) ?: buildRoadLabel(roadNr, roadKm, "Oro stotelė (KOS)")

        val airTemp = firstDouble(
            props,
            listOf("oro_temperatura", "airTemperature", "airTemp", "oroTemp", "tempAir", "temperature")
        )
        val roadTemp = firstDouble(
            props,
            listOf("dangos_temperatura", "surfaceTemperature", "roadTemperature", "roadTemp", "dangosTemp", "pavementTemp")
        )
        val windSpeed = firstDouble(
            props,
            listOf("vejo_greitis_vidut", "vejo_greitis", "windSpeed", "windSpeedAvg", "wind")
        )
        val surfaceState = firstNonBlank(
            props,
            listOf("kelio_danga", "dangos_bukle", "surfaceCondition", "roadCondition", "surfaceState", "danga")
        ).orEmpty()
        val precipitation = firstNonBlank(
            props,
            listOf("krituliu_tipas", "krituliai", "precipitation", "precipitationType", "weatherCondition")
        ).orEmpty()
        val updated = formatTimestampLike(
            firstNonBlank(props, listOf("surinkimo_data", "date", "updatedAt", "timestamp", "measurementTime", "data")).orEmpty()
        )

        val detailParts = buildList {
            if (airTemp != null) add(String.format(Locale.US, "Oras: %.1f°C", airTemp))
            if (roadTemp != null) add(String.format(Locale.US, "Danga: %.1f°C", roadTemp))
            if (windSpeed != null) add(String.format(Locale.US, "Vėjas: %.1f m/s", windSpeed))
            if (surfaceState.isNotBlank()) add("Būklė: $surfaceState")
            if (precipitation.isNotBlank()) add("Krituliai: $precipitation")
        }

        val subtitle = when {
            airTemp != null && roadTemp != null ->
                String.format(Locale.US, "Oras %.1f°C • Danga %.1f°C", airTemp, roadTemp)
            airTemp != null -> String.format(Locale.US, "Oras %.1f°C", airTemp)
            surfaceState.isNotBlank() -> surfaceState
            else -> buildRoadLabel(roadNr, roadKm, "KOS stotelė")
        }

        return EismoinfoItem(
            id = "eismo_kos_$rawId",
            category = EismoinfoCategory.WEATHER_STATIONS,
            title = name.take(72),
            subtitle = subtitle,
            roadNumber = roadNr,
            roadKm = roadKm,
            details = detailParts.joinToString(" • ").ifBlank { "Kelių oro sąlygų stotelė (eismoinfo.lt)" },
            latitude = lat,
            longitude = lng,
            airTempC = airTemp,
            roadTempC = roadTemp,
            windSpeedMs = windSpeed,
            roadSurfaceState = surfaceState,
            precipitation = precipitation,
            updatedAtLabel = updated
        )
    }

    // -------------------------------------------------------------------------
    // 3. Kelio darbai ir eismo ribojimai (Traffic Restrictions & Road Works)
    // -------------------------------------------------------------------------
    private fun fetchTrafficRestrictions(): List<EismoinfoItem> {
        val urls = listOf(
            "$BASE_URL/eismoinfo-backend/traffic-restrictions",
            "$BASE_URL/eismoinfo-backend-v2/traffic-restrictions",
            "$BASE_URL/eismoinfo-backend/feature-info/tr",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/TR",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/TRAFFIC_RESTRICTIONS",
            "$BASE_URL/eismoinfo-backend/traffic-restrictions?pageNumber=0&pageSize=300"
        )
        for (url in urls) {
            val raw = getRawJson(url) ?: continue
            val records = extractRecordsArray(raw)
            if (records.isEmpty()) continue
            val parsed = records.mapIndexedNotNull { idx, obj -> parseRestrictionRecord(obj, idx) }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseRestrictionRecord(obj: JSONObject, idx: Int): EismoinfoItem? {
        val props = mergeFeatureProps(obj)
        val (latLng, polyline) = extractGeometry(obj, props)
        val (lat, lng) = latLng ?: return null

        val rawId = firstNonBlank(props, listOf("id", "restrictionId", "eventId", "code", "objectId", "OBJECTID"))
            ?: "tr_$idx"
        val roadNr = firstNonBlank(props, listOf("roadNr", "roadNumber", "kelioNr", "kelio_nr", "road", "nr")).orEmpty()
        val kmFrom = firstNonBlank(props, listOf("kmFrom", "fromKm", "km_nuo", "kmNuo", "pradzia_km")).orEmpty()
        val kmTo = firstNonBlank(props, listOf("kmTo", "toKm", "km_iki", "kmIki", "pabaiga_km")).orEmpty()
        val roadKm = when {
            kmFrom.isNotBlank() && kmTo.isNotBlank() -> "$kmFrom-$kmTo"
            kmFrom.isNotBlank() -> kmFrom
            else -> firstNonBlank(props, listOf("km", "roadKm")).orEmpty()
        }

        val restrictionType = firstNonBlank(
            props,
            listOf("restrictionType", "type", "ribojimoTipas", "ribojimo_tipas", "category", "eventType", "tipas")
        ).orEmpty()
        val description = firstNonBlank(
            props,
            listOf("description", "aprasymas", "comment", "komentaras", "reason", "priezastis", "note", "pastaba", "apras")
        ).orEmpty()
        val title = firstNonBlank(
            props,
            listOf("title", "name", "pavadinimas", "roadName", "kelioPavadinimas")
        ) ?: restrictionType.ifBlank { buildRoadLabel(roadNr, roadKm, "Eismo ribojimas") }

        val validFrom = formatTimestampLike(
            firstNonBlank(props, listOf("startDate", "dateFrom", "validFrom", "pradzia", "nuo", "data_nuo")).orEmpty()
        )
        val validUntil = formatTimestampLike(
            firstNonBlank(props, listOf("endDate", "dateTo", "validUntil", "pabaiga", "iki", "data_iki")).orEmpty()
        )
        val tempSpeedLimit = extractTemporarySpeedLimit(props, "$title $restrictionType $description")

        val subtitle = buildList {
            if (roadNr.isNotBlank()) add("Kelias $roadNr")
            if (roadKm.isNotBlank()) add("$roadKm km")
            if (tempSpeedLimit != null) add("Ribojimas $tempSpeedLimit km/h")
        }.joinToString(" • ").ifBlank { restrictionType.ifBlank { "Kelio darbai / ribojimas" } }

        val details = buildList {
            if (restrictionType.isNotBlank() && restrictionType != title) add(restrictionType)
            if (description.isNotBlank()) add(description)
            if (tempSpeedLimit != null) add("Laikinas greičio ribojimas: $tempSpeedLimit km/h")
        }.joinToString(" - ")

        return EismoinfoItem(
            id = "eismo_tr_$rawId",
            category = EismoinfoCategory.ROAD_WORKS,
            title = title.take(80),
            subtitle = subtitle.take(80),
            roadNumber = roadNr,
            roadKm = roadKm,
            details = details.ifBlank { "Aktyvus eismo ribojimas (eismoinfo.lt)" }.take(280),
            latitude = lat,
            longitude = lng,
            polylinePoints = polyline,
            speedLimitKmh = tempSpeedLimit,
            validFromLabel = validFrom,
            validUntilLabel = validUntil
        )
    }

    // -------------------------------------------------------------------------
    // 4. Eismo sąlygos ir įvykiai (Driving Conditions & Road Events)
    // -------------------------------------------------------------------------
    private fun fetchDrivingConditions(): List<EismoinfoItem> {
        val urls = listOf(
            "$BASE_URL/eismoinfo-backend/driving-conditions",
            "$BASE_URL/eismoinfo-backend-v2/driving-conditions",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/DC",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/DRIVING_CONDITIONS",
            "$BASE_URL/eismoinfo-backend/events",
            "$BASE_URL/eismoinfo-backend-v2/events"
        )
        val combined = mutableListOf<EismoinfoItem>()
        for (url in urls) {
            val raw = getRawJson(url) ?: continue
            val records = extractRecordsArray(raw)
            if (records.isEmpty()) continue
            val parsed = records.mapIndexedNotNull { idx, obj -> parseDrivingConditionRecord(obj, idx) }
            if (parsed.isNotEmpty()) {
                combined += parsed
                break
            }
        }
        return combined
    }

    private fun parseDrivingConditionRecord(obj: JSONObject, idx: Int): EismoinfoItem? {
        val props = mergeFeatureProps(obj)
        val (latLng, polyline) = extractGeometry(obj, props)
        val (lat, lng) = latLng ?: return null

        val rawId = firstNonBlank(props, listOf("id", "code", "objectId", "OBJECTID")) ?: "dc_$idx"
        val roadNr = firstNonBlank(props, listOf("roadNr", "roadNumber", "kelioNr", "kelio_nr", "road")).orEmpty()
        val roadKm = firstNonBlank(props, listOf("km", "roadKm", "km_nuo")).orEmpty()
        val condition = firstNonBlank(
            props,
            listOf("condition", "drivingCondition", "salygos", "eismo_salygos", "bukle", "status", "type", "title", "name")
        ) ?: "Eismo sąlygos"
        val description = firstNonBlank(
            props,
            listOf("description", "aprasymas", "comment", "komentaras", "details", "note")
        ).orEmpty()
        val updated = formatTimestampLike(
            firstNonBlank(props, listOf("date", "updatedAt", "timestamp", "data")).orEmpty()
        )
        val tempLimit = extractTemporarySpeedLimit(props, "$condition $description")

        return EismoinfoItem(
            id = "eismo_dc_$rawId",
            category = EismoinfoCategory.DRIVING_CONDITIONS,
            title = condition.take(76),
            subtitle = buildRoadLabel(roadNr, roadKm, "Eismo sąlygos (eismoinfo.lt)"),
            roadNumber = roadNr,
            roadKm = roadKm,
            details = description.ifBlank { condition }.take(240),
            latitude = lat,
            longitude = lng,
            polylinePoints = polyline,
            speedLimitKmh = tempLimit,
            roadSurfaceState = condition,
            updatedAtLabel = updated
        )
    }

    // -------------------------------------------------------------------------
    // 5. Eismo intensyvumas ir srautas (Traffic Intensity Counters)
    // -------------------------------------------------------------------------
    private fun fetchTrafficIntensity(): List<EismoinfoItem> {
        val urls = listOf(
            "$BASE_URL/eismoinfo-backend/traffic-intensity",
            "$BASE_URL/eismoinfo-backend-v2/traffic-intensity",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/TI",
            "$BASE_URL/eismoinfo-backend/layer-dynamic-features/TRAFFIC_INTENSITY",
            "$BASE_URL/eismoinfo-backend/traffic-intensity-table?pageNumber=0&pageSize=300"
        )
        for (url in urls) {
            val raw = getRawJson(url) ?: continue
            val records = extractRecordsArray(raw)
            if (records.isEmpty()) continue
            val parsed = records.mapIndexedNotNull { idx, obj -> parseTrafficIntensityRecord(obj, idx) }
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseTrafficIntensityRecord(obj: JSONObject, idx: Int): EismoinfoItem? {
        val props = mergeFeatureProps(obj)
        val (latLng, _) = extractGeometry(obj, props)
        val (lat, lng) = latLng ?: return null

        val rawId = firstNonBlank(props, listOf("id", "postId", "stationId", "code", "objectId", "OBJECTID"))
            ?: "ti_$idx"
        val roadNr = firstNonBlank(props, listOf("roadNr", "roadNumber", "kelioNr", "kelio_nr", "road")).orEmpty()
        val roadKm = firstNonBlank(props, listOf("km", "roadKm", "kilometras")).orEmpty()
        val name = firstNonBlank(
            props,
            listOf("name", "pavadinimas", "location", "vieta", "roadName", "title")
        ) ?: buildRoadLabel(roadNr, roadKm, "Eismo srauto postas")

        val avgSpeed = firstDouble(
            props,
            listOf("vidutinis_greitis", "avgSpeed", "averageSpeed", "speed", "greitis", "speedKmh")
        )?.roundToInt()?.takeIf { it in 5..180 }
        val volume = firstDouble(
            props,
            listOf("intensyvumas", "intensity", "trafficIntensity", "count", "volume", "vehiclesPerHour", "srautas")
        )?.roundToInt()?.takeIf { it >= 0 }
        val updated = formatTimestampLike(
            firstNonBlank(props, listOf("date", "updatedAt", "timestamp", "data")).orEmpty()
        )

        val subtitle = buildList {
            if (avgSpeed != null) add("Vid. greitis $avgSpeed km/h")
            if (volume != null) add("$volume aut./val.")
        }.joinToString(" • ").ifBlank { buildRoadLabel(roadNr, roadKm, "Eismo intensyvumas") }

        return EismoinfoItem(
            id = "eismo_ti_$rawId",
            category = EismoinfoCategory.TRAFFIC_INTENSITY,
            title = name.take(72),
            subtitle = subtitle,
            roadNumber = roadNr,
            roadKm = roadKm,
            details = listOfNotNull(
                roadNr.takeIf { it.isNotBlank() }?.let { "Kelias $it" },
                roadKm.takeIf { it.isNotBlank() }?.let { "$it km" },
                avgSpeed?.let { "Vidutinis srauto greitis: $it km/h" },
                volume?.let { "Srauto intensyvumas: $it aut./val." }
            ).joinToString(" • ").ifBlank { "Eismo intensyvumo apskaitos postas (eismoinfo.lt)" },
            latitude = lat,
            longitude = lng,
            avgTrafficSpeedKmh = avgSpeed,
            trafficVolumePerHour = volume,
            updatedAtLabel = updated
        )
    }

    // -------------------------------------------------------------------------
    // 6. Via Lietuva ArcGIS Enterprise REST Auto-Discovery (maps.eismoinfo.lt & gis.ktvis.lt)
    // -------------------------------------------------------------------------
    private fun fetchViaLietuvaGisLayers(): List<EismoinfoItem> {
        val serviceRoots = listOf(
            "https://maps.eismoinfo.lt/arcgis/rest/services",
            "https://maps.eismoinfo.lt/server/rest/services",
            "https://gis.ktvis.lt/arcgis/rest/services"
        )
        val discoveredLayers = mutableListOf<Triple<String, String, EismoinfoCategory>>() // (title, layerUrl, category)

        for (root in serviceRoots) {
            val rootJson = getJsonObject("$root?f=json") ?: continue
            collectArcGisServicesFromDirectory(root, rootJson, discoveredLayers)
            val folders = rootJson.optJSONArray("folders") ?: continue
            for (f in 0 until folders.length().coerceAtMost(8)) {
                val folderName = folders.optString(f).trim()
                if (folderName.isBlank()) continue
                val folderLower = folderName.lowercase(Locale.ROOT)
                if (folderLower.contains("util") || folderLower.contains("system")) continue
                val folderUrl = "$root/$folderName"
                val folderJson = getJsonObject("$folderUrl?f=json") ?: continue
                collectArcGisServicesFromDirectory(root, folderJson, discoveredLayers)
            }
        }

        val items = mutableListOf<EismoinfoItem>()
        for ((layerTitle, layerUrl, category) in discoveredLayers.distinctBy { it.second }.take(14)) {
            val queryUrl = "$layerUrl/query?where=1%3D1&outFields=*&outSR=4326&returnGeometry=true&resultRecordCount=400&f=json"
            val resp = getJsonObject(queryUrl) ?: continue
            if (resp.has("error")) continue
            val features = resp.optJSONArray("features") ?: continue
            for (i in 0 until features.length()) {
                val feat = features.optJSONObject(i) ?: continue
                val parsed = when (category) {
                    EismoinfoCategory.ROAD_CAMERAS -> parseCameraRecord(feat, i)
                    EismoinfoCategory.WEATHER_STATIONS -> parseWeatherRecord(feat, i)
                    EismoinfoCategory.ROAD_WORKS -> parseRestrictionRecord(feat, i)
                    EismoinfoCategory.DRIVING_CONDITIONS -> parseDrivingConditionRecord(feat, i)
                    EismoinfoCategory.TRAFFIC_INTENSITY -> parseTrafficIntensityRecord(feat, i)
                } ?: continue
                items += if (parsed.title.isBlank()) parsed.copy(title = layerTitle.take(72)) else parsed
            }
        }
        return items
    }

    private fun collectArcGisServicesFromDirectory(
        rootBase: String,
        dirJson: JSONObject,
        out: MutableList<Triple<String, String, EismoinfoCategory>>
    ) {
        val services = dirJson.optJSONArray("services") ?: return
        for (i in 0 until services.length()) {
            val svc = services.optJSONObject(i) ?: continue
            val name = svc.optString("name").trim()
            val type = svc.optString("type").trim()
            if (name.isBlank() || (!type.equals("MapServer", true) && !type.equals("FeatureServer", true))) continue
            val category = classifyServiceName(name) ?: continue
            val serviceUrl = "$rootBase/$name/$type"
            val meta = getJsonObject("$serviceUrl?f=json") ?: continue
            val layers = meta.optJSONArray("layers") ?: continue
            for (j in 0 until layers.length().coerceAtMost(6)) {
                val layer = layers.optJSONObject(j) ?: continue
                val layerId = layer.optInt("id", -1)
                val layerName = layer.optString("name", name)
                if (layerId < 0) continue
                val refinedCategory = classifyServiceName(layerName) ?: category
                out += Triple(layerName, "$serviceUrl/$layerId", refinedCategory)
            }
        }
    }

    private fun classifyServiceName(rawName: String): EismoinfoCategory? {
        val n = rawName.lowercase(Locale.ROOT)
        // Skip KTVIS radar layers already handled by KtvisRadarClient
        if (n.contains("matuokl") || n.contains("sektor") || n.contains("radar")) return null
        return when {
            n.contains("ribojim") || n.contains("restriction") || n.contains("darb") || n.contains("roadwork") ->
                EismoinfoCategory.ROAD_WORKS
            n.contains("kos") || n.contains("oro") || n.contains("weather") || n.contains("meteo") || n.contains("osl") ->
                EismoinfoCategory.WEATHER_STATIONS
            n.contains("kamer") || n.contains("camera") || n.contains("cctv") || n.contains("vaizd") ->
                EismoinfoCategory.ROAD_CAMERAS
            n.contains("salyg") || n.contains("condition") || n.contains("ivyk") || n.contains("event") || n.contains("ziema") ->
                EismoinfoCategory.DRIVING_CONDITIONS
            n.contains("intensyv") || n.contains("sraut") || n.contains("intensity") || n.contains("apskait") ->
                EismoinfoCategory.TRAFFIC_INTENSITY
            else -> null
        }
    }

    // -------------------------------------------------------------------------
    // Geometry & Coordinate Helpers (WGS84, Web Mercator, LKS-94 EPSG:3346)
    // -------------------------------------------------------------------------
    private fun extractGeometry(
        featureObj: JSONObject,
        props: JSONObject
    ): Pair<Pair<Double, Double>?, List<Pair<Double, Double>>> {
        // 1. GeoJSON or Esri geometry object
        val geomObj = featureObj.optJSONObject("geometry") ?: props.optJSONObject("geometry")
        if (geomObj != null) {
            // Esri paths (Polyline)
            val paths = geomObj.optJSONArray("paths")
            if (paths != null && paths.length() > 0) {
                val pts = extractLongestCoordList(paths)
                if (pts.isNotEmpty()) {
                    return pts[pts.size / 2] to pts
                }
            }
            // Esri rings (Polygon)
            val rings = geomObj.optJSONArray("rings")
            if (rings != null && rings.length() > 0) {
                val pts = extractLongestCoordList(rings)
                if (pts.isNotEmpty()) {
                    return pts[pts.size / 2] to pts
                }
            }
            // Esri point (x, y)
            if (geomObj.has("x") && geomObj.has("y")) {
                val p = normalizeLithuaniaCoordinate(
                    geomObj.optDouble("x", Double.NaN),
                    geomObj.optDouble("y", Double.NaN)
                )
                if (p != null) return p to emptyList()
            }
            // GeoJSON coordinates
            val coords = geomObj.optJSONArray("coordinates")
            val gType = geomObj.optString("type").lowercase(Locale.ROOT)
            if (coords != null) {
                when (gType) {
                    "point" -> {
                        val p = normalizeLithuaniaCoordinate(
                            coords.optDouble(0, Double.NaN),
                            coords.optDouble(1, Double.NaN)
                        )
                        if (p != null) return p to emptyList()
                    }
                    "linestring" -> {
                        val pts = extractFlatCoordList(coords)
                        if (pts.isNotEmpty()) return pts[pts.size / 2] to pts
                    }
                    "multilinestring", "polygon" -> {
                        val pts = extractLongestCoordList(coords)
                        if (pts.isNotEmpty()) return pts[pts.size / 2] to pts
                    }
                }
            }
        }

        // 2. WKT string (e.g. "POINT (582340 6061230)" or "LINESTRING (...)")
        val wkt = firstNonBlank(props, listOf("wkt", "geomWkt", "geometryWkt", "shape"))
        if (!wkt.isNullOrBlank()) {
            val wktPts = parseWktCoordinates(wkt)
            if (wktPts.size >= 2) return wktPts[wktPts.size / 2] to wktPts
            if (wktPts.size == 1) return wktPts.first() to emptyList()
        }

        // 3. Flat latitude/longitude or LKS-94 x/y fields on object
        val lat = firstDouble(props, listOf("lat", "latitude", "y_wgs", "wgsLat", "yWgs"))
        val lng = firstDouble(props, listOf("lng", "lon", "longitude", "x_wgs", "wgsLng", "xWgs"))
        if (lat != null && lng != null) {
            val p = normalizeLithuaniaCoordinate(lng, lat)
            if (p != null) return p to emptyList()
        }

        val x = firstDouble(props, listOf("x", "coordX", "lksX", "xCoord", "easting"))
        val y = firstDouble(props, listOf("y", "coordY", "lksY", "yCoord", "northing"))
        if (x != null && y != null) {
            val p = normalizeLithuaniaCoordinate(x, y)
            if (p != null) return p to emptyList()
        }

        return null to emptyList()
    }

    private fun extractFlatCoordList(arr: JSONArray): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>(arr.length())
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            if (pair.length() < 2) continue
            val p = normalizeLithuaniaCoordinate(
                pair.optDouble(0, Double.NaN),
                pair.optDouble(1, Double.NaN)
            ) ?: continue
            out += p
        }
        return out
    }

    private fun extractLongestCoordList(nested: JSONArray): List<Pair<Double, Double>> {
        var best = emptyList<Pair<Double, Double>>()
        for (i in 0 until nested.length()) {
            val sub = nested.optJSONArray(i) ?: continue
            val pts = extractFlatCoordList(sub)
            if (pts.size > best.size) best = pts
        }
        return best
    }

    private fun parseWktCoordinates(wkt: String): List<Pair<Double, Double>> {
        val matches = Regex("(-?\\d+(?:\\.\\d+)?)\\s+(-?\\d+(?:\\.\\d+)?)").findAll(wkt)
        val out = mutableListOf<Pair<Double, Double>>()
        for (m in matches) {
            val a = m.groupValues[1].toDoubleOrNull() ?: continue
            val b = m.groupValues[2].toDoubleOrNull() ?: continue
            val p = normalizeLithuaniaCoordinate(a, b) ?: continue
            out += p
        }
        return out
    }

    /**
     * Converts any coordinate representation used by Lithuanian transport APIs into WGS84 (lat, lng):
     * - WGS84 (lng ~ 20..27, lat ~ 53..57) in either (lng, lat) or (lat, lng) order
     * - LKS-94 / EPSG:3346 (easting ~ 280,000..750,000; northing ~ 5,900,000..6,350,000) in either (E, N) or Lithuanian (N, E) order
     * - Web Mercator / EPSG:3857 (x ~ 2,200,000..3,100,000; y ~ 7,000,000..7,800,000)
     */
    fun normalizeLithuaniaCoordinate(c1: Double, c2: Double): Pair<Double, Double>? {
        if (c1.isNaN() || c2.isNaN()) return null

        // Case 1: WGS84 (lng, lat) -> Lithuania approx lat 53.5..56.7, lng 20.5..27.0
        if (c2 in 53.0..57.5 && c1 in 19.5..28.0) {
            return c2 to c1
        }
        // Case 2: Swapped WGS84 (lat, lng)
        if (c1 in 53.0..57.5 && c2 in 19.5..28.0) {
            return c1 to c2
        }

        // Case 3: LKS-94 (EPSG:3346) standard (Easting, Northing)
        if (c1 in 250_000.0..800_000.0 && c2 in 5_850_000.0..6_400_000.0) {
            return lks94ToWgs84(easting = c1, northing = c2)
        }
        // Case 4: LKS-94 Lithuanian geodesic order (X = Northing, Y = Easting)
        if (c1 in 5_850_000.0..6_400_000.0 && c2 in 250_000.0..800_000.0) {
            return lks94ToWgs84(easting = c2, northing = c1)
        }

        // Case 5: Web Mercator (EPSG:3857)
        if (abs(c1) in 1_800_000.0..3_500_000.0 && abs(c2) in 6_500_000.0..8_500_000.0) {
            val lng = (c1 / 20037508.34) * 180.0
            val latRad = 2.0 * atan(exp((c2 / 20037508.34) * PI)) - PI / 2.0
            val lat = latRad * 180.0 / PI
            if (lat in 53.0..57.5 && lng in 19.5..28.0) {
                return lat to lng
            }
        }
        return null
    }

    /**
     * Exact inverse Transverse Mercator projection from Lithuanian LKS-94 (EPSG:3346) to WGS84 (lat, lng).
     * Parameters: GRS80 (a = 6378137.0, f = 1/298.257222101), lon0 = 24°E, k0 = 0.9998, FE = 500000m, FN = 0m.
     */
    private fun lks94ToWgs84(easting: Double, northing: Double): Pair<Double, Double>? {
        val a = 6378137.0
        val f = 1.0 / 298.257222101
        val k0 = 0.9998
        val lon0Rad = Math.toRadians(24.0)
        val falseEasting = 500_000.0

        val eSq = 2.0 * f - f * f
        val ePrimeSq = eSq / (1.0 - eSq)
        val e1 = (1.0 - kotlin.math.sqrt(1.0 - eSq)) / (1.0 + kotlin.math.sqrt(1.0 - eSq))

        val x = easting - falseEasting
        val y = northing
        val m = y / k0
        val mu = m / (a * (1.0 - eSq / 4.0 - 3.0 * eSq * eSq / 64.0 - 5.0 * eSq * eSq * eSq / 256.0))

        val phi1 = mu +
            (3.0 * e1 / 2.0 - 27.0 * e1.pow(3) / 32.0) * sin(2.0 * mu) +
            (21.0 * e1 * e1 / 16.0 - 55.0 * e1.pow(4) / 32.0) * sin(4.0 * mu) +
            (151.0 * e1.pow(3) / 96.0) * sin(6.0 * mu) +
            (1097.0 * e1.pow(4) / 512.0) * sin(8.0 * mu)

        val sinPhi1 = sin(phi1)
        val cosPhi1 = cos(phi1)
        val tanPhi1 = tan(phi1)

        val n1 = a / kotlin.math.sqrt(1.0 - eSq * sinPhi1 * sinPhi1)
        val t1 = tanPhi1 * tanPhi1
        val c1 = ePrimeSq * cosPhi1 * cosPhi1
        val r1 = a * (1.0 - eSq) / (1.0 - eSq * sinPhi1 * sinPhi1).pow(1.5)
        val d = x / (n1 * k0)

        val latRad = phi1 - (n1 * tanPhi1 / r1) * (
            d * d / 2.0 -
                (5.0 + 3.0 * t1 + 10.0 * c1 - 4.0 * c1 * c1 - 9.0 * ePrimeSq) * d.pow(4) / 24.0 +
                (61.0 + 90.0 * t1 + 298.0 * c1 + 45.0 * t1 * t1 - 252.0 * ePrimeSq - 3.0 * c1 * c1) * d.pow(6) / 720.0
            )

        val lonRad = lon0Rad + (
            d -
                (1.0 + 2.0 * t1 + c1) * d.pow(3) / 6.0 +
                (5.0 - 2.0 * c1 + 28.0 * t1 - 3.0 * c1 * c1 + 8.0 * ePrimeSq + 24.0 * t1 * t1) * d.pow(5) / 120.0
            ) / cosPhi1

        val lat = Math.toDegrees(latRad)
        val lng = Math.toDegrees(lonRad)
        return if (lat in 53.0..57.5 && lng in 19.5..28.0) lat to lng else null
    }

    // -------------------------------------------------------------------------
    // Generic JSON & Parsing Helpers
    // -------------------------------------------------------------------------
    private fun getRawJson(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string()?.trim() ?: return null
                if (body.startsWith("{") || body.startsWith("[")) body else null
            }
        } catch (e: Exception) {
            Log.d(TAG, "GET $url failed: ${e.message}")
            null
        }
    }

    private fun getJsonObject(url: String): JSONObject? {
        val raw = getRawJson(url) ?: return null
        return if (raw.startsWith("{")) {
            try {
                JSONObject(raw)
            } catch (_: Exception) {
                null
            }
        } else null
    }

    private fun extractRecordsArray(raw: String): List<JSONObject> {
        val list = mutableListOf<JSONObject>()
        try {
            if (raw.startsWith("[")) {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { list += it }
                }
                return list
            }
            val root = JSONObject(raw)
            val arrayKeys = listOf("info", "features", "data", "content", "items", "results", "records", "list", "rows")
            for (k in arrayKeys) {
                val arr = root.optJSONArray(k)
                if (arr != null && arr.length() > 0) {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { list += it }
                    }
                    return list
                }
            }
            // Sometimes nested inside `result` or `payload`
            for (wrapper in listOf("result", "payload", "body")) {
                val nested = root.optJSONObject(wrapper) ?: continue
                for (k in arrayKeys) {
                    val arr = nested.optJSONArray(k)
                    if (arr != null && arr.length() > 0) {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { list += it }
                        }
                        return list
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "extractRecordsArray parse warning: ${e.message}")
        }
        return list
    }

    private fun mergeFeatureProps(obj: JSONObject): JSONObject {
        val merged = JSONObject()
        fun copyFrom(src: JSONObject?) {
            if (src == null) return
            val keys = src.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = src.opt(k)
                if (v != null && v != JSONObject.NULL) {
                    merged.put(k, v)
                }
            }
        }
        copyFrom(obj)
        copyFrom(obj.optJSONObject("properties"))
        copyFrom(obj.optJSONObject("attributes"))
        return merged
    }

    private fun firstNonBlank(obj: JSONObject, candidateKeys: List<String>): String? {
        val allKeys = mutableListOf<String>()
        val it = obj.keys()
        while (it.hasNext()) allKeys += it.next()

        // Exact case-insensitive match first
        for (cand in candidateKeys) {
            val exact = allKeys.firstOrNull { it.equals(cand, ignoreCase = true) } ?: continue
            val value = obj.opt(exact)?.toString()?.trim()
            if (!value.isNullOrBlank() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        // Substring fallback
        for (cand in candidateKeys) {
            if (cand.length < 4) continue
            val sub = allKeys.firstOrNull { it.lowercase(Locale.ROOT).contains(cand.lowercase(Locale.ROOT)) } ?: continue
            val value = obj.opt(sub)?.toString()?.trim()
            if (!value.isNullOrBlank() && !value.equals("null", ignoreCase = true)) {
                return value
            }
        }
        return null
    }

    private fun firstDouble(obj: JSONObject, candidateKeys: List<String>): Double? {
        val raw = firstNonBlank(obj, candidateKeys) ?: return null
        val cleaned = raw.replace(",", ".")
        return Regex("-?\\d+(?:\\.\\d+)?").find(cleaned)?.value?.toDoubleOrNull()
    }

    private fun extractTemporarySpeedLimit(props: JSONObject, text: String): Int? {
        val valid = setOf(20, 30, 40, 50, 60, 70, 80, 90, 100, 110)
        val direct = firstDouble(
            props,
            listOf("speedLimit", "maxSpeed", "greicioRiba", "greicio_riba", "leistinas_greitis", "speedRestriction")
        )?.roundToInt()
        if (direct != null && direct in valid) return direct

        val kmhRegex = Regex("\\b(20|30|40|50|60|70|80|90|100|110)\\s*(?:km\\s*/\\s*h|kmh)\\b", RegexOption.IGNORE_CASE)
        val match = kmhRegex.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return match?.takeIf { it in valid }
    }

    private fun normalizeEismoinfoImageUrl(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("http://", true) -> "https://" + trimmed.removePrefix("http://")
            trimmed.startsWith("https://", true) -> trimmed
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("/") -> "$BASE_URL$trimmed"
            else -> "$BASE_URL/$trimmed"
        }
    }

    private fun buildRoadLabel(roadNr: String, roadKm: String, fallback: String): String {
        return buildList {
            if (roadNr.isNotBlank()) add("Kelias $roadNr")
            if (roadKm.isNotBlank()) add("${roadKm.trim()} km")
        }.joinToString(" • ").ifBlank { fallback }
    }

    private fun formatTimestampLike(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return ""
        val epoch = clean.toLongOrNull()
        if (epoch != null && epoch > 1_000_000_000L) {
            val ms = if (epoch < 10_000_000_000L) epoch * 1000L else epoch
            return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
        }
        return clean.replace("T", " ").take(16)
    }
}
