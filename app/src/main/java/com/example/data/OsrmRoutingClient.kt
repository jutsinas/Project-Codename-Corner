package com.example.data

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.Log
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Keyless OSRM road routing + resilient multi-provider geocoding client:
 * 1) Self-hosted server (if configured)
 * 2) Photon by Komoot (purpose-built OSM autocomplete & reverse geocoder)
 * 3) ArcGIS World Geocoding Service (keyless interactive Lithuania lookup)
 * 4) OpenStreetMap Nominatim
 * 5) Android system Geocoder (Google Play Services on-device fallback)
 */
object OsrmRoutingClient {
    private const val TAG = "OsrmRoutingClient"
    private const val USER_AGENT = "TRASA-Android/1.0 (com.j1.trasa.vkmrqp; Android)"

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    private val fastGeoClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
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
                    .header("User-Agent", USER_AGENT)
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

    /**
     * Resilient short reverse geocoder returning street + house + city instead of raw coordinates.
     * Tries Photon -> ArcGIS World Geocoder -> Self-hosted/Nominatim -> Android Geocoder.
     */
    suspend fun reverseGeocodeShort(lat: Double, lng: Double): String = withContext(Dispatchers.IO) {
        val fallback = String.format(Locale.US, "%.4f, %.4f", lat, lng)

        // 1. Photon by Komoot (fast, OSM-based, mobile-friendly)
        reverseGeocodePhoton(lat, lng)?.takeIf { it.isNotBlank() }?.let { return@withContext it.take(64) }

        // 2. ArcGIS World Geocoder (keyless interactive lookup, very reliable)
        reverseGeocodeArcGis(lat, lng)?.takeIf { it.isNotBlank() }?.let { return@withContext it.take(64) }

        // 3. Self-hosted Nominatim or public Nominatim fallback
        reverseGeocodeNominatim(lat, lng)?.takeIf { it.isNotBlank() }?.let { return@withContext it.take(64) }

        // 4. Android native system Geocoder fallback
        reverseGeocodeAndroidNative(lat, lng)?.takeIf { it.isNotBlank() }?.let { return@withContext it.take(64) }

        fallback
    }

    /**
     * Resilient forward address search scoped to Lithuania for the top navigation search bar,
     * Waze add-stop dialog, Garage Home/Garage address search, and Android Auto.
     * Tries Photon -> ArcGIS World Geocoder -> Self-hosted/Nominatim -> Android Geocoder.
     */
    suspend fun searchAddressLithuania(
        query: String,
        biasLat: Double = 55.1694,
        biasLng: Double = 23.8813
    ): List<AddressSearchResult> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()

        // 1. Photon by Komoot (built specifically for live search-as-you-type autocomplete)
        val photonResults = searchAddressPhoton(trimmed, biasLat, biasLng)
        if (photonResults.isNotEmpty()) return@withContext photonResults

        // 2. ArcGIS World Geocoder (super reliable Lithuanian street, house & POI search)
        val arcGisResults = searchAddressArcGis(trimmed, biasLat, biasLng)
        if (arcGisResults.isNotEmpty()) return@withContext arcGisResults

        // 3. Self-hosted or public Nominatim
        val nominatimResults = searchAddressNominatim(trimmed)
        if (nominatimResults.isNotEmpty()) return@withContext nominatimResults

        // 4. Android native system Geocoder fallback
        val androidResults = searchAddressAndroidNative(trimmed)
        if (androidResults.isNotEmpty()) return@withContext androidResults

        emptyList()
    }

    // --- Provider 1: Photon (Komoot / OpenStreetMap) ---

    private fun reverseGeocodePhoton(lat: Double, lng: Double): String? {
        return try {
            val url = String.format(Locale.US, "https://photon.komoot.io/reverse?lat=%.5f&lon=%.5f", lat, lng)
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            fastGeoClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val root = JSONObject(resp.body?.string().orEmpty())
                val features = root.optJSONArray("features") ?: return null
                if (features.length() == 0) return null
                val props = features.optJSONObject(0)?.optJSONObject("properties") ?: return null
                formatPhotonAddressLabel(props)
            }
        } catch (e: Exception) {
            Log.d(TAG, "Photon reverse geocode failed: ${e.message}")
            null
        }
    }

    private fun searchAddressPhoton(
        query: String,
        biasLat: Double,
        biasLng: Double
    ): List<AddressSearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            // Lithuania bounding box: west=20.9, south=53.8, east=26.9, north=56.5
            val url = String.format(
                Locale.US,
                "https://photon.komoot.io/api/?q=%s&limit=8&bbox=20.9,53.8,26.9,56.5&lat=%.4f&lon=%.4f",
                encoded,
                biasLat,
                biasLng
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            fastGeoClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val features = root.optJSONArray("features") ?: return emptyList()
                val results = ArrayList<AddressSearchResult>(features.length())
                val seenKeys = HashSet<String>()

                for (i in 0 until features.length()) {
                    val feat = features.optJSONObject(i) ?: continue
                    val coords = feat.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                    if (coords.length() < 2) continue
                    val lng = coords.optDouble(0, Double.NaN)
                    val lat = coords.optDouble(1, Double.NaN)
                    if (lat.isNaN() || lng.isNaN()) continue
                    val props = feat.optJSONObject("properties") ?: continue

                    val cc = props.optString("countrycode").uppercase(Locale.ROOT)
                    if (cc.isNotBlank() && cc != "LT") continue

                    val name = props.optString("name").trim()
                    val street = props.optString("street").trim()
                    val house = props.optString("housenumber").trim()
                    val city = props.optString("city").trim()
                        .ifBlank { props.optString("town").trim() }
                        .ifBlank { props.optString("village").trim() }
                        .ifBlank { props.optString("locality").trim() }
                        .ifBlank { props.optString("county").trim() }
                    val district = props.optString("district").trim()

                    val streetWithHouse = listOfNotNull(
                        street.takeIf { it.isNotBlank() },
                        house.takeIf { it.isNotBlank() }
                    ).joinToString(" ")

                    val shortTitle = when {
                        name.isNotBlank() && streetWithHouse.isNotBlank() && !name.equals(street, ignoreCase = true) -> name
                        streetWithHouse.isNotBlank() -> streetWithHouse
                        name.isNotBlank() -> name
                        city.isNotBlank() -> city
                        else -> continue
                    }.take(60)

                    val subtitleParts = buildList {
                        if (streetWithHouse.isNotBlank() && !streetWithHouse.equals(shortTitle, ignoreCase = true)) {
                            add(streetWithHouse)
                        }
                        if (district.isNotBlank() && !district.equals(shortTitle, ignoreCase = true) && !district.equals(city, ignoreCase = true)) {
                            add(district)
                        }
                        if (city.isNotBlank() && !city.equals(shortTitle, ignoreCase = true)) {
                            add(city)
                        }
                    }
                    val subtitle = subtitleParts.joinToString(", ").take(80)
                    val displayName = listOfNotNull(
                        shortTitle.takeIf { it.isNotBlank() },
                        subtitle.takeIf { it.isNotBlank() }
                    ).joinToString(", ").take(120)

                    val dedupKey = "${shortTitle.lowercase(Locale.ROOT)}|${subtitle.lowercase(Locale.ROOT)}"
                    if (seenKeys.add(dedupKey)) {
                        results += AddressSearchResult(
                            displayName = displayName,
                            shortTitle = shortTitle,
                            subtitle = subtitle,
                            lat = lat,
                            lng = lng
                        )
                    }
                    if (results.size >= 6) break
                }
                results
            }
        } catch (e: Exception) {
            Log.d(TAG, "Photon search failed: ${e.message}")
            emptyList()
        }
    }

    private fun formatPhotonAddressLabel(props: JSONObject): String? {
        val name = props.optString("name").trim()
        val street = props.optString("street").trim()
        val house = props.optString("housenumber").trim()
        val city = props.optString("city").trim()
            .ifBlank { props.optString("town").trim() }
            .ifBlank { props.optString("village").trim() }
            .ifBlank { props.optString("locality").trim() }
            .ifBlank { props.optString("county").trim() }

        val streetWithHouse = listOfNotNull(
            street.takeIf { it.isNotBlank() },
            house.takeIf { it.isNotBlank() }
        ).joinToString(" ")

        val primary = streetWithHouse.ifBlank { name }
        val combined = listOfNotNull(
            primary.takeIf { it.isNotBlank() },
            city.takeIf { it.isNotBlank() && !it.equals(primary, ignoreCase = true) }
        ).joinToString(", ")

        return combined.takeIf { it.isNotBlank() }
    }

    // --- Provider 2: ArcGIS World Geocoding Service (keyless interactive) ---

    private fun reverseGeocodeArcGis(lat: Double, lng: Double): String? {
        return try {
            val url = String.format(
                Locale.US,
                "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/reverseGeocode?location=%.5f,%.5f&langCode=lt&forStorage=false&f=json",
                lng,
                lat
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            fastGeoClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val root = JSONObject(resp.body?.string().orEmpty())
                val addr = root.optJSONObject("address") ?: return null
                val shortLabel = addr.optString("ShortLabel").trim()
                    .ifBlank { addr.optString("Address").trim() }
                val city = addr.optString("City").trim()
                    .ifBlank { addr.optString("Subregion").trim() }
                val combined = listOfNotNull(
                    shortLabel.takeIf { it.isNotBlank() },
                    city.takeIf { it.isNotBlank() && !shortLabel.contains(it, ignoreCase = true) }
                ).joinToString(", ")
                combined.ifBlank { addr.optString("Match_addr").trim() }.takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.d(TAG, "ArcGIS reverse geocode failed: ${e.message}")
            null
        }
    }

    private fun searchAddressArcGis(
        query: String,
        biasLat: Double,
        biasLng: Double
    ): List<AddressSearchResult> {
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = String.format(
                Locale.US,
                "https://geocode.arcgis.com/arcgis/rest/services/World/GeocodeServer/findAddressCandidates?SingleLine=%s&sourceCountry=LTU&location=%.4f,%.4f&outFields=Match_addr,Place_addr,ShortLabel,City,StAddr,PlaceName&maxLocations=6&langCode=lt&forStorage=false&f=json",
                encoded,
                biasLng,
                biasLat
            )
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .build()
            fastGeoClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val root = JSONObject(resp.body?.string().orEmpty())
                val candidates = root.optJSONArray("candidates") ?: return emptyList()
                val results = ArrayList<AddressSearchResult>(candidates.length())
                val seen = HashSet<String>()

                for (i in 0 until candidates.length()) {
                    val item = candidates.optJSONObject(i) ?: continue
                    val loc = item.optJSONObject("location") ?: continue
                    val lng = loc.optDouble("x", Double.NaN)
                    val lat = loc.optDouble("y", Double.NaN)
                    if (lat.isNaN() || lng.isNaN()) continue
                    val attrs = item.optJSONObject("attributes")
                    val fullAddress = item.optString("address").trim()
                    val placeName = attrs?.optString("PlaceName").orEmpty().trim()
                    val shortLabel = attrs?.optString("ShortLabel").orEmpty().trim()
                    val stAddr = attrs?.optString("StAddr").orEmpty().trim()
                    val city = attrs?.optString("City").orEmpty().trim()

                    val title = when {
                        placeName.isNotBlank() -> placeName
                        shortLabel.isNotBlank() -> shortLabel
                        stAddr.isNotBlank() -> stAddr
                        else -> fullAddress.substringBefore(",").trim().ifBlank { "Adresas" }
                    }.take(60)

                    val subtitleParts = buildList {
                        if (stAddr.isNotBlank() && !stAddr.equals(title, ignoreCase = true)) add(stAddr)
                        if (city.isNotBlank() && !city.equals(title, ignoreCase = true)) add(city)
                    }
                    val subtitle = subtitleParts.joinToString(", ").ifBlank {
                        fullAddress.split(",").drop(1).take(2).joinToString(",").trim()
                    }.take(80)

                    val key = "${title.lowercase(Locale.ROOT)}|${subtitle.lowercase(Locale.ROOT)}"
                    if (seen.add(key)) {
                        results += AddressSearchResult(
                            displayName = fullAddress.ifBlank { "$title, $subtitle" }.take(120),
                            shortTitle = title,
                            subtitle = subtitle,
                            lat = lat,
                            lng = lng
                        )
                    }
                }
                results
            }
        } catch (e: Exception) {
            Log.d(TAG, "ArcGIS search failed: ${e.message}")
            emptyList()
        }
    }

    // --- Provider 3: Self-hosted / Public Nominatim ---

    private fun reverseGeocodeNominatim(lat: Double, lng: Double): String? {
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
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://trasa.app")
                    .header("Accept", "application/json")
                    .build()
                fastGeoClient.newCall(req).execute().use { resp ->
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

                    val result = combined.ifBlank {
                        root.optString("display_name", "").split(",").take(2).joinToString(",").trim()
                    }
                    if (result.isNotBlank()) return result
                }
            } catch (e: Exception) {
                Log.d(TAG, "Reverse geocode mirror $baseUrl failed: ${e.message}")
            }
        }
        return null
    }

    private fun searchAddressNominatim(query: String): List<AddressSearchResult> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        for (baseUrl in SelfHostedServerConfig.getNominatimBaseUrls()) {
            try {
                val url = "$baseUrl/search?format=jsonv2&countrycodes=lt&limit=6&addressdetails=1&accept-language=lt&q=$encoded"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://trasa.app")
                    .header("Accept", "application/json")
                    .build()
                fastGeoClient.newCall(req).execute().use { resp ->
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
                    if (results.isNotEmpty()) return results
                }
            } catch (e: Exception) {
                Log.d(TAG, "Address search mirror $baseUrl failed: ${e.message}")
            }
        }
        return emptyList()
    }

    // --- Provider 4: Android System Geocoder (Google Play Services fallback) ---

    private suspend fun reverseGeocodeAndroidNative(lat: Double, lng: Double): String? {
        val ctx = appContext ?: return null
        if (!Geocoder.isPresent()) return null
        return withTimeoutOrNull(4000L) {
            try {
                val geocoder = Geocoder(ctx, Locale("lt", "LT"))
                val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addrs: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addrs)
                            }
                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        })
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(lat, lng, 1).orEmpty()
                }
                val first = addresses.firstOrNull() ?: return@withTimeoutOrNull null
                formatAndroidAddress(first)
            } catch (_: Exception) {
                null
            }
        }
    }

    private suspend fun searchAddressAndroidNative(query: String): List<AddressSearchResult> {
        val ctx = appContext ?: return emptyList()
        if (!Geocoder.isPresent()) return emptyList()
        return withTimeoutOrNull(4000L) {
            try {
                val geocoder = Geocoder(ctx, Locale("lt", "LT"))
                val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(
                            query,
                            6,
                            53.8, 20.9, 56.5, 26.9,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addrs: MutableList<Address>) {
                                    if (cont.isActive) cont.resume(addrs)
                                }
                                override fun onError(errorMessage: String?) {
                                    if (cont.isActive) cont.resume(emptyList())
                                }
                            }
                        )
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(query, 6, 53.8, 20.9, 56.5, 26.9).orEmpty()
                }
                addresses.mapNotNull { addr ->
                    val shortTitle = listOfNotNull(
                        addr.thoroughfare?.takeIf { it.isNotBlank() },
                        addr.subThoroughfare?.takeIf { it.isNotBlank() }
                    ).joinToString(" ").ifBlank {
                        addr.featureName?.takeIf { it.isNotBlank() } ?: addr.locality.orEmpty()
                    }.trim()
                    if (shortTitle.isBlank()) return@mapNotNull null
                    val city = addr.locality?.takeIf { it.isNotBlank() } ?: addr.subAdminArea.orEmpty()
                    val full = addr.getAddressLine(0)?.trim().orEmpty()
                    AddressSearchResult(
                        displayName = full.ifBlank { "$shortTitle, $city" }.take(120),
                        shortTitle = shortTitle.take(60),
                        subtitle = city.takeIf { !it.equals(shortTitle, ignoreCase = true) }.orEmpty().take(80),
                        lat = addr.latitude,
                        lng = addr.longitude
                    )
                }
            } catch (_: Exception) {
                emptyList()
            }
        }.orEmpty()
    }

    private fun formatAndroidAddress(addr: Address): String? {
        val street = listOfNotNull(
            addr.thoroughfare?.takeIf { it.isNotBlank() },
            addr.subThoroughfare?.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        val city = addr.locality?.takeIf { it.isNotBlank() } ?: addr.subAdminArea.orEmpty()
        val combined = listOfNotNull(
            street.takeIf { it.isNotBlank() } ?: addr.featureName?.takeIf { it.isNotBlank() },
            city.takeIf { it.isNotBlank() && !it.equals(street, ignoreCase = true) }
        ).joinToString(", ")
        return combined.ifBlank {
            addr.getAddressLine(0)?.split(",")?.take(2)?.joinToString(",")?.trim().orEmpty()
        }.takeIf { it.isNotBlank() }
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
                    .header("User-Agent", USER_AGENT)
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
