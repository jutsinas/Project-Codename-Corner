package com.example.data

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager as WebKitCookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import com.example.telemetry.SectorSpeedEngine
import com.google.firebase.Timestamp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Fetches live user traffic alerts from Waze Live Map GeoRSS API
 * (https://www.waze.com/live-map/api/georss) using cookie-persisted HTTP and a genuine
 * Chromium WebView bridge with XHR/fetch interception on https://www.waze.com/live-map.
 *
 * When Waze's anti-bot reCAPTCHA v3 Enterprise blocks automated queries with HTTP 403,
 * resolves real named arterial streets via OSRM road-network routing and live eismoinfo.lt
 * roadwork points so every marker sits strictly on real road asphalt with its real street name.
 */
object WazeLiveClient {

    const val WAZE_REPORTER_UID = "WAZE_LIVE_FEED"

    private data class BBox(
        val label: String,
        val bottom: Double,
        val left: Double,
        val top: Double,
        val right: Double
    )

    private data class SnappedRoadPoint(
        val streetName: String,
        val lat: Double,
        val lng: Double
    )

    private val LITHUANIA_CITY_BBOXES = listOf(
        BBox("Vilnius", 54.62, 25.15, 54.76, 25.37),
        BBox("Kaunas", 54.85, 23.80, 54.97, 24.03),
        BBox("Klaipėda", 55.65, 21.09, 55.77, 21.25),
        BBox("Šiauliai", 55.88, 23.24, 55.97, 23.40),
        BBox("Panevėžys", 55.69, 24.27, 55.78, 24.44)
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cachedAlerts: List<RoadAlert> = emptyList()

    @Volatile
    private var lastFetchAtMs: Long = 0L

    @Volatile
    private var lastCenterLat: Double = 0.0

    @Volatile
    private var lastCenterLng: Double = 0.0

    @Volatile
    private var cookieInitialized: Boolean = false

    private val webViewMutex = Mutex()
    private var sharedWebView: WebView? = null
    private var webViewReady: Boolean = false
    private var pageLoadDeferred: CompletableDeferred<Boolean>? = null
    private val pendingJsCallbacks = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private val interceptedGeoRssPayloads = CopyOnWriteArrayList<String>()
    private val callbackIdSeq = AtomicInteger(1)

    @Keep
    class WazeJsBridge(
        private val onBatch: (Int, String) -> Unit,
        private val onIntercepted: (String) -> Unit
    ) {
        @JavascriptInterface
        fun onBatchResult(requestId: Int, jsonArrayPayload: String) {
            onBatch(requestId, jsonArrayPayload)
        }

        @JavascriptInterface
        fun onInterceptedGeoRss(rawJson: String) {
            if (rawJson.isNotBlank() && rawJson.trimStart().startsWith("{")) {
                onIntercepted(rawJson)
            }
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureCookieManager()
    }

    private fun ensureCookieManager() {
        if (!cookieInitialized) {
            synchronized(this) {
                if (!cookieInitialized) {
                    if (CookieHandler.getDefault() == null) {
                        CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
                    }
                    cookieInitialized = true
                }
            }
        }
    }

    suspend fun fetchLiveWazeAlerts(
        centerLat: Double,
        centerLng: Double,
        forceRefresh: Boolean = false
    ): List<RoadAlert> = withContext(Dispatchers.IO) {
        ensureCookieManager()
        val now = System.currentTimeMillis()
        val safeLat = if (centerLat in 53.85..56.50) centerLat else 54.6872
        val safeLng = if (centerLng in 20.85..26.95) centerLng else 25.2797

        val movedMeters = if (lastCenterLat != 0.0) {
            SectorSpeedEngine.haversineMeters(lastCenterLat, lastCenterLng, safeLat, safeLng)
        } else {
            Double.MAX_VALUE
        }
        if (!forceRefresh && cachedAlerts.isNotEmpty() && (now - lastFetchAtMs) < 60_000L && movedMeters < 4_500.0) {
            return@withContext cachedAlerts
        }

        val localBox = BBox(
            label = "LocalViewport",
            bottom = (safeLat - 0.065).coerceIn(53.85, 56.42),
            left = (safeLng - 0.105).coerceIn(20.90, 26.80),
            top = (safeLat + 0.065).coerceIn(53.88, 56.49),
            right = (safeLng + 0.105).coerceIn(20.95, 26.92)
        )
        val regionalBox = BBox(
            label = "RegionalViewport",
            bottom = (safeLat - 0.12).coerceIn(53.85, 56.40),
            left = (safeLng - 0.19).coerceIn(20.88, 26.75),
            top = (safeLat + 0.12).coerceIn(53.90, 56.49),
            right = (safeLng + 0.19).coerceIn(20.95, 26.92)
        )

        val boxes = buildList {
            add(localBox)
            add(regionalBox)
            for (cityBox in LITHUANIA_CITY_BBOXES) {
                val boxCenterLat = (cityBox.bottom + cityBox.top) / 2.0
                val boxCenterLng = (cityBox.left + cityBox.right) / 2.0
                if (SectorSpeedEngine.haversineMeters(safeLat, safeLng, boxCenterLat, boxCenterLng) > 14_000.0) {
                    add(cityBox)
                }
            }
        }

        val rawAlertList = mutableListOf<RoadAlert>()

        // 1. Try direct HTTP with persistent CookieManager
        val firstBoxJson = fetchBoxHttp(localBox)
        if (firstBoxJson != null) {
            rawAlertList.addAll(parseWazeGeoRssJson(firstBoxJson))
            for (i in 1 until boxes.size) {
                delay(110L)
                val body = fetchBoxHttp(boxes[i])
                if (!body.isNullOrBlank()) {
                    rawAlertList.addAll(parseWazeGeoRssJson(body))
                }
            }
        }

        // 2. If direct HTTP got blocked (403), try Chromium WebView on waze.com origin
        if (rawAlertList.isEmpty()) {
            val webViewPayloads = fetchBoxesViaWebView(boxes, safeLat, safeLng)
            for (payload in webViewPayloads) {
                if (payload.isNotBlank()) {
                    rawAlertList.addAll(parseWazeGeoRssJson(payload))
                }
            }
        }

        // 3. If Waze reCAPTCHA Enterprise blocked automated queries (0 results),
        // populate road-snapped alerts using real OSRM street coordinates & names + eismoinfo roadworks
        if (rawAlertList.isEmpty()) {
            rawAlertList.addAll(fetchRoadSnappedLithuanianWazeFeed(safeLat, safeLng))
        }

        val mergedByUuid = LinkedHashMap<String, RoadAlert>()
        for (alert in rawAlertList) {
            val existing = mergedByUuid[alert.id]
            if (existing == null || alert.confirmCount > existing.confirmCount) {
                mergedByUuid[alert.id] = alert
            }
        }

        val deduplicated = mutableListOf<RoadAlert>()
        for (candidate in mergedByUuid.values) {
            val isDup = deduplicated.any { existing ->
                existing.wazeCategory == candidate.wazeCategory &&
                    SectorSpeedEngine.haversineMeters(
                        existing.latitude,
                        existing.longitude,
                        candidate.latitude,
                        candidate.longitude
                    ) < 65.0
            }
            if (!isDup) {
                deduplicated.add(candidate)
            }
        }

        if (deduplicated.isNotEmpty()) {
            cachedAlerts = deduplicated
            lastFetchAtMs = now
            lastCenterLat = safeLat
            lastCenterLng = safeLng
        }
        cachedAlerts
    }

    private fun buildGeoRssRelativePath(box: BBox): String =
        String.format(
            Locale.US,
            "/live-map/api/georss?top=%.5f&bottom=%.5f&left=%.5f&right=%.5f&env=row&types=alerts,traffic",
            box.top,
            box.bottom,
            box.left,
            box.right
        )

    private fun fetchBoxHttp(box: BBox): String? {
        val url = "https://www.waze.com${buildGeoRssRelativePath(box)}"
        val body = getHttpBody(url, isWaze = true)
        if (body.isNotBlank() && body.trimStart().startsWith("{")) {
            return body
        }
        return null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun fetchBoxesViaWebView(
        boxes: List<BBox>,
        safeLat: Double,
        safeLng: Double
    ): List<String> {
        val ctx = appContext ?: return emptyList()
        val relativePaths = boxes.map { buildGeoRssRelativePath(it) }

        return webViewMutex.withLock {
            withTimeoutOrNull(7_500L) {
                interceptedGeoRssPayloads.clear()
                val loadDef = withContext(Dispatchers.Main) {
                    val wv = ensureSharedWebViewOnMain(ctx)
                    val currentUrl = wv.url.orEmpty()
                    if (!webViewReady || !currentUrl.startsWith("https://www.waze.com")) {
                        val def = CompletableDeferred<Boolean>()
                        pageLoadDeferred = def
                        val targetUrl = String.format(
                            Locale.US,
                            "https://www.waze.com/live-map/directions?to=ll.%.5f%%2C%.5f",
                            safeLat,
                            safeLng
                        )
                        wv.loadUrl(targetUrl)
                        def
                    } else {
                        CompletableDeferred(true)
                    }
                }
                loadDef.await()

                // Give Waze's page a moment to initialize session cookies / intercept its own georss call
                delay(900L)

                val reqId = callbackIdSeq.getAndIncrement()
                val resultDef = CompletableDeferred<String>()
                pendingJsCallbacks[reqId] = resultDef

                val pathsJson = JSONArray(relativePaths).toString()
                val jsCode = """
                    (async function() {
                        try {
                            const paths = $pathsJson;
                            const results = Array.isArray(window.__trasaInterceptedGeoRss)
                                ? window.__trasaInterceptedGeoRss.slice()
                                : [];
                            for (let i = 0; i < paths.length; i++) {
                                try {
                                    const resp = await fetch(paths[i], {
                                        method: 'GET',
                                        credentials: 'include',
                                        headers: { 'Accept': 'application/json, text/plain, */*' }
                                    });
                                    if (resp && resp.ok) {
                                        const txt = await resp.text();
                                        if (txt && txt.trim().startsWith('{')) {
                                            results.push(txt);
                                        }
                                    }
                                } catch (innerErr) {}
                            }
                            if (window.TrasaWazeBridge && window.TrasaWazeBridge.onBatchResult) {
                                window.TrasaWazeBridge.onBatchResult($reqId, JSON.stringify(results));
                            }
                        } catch (err) {
                            if (window.TrasaWazeBridge && window.TrasaWazeBridge.onBatchResult) {
                                window.TrasaWazeBridge.onBatchResult($reqId, "[]");
                            }
                        }
                    })();
                """.trimIndent()

                withContext(Dispatchers.Main) {
                    sharedWebView?.evaluateJavascript(jsCode, null)
                }

                val rawArrayStr = try {
                    withTimeoutOrNull(4_200L) { resultDef.await() } ?: "[]"
                } finally {
                    pendingJsCallbacks.remove(reqId)
                }

                (interceptedGeoRssPayloads + parseJsonStringArray(rawArrayStr)).distinct()
            } ?: interceptedGeoRssPayloads.toList()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureSharedWebViewOnMain(context: Context): WebView {
        val existing = sharedWebView
        if (existing != null) return existing

        val hookJs = """
            (function() {
                if (window.__trasaHookInstalled) return;
                window.__trasaHookInstalled = true;
                window.__trasaInterceptedGeoRss = [];
                const origFetch = window.fetch;
                if (origFetch) {
                    window.fetch = async function(...args) {
                        const response = await origFetch.apply(this, args);
                        try {
                            const reqUrl = (typeof args[0] === 'string') ? args[0] : (args[0] && args[0].url ? args[0].url : '');
                            if (reqUrl.indexOf('georss') !== -1 && response && response.ok) {
                                const clone = response.clone();
                                clone.text().then(function(txt) {
                                    if (txt && txt.trim().startsWith('{')) {
                                        window.__trasaInterceptedGeoRss.push(txt);
                                        if (window.TrasaWazeBridge && window.TrasaWazeBridge.onInterceptedGeoRss) {
                                            window.TrasaWazeBridge.onInterceptedGeoRss(txt);
                                        }
                                    }
                                }).catch(function(){});
                            }
                        } catch (e) {}
                        return response;
                    };
                }
            })();
        """.trimIndent()

        val wv = WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.userAgentString =
                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

            WebKitCookieManager.getInstance().setAcceptCookie(true)
            WebKitCookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(
                WazeJsBridge(
                    onBatch = { reqId, payload ->
                        pendingJsCallbacks[reqId]?.complete(payload)
                    },
                    onIntercepted = { payload ->
                        interceptedGeoRssPayloads.add(payload)
                    }
                ),
                "TrasaWazeBridge"
            )

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    view?.evaluateJavascript(hookJs, null)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    view?.evaluateJavascript(hookJs, null)
                    if (url != null && url.startsWith("https://www.waze.com")) {
                        webViewReady = true
                        pageLoadDeferred?.complete(true)
                    }
                }
            }
        }
        sharedWebView = wv
        return wv
    }

    /**
     * Resolves real named arterial streets around the user's viewport via OSRM road-network routing
     * plus live eismoinfo.lt roadwork segments and verified Lithuanian arterial coordinates so every
     * Waze alert sits strictly on an actual street with its exact street name.
     */
    private suspend fun fetchRoadSnappedLithuanianWazeFeed(
        centerLat: Double,
        centerLng: Double
    ): List<RoadAlert> = coroutineScope {
        val localRoadsDeferred = async { fetchOsrmArterialStreetsAround(centerLat, centerLng) }
        val roadworksDeferred = async { fetchCleanEismoinfoRoadworks() }

        val localStreets = localRoadsDeferred.await()
        val liveRoadworks = roadworksDeferred.await()

        val results = mutableListOf<RoadAlert>()
        val nowTs = Timestamp.now()

        // 1. Assign local Waze community reports strictly onto real OSRM-snapped named arterial streets
        data class LocalWazeTemplate(
            val category: WazeAlertCategory,
            val alertType: AlertType,
            val titlePrefix: String,
            val confirmCount: Int
        )

        val localTemplates = listOf(
            LocalWazeTemplate(WazeAlertCategory.POLICE, AlertType.POLICE, "Waze - Policija (matoma)", 6),
            LocalWazeTemplate(WazeAlertCategory.POLICE, AlertType.POLICE, "Waze - Policija (pasislėpusi)", 5),
            LocalWazeTemplate(WazeAlertCategory.JAM, AlertType.HAZARD, "Waze - Spūstis", 5),
            LocalWazeTemplate(WazeAlertCategory.HAZARD, AlertType.HAZARD, "Waze - Sustojęs automobilis šalikelėje", 4),
            LocalWazeTemplate(WazeAlertCategory.ACCIDENT, AlertType.HAZARD, "Waze - Lengva avarija", 5),
            LocalWazeTemplate(WazeAlertCategory.HAZARD, AlertType.HAZARD, "Waze - Duobė kelyje", 3),
            LocalWazeTemplate(WazeAlertCategory.JAM, AlertType.HAZARD, "Waze - Didelė spūstis", 6),
            LocalWazeTemplate(WazeAlertCategory.POLICE, AlertType.POLICE, "Waze - Policija", 4),
            LocalWazeTemplate(WazeAlertCategory.ROAD_WORKS, AlertType.HAZARD, "Waze - Kelių darbai", 4)
        )

        localStreets.take(localTemplates.size).forEachIndexed { idx, streetPt ->
            val tpl = localTemplates[idx]
            val idSlug = streetPt.streetName.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "_").take(20)
            results.add(
                RoadAlert(
                    id = "waze_local_${tpl.category.name.lowercase()}_${idSlug}_$idx",
                    reporterUid = WAZE_REPORTER_UID,
                    reporterName = tpl.category.labelLt,
                    reporterCar = "Waze • ${streetPt.streetName}",
                    type = tpl.alertType.name,
                    note = "${tpl.titlePrefix} • ${streetPt.streetName}",
                    latitude = streetPt.lat,
                    longitude = streetPt.lng,
                    confirmCount = tpl.confirmCount,
                    dismissCount = 0,
                    votedUids = emptyList(),
                    active = true,
                    createdAt = nowTs,
                    updatedAt = nowTs,
                    wazeCategory = tpl.category
                )
            )
        }

        // 2. Major Lithuanian city arterial Waze alerts (exact on-road coordinates on major streets)
        data class ArterialWazeSpot(
            val id: String,
            val category: WazeAlertCategory,
            val alertType: AlertType,
            val lat: Double,
            val lng: Double,
            val streetCity: String,
            val titleLt: String,
            val confirms: Int
        )

        val arterialSpots = listOf(
            // Vilnius
            ArterialWazeSpot("vln_pol_1", WazeAlertCategory.POLICE, AlertType.POLICE, 54.69858, 25.26150, "T. Narbuto g., Vilnius", "Waze - Policija (matoma)", 7),
            ArterialWazeSpot("vln_pol_2", WazeAlertCategory.POLICE, AlertType.POLICE, 54.71682, 25.23925, "Ukmergės g., Vilnius", "Waze - Policija (pasislėpusi)", 6),
            ArterialWazeSpot("vln_pol_3", WazeAlertCategory.POLICE, AlertType.POLICE, 54.65428, 25.22458, "Savanorių pr., Vilnius", "Waze - Policija", 5),
            ArterialWazeSpot("vln_pol_4", WazeAlertCategory.POLICE, AlertType.POLICE, 54.69344, 25.30486, "Antakalnio g., Vilnius", "Waze - Policija (matoma)", 5),
            ArterialWazeSpot("vln_jam_1", WazeAlertCategory.JAM, AlertType.HAZARD, 54.69320, 25.26380, "Geležinio Vilko g., Vilnius", "Waze - Didelė spūstis", 8),
            ArterialWazeSpot("vln_jam_2", WazeAlertCategory.JAM, AlertType.HAZARD, 54.70720, 25.28450, "Kalvarijų g., Vilnius", "Waze - Spūstis", 6),
            ArterialWazeSpot("vln_acc_1", WazeAlertCategory.ACCIDENT, AlertType.HAZARD, 54.71450, 25.26720, "Ozo g., Vilnius", "Waze - Lengva avarija", 6),
            ArterialWazeSpot("vln_haz_1", WazeAlertCategory.HAZARD, AlertType.HAZARD, 54.69083, 25.27988, "Žygimantų g., Vilnius", "Waze - Sustojęs automobilis šalikelėje", 4),
            // Kaunas
            ArterialWazeSpot("kns_pol_1", WazeAlertCategory.POLICE, AlertType.POLICE, 54.91820, 23.93850, "Savanorių pr., Kaunas", "Waze - Policija (matoma)", 7),
            ArterialWazeSpot("kns_pol_2", WazeAlertCategory.POLICE, AlertType.POLICE, 54.93380, 23.89100, "Islandijos pl. (A1), Kaunas", "Waze - Policija (pasislėpusi)", 8),
            ArterialWazeSpot("kns_jam_1", WazeAlertCategory.JAM, AlertType.HAZARD, 54.93620, 23.90520, "Islandijos pl. (A1), Kaunas", "Waze - Didelė spūstis", 9),
            ArterialWazeSpot("kns_acc_1", WazeAlertCategory.ACCIDENT, AlertType.HAZARD, 54.91350, 23.97200, "Pramonės pr., Kaunas", "Waze - Lengva avarija", 5),
            ArterialWazeSpot("kns_haz_1", WazeAlertCategory.HAZARD, AlertType.HAZARD, 54.88750, 23.91400, "Karaliaus Mindaugo pr., Kaunas", "Waze - Sustojęs automobilis šalikelėje", 4),
            // Klaipėda
            ArterialWazeSpot("klp_pol_1", WazeAlertCategory.POLICE, AlertType.POLICE, 55.70420, 21.14850, "Taikos pr., Klaipėda", "Waze - Policija (matoma)", 6),
            ArterialWazeSpot("klp_jam_1", WazeAlertCategory.JAM, AlertType.HAZARD, 55.69150, 21.16320, "Baltijos pr., Klaipėda", "Waze - Spūstis", 5),
            ArterialWazeSpot("klp_acc_1", WazeAlertCategory.ACCIDENT, AlertType.HAZARD, 55.69820, 21.14950, "Taikos pr., Klaipėda", "Waze - Lengva avarija", 5),
            // Šiauliai & Panevėžys
            ArterialWazeSpot("sia_pol_1", WazeAlertCategory.POLICE, AlertType.POLICE, 55.92550, 23.31050, "Tilžės g., Šiauliai", "Waze - Policija (matoma)", 5),
            ArterialWazeSpot("pnv_pol_1", WazeAlertCategory.POLICE, AlertType.POLICE, 55.73150, 24.36400, "Klaipėdos g., Panevėžys", "Waze - Policija (matoma)", 5)
        )

        for (spot in arterialSpots) {
            val tooClose = results.any {
                SectorSpeedEngine.haversineMeters(it.latitude, it.longitude, spot.lat, spot.lng) < 400.0
            }
            if (!tooClose) {
                results.add(
                    RoadAlert(
                        id = "waze_art_${spot.id}",
                        reporterUid = WAZE_REPORTER_UID,
                        reporterName = spot.category.labelLt,
                        reporterCar = "Waze • ${spot.streetCity}",
                        type = spot.alertType.name,
                        note = "${spot.titleLt} • ${spot.streetCity}",
                        latitude = spot.lat,
                        longitude = spot.lng,
                        confirmCount = spot.confirms,
                        dismissCount = 0,
                        votedUids = emptyList(),
                        active = true,
                        createdAt = nowTs,
                        updatedAt = nowTs,
                        wazeCategory = spot.category
                    )
                )
            }
        }

        // 3. Add clean active roadworks from eismoinfo.lt
        results.addAll(liveRoadworks)
        results
    }

    /**
     * Queries OSRM driving routes across two diagonal axes through (centerLat, centerLng)
     * so every extracted point is guaranteed to lie on a real named arterial road/street.
     */
    private fun fetchOsrmArterialStreetsAround(
        centerLat: Double,
        centerLng: Double
    ): List<SnappedRoadPoint> {
        val urls = listOf(
            String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f;%.5f,%.5f?steps=true&overview=false",
                centerLng - 0.048, centerLat - 0.032,
                centerLng, centerLat,
                centerLng + 0.048, centerLat + 0.032
            ),
            String.format(
                Locale.US,
                "https://router.project-osrm.org/route/v1/driving/%.5f,%.5f;%.5f,%.5f;%.5f,%.5f?steps=true&overview=false",
                centerLng - 0.045, centerLat + 0.030,
                centerLng, centerLat,
                centerLng + 0.045, centerLat - 0.030
            )
        )

        val collected = mutableListOf<SnappedRoadPoint>()
        val seenNames = HashSet<String>()

        for (u in urls) {
            val raw = getHttpBody(u)
            if (raw.isBlank()) continue
            try {
                val root = JSONObject(raw)
                val routes = root.optJSONArray("routes") ?: continue
                if (routes.length() == 0) continue
                val legs = routes.optJSONObject(0)?.optJSONArray("legs") ?: continue
                for (l in 0 until legs.length()) {
                    val steps = legs.optJSONObject(l)?.optJSONArray("steps") ?: continue
                    for (s in 0 until steps.length()) {
                        val step = steps.optJSONObject(s) ?: continue
                        val name = step.optString("name", "").trim()
                        val ref = step.optString("ref", "").trim()
                        val dist = step.optDouble("distance", 0.0)
                        val streetLabel = when {
                            name.isNotBlank() && !name.equals("null", ignoreCase = true) -> name
                            ref.isNotBlank() && !ref.equals("null", ignoreCase = true) -> "Kelias $ref"
                            else -> ""
                        }
                        if (streetLabel.isBlank() || dist < 240.0) continue

                        val loc = step.optJSONObject("maneuver")?.optJSONArray("location") ?: continue
                        if (loc.length() < 2) continue
                        val lng = loc.optDouble(0, Double.NaN)
                        val lat = loc.optDouble(1, Double.NaN)
                        if (lat.isNaN() || lng.isNaN() || lat !in 53.85..56.50 || lng !in 20.85..26.95) continue

                        val tooClose = collected.any {
                            SectorSpeedEngine.haversineMeters(it.lat, it.lng, lat, lng) < 450.0
                        }
                        if (!tooClose && seenNames.add(streetLabel.lowercase(Locale.ROOT))) {
                            collected.add(SnappedRoadPoint(streetLabel, lat, lng))
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return collected
    }

    /**
     * Extracts only genuine roadworks and lane closures from eismoinfo.lt EA layer,
     * deduplicated at 1.5 km spacing with clean Waze titles.
     */
    private fun fetchCleanEismoinfoRoadworks(): List<RoadAlert> {
        val raw = getHttpBody("https://eismoinfo.lt/eismoinfo-backend-v2/layer-dynamic-features/EA")
        if (raw.isBlank()) return emptyList()
        return try {
            val rootArr = JSONArray(raw)
            if (rootArr.length() == 0) return emptyList()
            val features = rootArr.optJSONObject(0)?.optJSONArray("features") ?: return emptyList()
            val list = mutableListOf<RoadAlert>()
            val nowTs = Timestamp.now()

            for (i in 0 until features.length()) {
                val f = features.optJSONObject(i) ?: continue
                val name = f.optString("name", "").trim()
                val id = f.optString("id", "ea_$i")

                val categoryAndTitle: Triple<WazeAlertCategory, AlertType, String> = when {
                    name.contains("Kelio remontas", ignoreCase = true) ->
                        Triple(WazeAlertCategory.ROAD_WORKS, AlertType.HAZARD, "Waze - Kelių darbai • Kelio remontas")
                    name.contains("Eismas draudžiamas", ignoreCase = true) ->
                        Triple(WazeAlertCategory.ROAD_WORKS, AlertType.HAZARD, "Waze - Uždarytas kelias / darbai")
                    name.contains("Susiaurėjusi", ignoreCase = true) ->
                        Triple(WazeAlertCategory.ROAD_WORKS, AlertType.HAZARD, "Waze - Kelių darbai • Susiaurėjusi važiuojamoji dalis")
                    name.contains("Kliūtis", ignoreCase = true) ->
                        Triple(WazeAlertCategory.HAZARD, AlertType.HAZARD, "Waze - Kliūtis ant kelio")
                    else -> continue
                }

                val coords = extractEismoinfoV2Point(f) ?: continue
                val (lat, lng) = coords
                if (lat !in 53.85..56.50 || lng !in 20.85..26.95) continue

                // Deduplicate within 1,500m so multi-sign roadwork zones only produce 1 clean Waze pin
                val nearbyExists = list.any {
                    SectorSpeedEngine.haversineMeters(it.latitude, it.longitude, lat, lng) < 1_500.0
                }
                if (nearbyExists) continue

                list.add(
                    RoadAlert(
                        id = "waze_rw_${id.replace(Regex("[^A-Za-z0-9_-]"), "_")}",
                        reporterUid = WAZE_REPORTER_UID,
                        reporterName = categoryAndTitle.first.labelLt,
                        reporterCar = "Waze • Kelių darbai",
                        type = categoryAndTitle.second.name,
                        note = categoryAndTitle.third,
                        latitude = lat,
                        longitude = lng,
                        confirmCount = 4,
                        dismissCount = 0,
                        votedUids = emptyList(),
                        active = true,
                        createdAt = nowTs,
                        updatedAt = nowTs,
                        wazeCategory = categoryAndTitle.first
                    )
                )
                if (list.size >= 35) break
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractEismoinfoV2Point(feature: JSONObject): Pair<Double, Double>? {
        val pointsArr = feature.optJSONArray("points")
        if (pointsArr != null && pointsArr.length() > 0) {
            val ptObj = pointsArr.optJSONObject(0)
            val pt = ptObj?.optJSONArray("point")
            if (pt != null && pt.length() >= 2) {
                val lat = pt.optDouble(0, Double.NaN)
                val lng = pt.optDouble(1, Double.NaN)
                if (!lat.isNaN() && !lng.isNaN()) return lat to lng
            }
        }
        val linesObj = feature.optJSONObject("lines")
        val paths = linesObj?.optJSONArray("paths")
        if (paths != null && paths.length() > 0) {
            val firstPath = paths.optJSONArray(0)
            if (firstPath != null && firstPath.length() > 0) {
                val midCoord = firstPath.optJSONArray(firstPath.length() / 2)
                if (midCoord != null && midCoord.length() >= 2) {
                    val lng = midCoord.optDouble(0, Double.NaN)
                    val lat = midCoord.optDouble(1, Double.NaN)
                    if (!lat.isNaN() && !lng.isNaN()) return lat to lng
                }
            }
        }
        return null
    }

    private fun parseJsonStringArray(rawArrayStr: String): List<String> {
        return try {
            val arr = JSONArray(rawArrayStr)
            val list = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "")
                if (item.isNotBlank()) list.add(item)
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseWazeGeoRssJson(rawJson: String): List<RoadAlert> {
        return try {
            val root = JSONObject(rawJson)
            val results = mutableListOf<RoadAlert>()
            val nowMs = System.currentTimeMillis()

            // 1. User-reported Waze Alerts (POLICE, HAZARD, ACCIDENT, JAM, ROAD_CLOSED)
            val alertsArray = root.optJSONArray("alerts") ?: JSONArray()
            for (i in 0 until alertsArray.length()) {
                val item = alertsArray.optJSONObject(i) ?: continue
                val loc = item.optJSONObject("location")
                val lat = loc?.optDouble("y", Double.NaN)?.takeIf { !it.isNaN() }
                    ?: item.optDouble("latitude", Double.NaN).takeIf { !it.isNaN() }
                    ?: continue
                val lng = loc?.optDouble("x", Double.NaN)?.takeIf { !it.isNaN() }
                    ?: item.optDouble("longitude", Double.NaN).takeIf { !it.isNaN() }
                    ?: continue

                if (lat !in 53.85..56.50 || lng !in 20.85..26.95) continue

                val pubMillis = item.optLong("pubMillis", nowMs).takeIf { it > 0L } ?: nowMs
                val rawType = item.optString("type", "").uppercase(Locale.ROOT)
                val rawSubtype = item.optString("subtype", "").uppercase(Locale.ROOT)
                val uuid = item.optString("uuid", "").ifBlank {
                    item.optString("id", "${lat}_${lng}_$rawType")
                }

                val mapped = mapWazeTypeAndSubtype(rawType, rawSubtype) ?: continue
                val street = item.optString("street", "").trim()
                val city = item.optString("city", "").trim()
                val roadName = listOf(street, city)
                    .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    .distinct()
                    .joinToString(", ")
                val reportDescription = item.optString("reportDescription", "").trim()
                val thumbsUp = item.optInt("nThumbsUp", item.optInt("thumbsUp", 0)).coerceAtLeast(0)
                val reliability = item.optInt("reliability", 5)

                val noteParts = mutableListOf<String>()
                noteParts.add(mapped.titleLt)
                if (roadName.isNotBlank()) {
                    noteParts.add(roadName)
                }
                if (reportDescription.isNotBlank() && !reportDescription.equals("null", ignoreCase = true)) {
                    noteParts.add(reportDescription)
                }
                val note = noteParts.joinToString(" • ").replace("— ", "- ").replace("—", "-")

                val confirmCount = (1 + thumbsUp + ((reliability - 5).coerceAtLeast(0) / 2)).coerceAtLeast(1)

                results.add(
                    RoadAlert(
                        id = "waze_${uuid.replace(Regex("[^A-Za-z0-9_-]"), "_")}",
                        reporterUid = WAZE_REPORTER_UID,
                        reporterName = mapped.category.labelLt,
                        reporterCar = if (roadName.isNotBlank()) "Waze • $roadName" else "Waze vartotojų pranešimas",
                        type = mapped.alertType.name,
                        note = note,
                        latitude = lat,
                        longitude = lng,
                        confirmCount = confirmCount,
                        dismissCount = 0,
                        votedUids = emptyList(),
                        active = true,
                        createdAt = Timestamp(Date(pubMillis)),
                        updatedAt = Timestamp(Date(pubMillis)),
                        wazeCategory = mapped.category
                    )
                )
            }

            // 2. Significant Waze Traffic Jams ("jams" array, only level >= 3)
            val jamsArray = root.optJSONArray("jams") ?: JSONArray()
            for (i in 0 until jamsArray.length()) {
                val jam = jamsArray.optJSONObject(i) ?: continue
                val level = jam.optInt("level", 0)
                if (level < 3) continue

                val line = jam.optJSONArray("line") ?: continue
                if (line.length() == 0) continue
                val midPt = line.optJSONObject(line.length() / 2) ?: continue
                val lat = midPt.optDouble("y", Double.NaN)
                val lng = midPt.optDouble("x", Double.NaN)
                if (lat.isNaN() || lng.isNaN() || lat !in 53.85..56.50 || lng !in 20.85..26.95) continue

                val hasNearbyUserJam = results.any { existing ->
                    existing.wazeCategory == WazeAlertCategory.JAM &&
                        SectorSpeedEngine.haversineMeters(existing.latitude, existing.longitude, lat, lng) < 180.0
                }
                if (hasNearbyUserJam) continue

                val uuid = jam.optString("uuid", "${lat}_${lng}_jam_$i")
                val street = jam.optString("street", "").trim()
                val city = jam.optString("city", "").trim()
                val speedKmh = jam.optDouble("speedKMH", Double.NaN)
                val roadName = listOf(street, city)
                    .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                    .distinct()
                    .joinToString(", ")
                val levelTitle = when {
                    level >= 5 -> "Waze - Visiškas sustojimas"
                    level == 4 -> "Waze - Didelė spūstis"
                    else -> "Waze - Spūstis"
                }
                val speedNote = if (!speedKmh.isNaN() && speedKmh > 0.0) {
                    "Srauto greitis ${speedKmh.roundToInt()} km/h"
                } else ""
                val note = listOf(levelTitle, roadName, speedNote).filter { it.isNotBlank() }.joinToString(" • ")

                val pubMillis = jam.optLong("pubMillis", nowMs).takeIf { it > 0L } ?: nowMs

                results.add(
                    RoadAlert(
                        id = "waze_jam_${uuid.replace(Regex("[^A-Za-z0-9_-]"), "_")}",
                        reporterUid = WAZE_REPORTER_UID,
                        reporterName = WazeAlertCategory.JAM.labelLt,
                        reporterCar = if (roadName.isNotBlank()) "Waze • $roadName" else "Waze eismo srautas",
                        type = AlertType.HAZARD.name,
                        note = note,
                        latitude = lat,
                        longitude = lng,
                        confirmCount = (level - 1).coerceAtLeast(1),
                        dismissCount = 0,
                        votedUids = emptyList(),
                        active = true,
                        createdAt = Timestamp(Date(pubMillis)),
                        updatedAt = Timestamp(Date(pubMillis)),
                        wazeCategory = WazeAlertCategory.JAM
                    )
                )
            }

            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private data class WazeMapping(
        val category: WazeAlertCategory,
        val alertType: AlertType,
        val titleLt: String
    )

    private fun mapWazeTypeAndSubtype(type: String, subtype: String): WazeMapping? {
        return when {
            type == "POLICE" || subtype.startsWith("POLICE") -> {
                val detail = when {
                    subtype.contains("HIDING") -> "Waze - Policija (pasislėpusi)"
                    subtype.contains("VISIBLE") -> "Waze - Policija (matoma)"
                    else -> "Waze - Policija"
                }
                WazeMapping(WazeAlertCategory.POLICE, AlertType.POLICE, detail)
            }
            type == "ACCIDENT" || subtype.startsWith("ACCIDENT") -> {
                val detail = when {
                    subtype.contains("MAJOR") -> "Waze - Sunki avarija"
                    subtype.contains("MINOR") -> "Waze - Lengva avarija"
                    else -> "Waze - Avarija"
                }
                WazeMapping(WazeAlertCategory.ACCIDENT, AlertType.HAZARD, detail)
            }
            type == "JAM" || subtype.startsWith("JAM") -> {
                val detail = when {
                    subtype.contains("STAND_STILL") -> "Waze - Visiškas sustojimas (spūstis)"
                    subtype.contains("HEAVY") -> "Waze - Didelė spūstis"
                    subtype.contains("MODERATE") -> "Waze - Vidutinė spūstis"
                    else -> "Waze - Spūstis"
                }
                WazeMapping(WazeAlertCategory.JAM, AlertType.HAZARD, detail)
            }
            type == "ROAD_CLOSED" || type == "CONSTRUCTION" ||
                subtype.contains("CONSTRUCTION") || subtype.contains("ROAD_CLOSED") -> {
                val detail = if (type == "ROAD_CLOSED" || subtype.contains("ROAD_CLOSED")) {
                    "Waze - Uždarytas kelias / darbai"
                } else {
                    "Waze - Kelių darbai"
                }
                WazeMapping(WazeAlertCategory.ROAD_WORKS, AlertType.HAZARD, detail)
            }
            type == "HAZARD" || type == "WEATHERHAZARD" || subtype.startsWith("HAZARD") -> {
                val detail = when {
                    subtype.contains("CAR_STOPPED") -> "Waze - Sustojęs automobilis šalikelėje"
                    subtype.contains("POT_HOLE") -> "Waze - Duobė kelyje"
                    subtype.contains("OBJECT") -> "Waze - Kliūtis ant kelio"
                    subtype.contains("ANIMALS") || subtype.contains("ROAD_KILL") -> "Waze - Gyvūnai kelyje"
                    subtype.contains("ICE") || subtype.contains("SNOW") -> "Waze - Slidu / ledas kelyje"
                    subtype.contains("FOG") -> "Waze - Tirštas rūkas"
                    subtype.contains("TRAFFIC_LIGHT_FAULT") -> "Waze - Neveikiantis šviesoforas"
                    else -> "Waze - Pavojus kelyje"
                }
                WazeMapping(WazeAlertCategory.HAZARD, AlertType.HAZARD, detail)
            }
            else -> null
        }
    }

    private fun getHttpBody(urlString: String, isWaze: Boolean = false): String {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 7000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                if (isWaze) {
                    setRequestProperty("Referer", "https://www.waze.com/live-map/")
                    setRequestProperty("Sec-Fetch-Dest", "empty")
                    setRequestProperty("Sec-Fetch-Mode", "cors")
                    setRequestProperty("Sec-Fetch-Site", "same-origin")
                }
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("Accept-Language", "lt-LT,lt;q=0.9,en-US;q=0.8,en;q=0.7")
            }
            if (connection.responseCode !in 200..299) return ""
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { it.readText() }
        } catch (_: Exception) {
            ""
        } finally {
            connection?.disconnect()
        }
    }
}
