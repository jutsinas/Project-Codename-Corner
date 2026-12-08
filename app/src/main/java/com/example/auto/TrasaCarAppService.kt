package com.example.auto

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.Log
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.DateTimeWithZone
import androidx.car.app.model.Distance
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.Maneuver
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.navigation.model.RoutingInfo
import androidx.car.app.navigation.model.Step
import androidx.car.app.navigation.model.TravelEstimate
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.data.ActiveSectorProgress
import com.example.data.AddressSearchResult
import com.example.data.OsrmRoutingClient
import com.example.telemetry.CarAutoCommand
import com.example.telemetry.CarAutoNavSnapshot
import com.example.telemetry.NavigationStateBridge
import com.example.telemetry.SectorSpeedEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Android Auto Navigation-Only service for TRASA.
 * Displays live turn-by-turn navigation, ETA, speed/limit HUD, active speed sector warnings,
 * and address search (plus 1-tap Home / Garage navigation) on the car head unit screen.
 */
class TrasaCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session = TrasaCarSession()
}

class TrasaCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        return TrasaCarNavigationScreen(carContext)
    }
}

class TrasaCarNavigationScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var navSnapshot: CarAutoNavSnapshot = NavigationStateBridge.snapshot.value
    private var activeSector: ActiveSectorProgress? = SectorSpeedEngine.activeSector.value
    private var surfaceContainer: SurfaceContainer? = null

    private val bgPaint = Paint().apply {
        color = Color.parseColor("#0B0E17")
        style = Paint.Style.FILL
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#161E31")
        strokeWidth = 2f
    }
    private val routeGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4400E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 24f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val routeCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFF00")
        style = Paint.Style.STROKE
        strokeWidth = 9f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val carGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55CCFF00")
        style = Paint.Style.FILL
    }
    private val carDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CCFF00")
        style = Paint.Style.FILL
    }
    private val hudBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6131824")
        style = Paint.Style.FILL
    }
    private val hudTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 32f
    }
    private val limitRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF2A54")
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val surfaceCallback = object : SurfaceCallback {
        override fun onSurfaceAvailable(container: SurfaceContainer) {
            surfaceContainer = container
            drawNavigationSurface()
        }

        override fun onSurfaceDestroyed(container: SurfaceContainer) {
            surfaceContainer = null
        }
    }

    init {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        runCatching {
            carContext.getCarService(AppManager::class.java).setSurfaceCallback(surfaceCallback)
        }
        collectJob?.cancel()
        collectJob = scope.launch {
            launch {
                NavigationStateBridge.snapshot.collect { snap ->
                    navSnapshot = snap
                    drawNavigationSurface()
                    invalidate()
                }
            }
            launch {
                SectorSpeedEngine.activeSector.collect { sec ->
                    activeSector = sec
                    drawNavigationSurface()
                    invalidate()
                }
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        collectJob?.cancel()
        collectJob = null
    }

    override fun onDestroy(owner: LifecycleOwner) {
        collectJob?.cancel()
        scope.cancel()
    }

    private fun drawNavigationSurface() {
        val container = surfaceContainer ?: return
        val surface = container.surface ?: return
        if (container.width <= 0 || container.height <= 0) return

        var canvas: Canvas? = null
        try {
            canvas = surface.lockCanvas(null) ?: return
            val w = canvas.width.toFloat()
            val h = canvas.height.toFloat()
            canvas.drawRect(0f, 0f, w, h, bgPaint)

            // Draw subtle dark road grid
            var gx = 0f
            while (gx < w) {
                canvas.drawLine(gx, 0f, gx, h, gridPaint)
                gx += 80f
            }
            var gy = 0f
            while (gy < h) {
                canvas.drawLine(0f, gy, w, gy, gridPaint)
                gy += 80f
            }

            val centerX = w * 0.55f
            val centerY = h * 0.65f
            val snap = navSnapshot
            val latCos = cos(Math.toRadians(snap.currentLat)).coerceAtLeast(0.2)
            val metersPerDegreeLat = 111_320.0
            val metersPerDegreeLng = 111_320.0 * latCos
            val pxPerMeter = 0.45f

            // Draw active route polyline relative to current GPS position
            val route = snap.activeRoute
            if (route != null && route.points.size >= 2) {
                val path = Path()
                route.points.forEachIndexed { idx, (ptLat, ptLng) ->
                    val dxMeters = (ptLng - snap.currentLng) * metersPerDegreeLng
                    val dyMeters = (snap.currentLat - ptLat) * metersPerDegreeLat
                    val sx = (centerX + dxMeters * pxPerMeter).toFloat()
                    val sy = (centerY + dyMeters * pxPerMeter).toFloat()
                    if (idx == 0) path.moveTo(sx, sy) else path.lineTo(sx, sy)
                }
                canvas.drawPath(path, routeGlowPaint)
                canvas.drawPath(path, routeCorePaint)
            }

            // Draw car GPS beacon
            canvas.drawCircle(centerX, centerY, 26f, carGlowPaint)
            canvas.drawCircle(centerX, centerY, 11f, carDotPaint)

            // Draw bottom-right speedometer & speed limit badge on surface
            val badgeX = w - 210f
            val badgeY = h - 110f
            canvas.drawRoundRect(badgeX, badgeY, w - 24f, h - 24f, 20f, 20f, hudBgPaint)
            canvas.drawText("${snap.speedKmh} km/h", badgeX + 20f, badgeY + 54f, hudTextPaint)

            val limitCx = badgeX - 44f
            val limitCy = badgeY + 43f
            canvas.drawCircle(limitCx, limitCy, 32f, hudBgPaint)
            canvas.drawCircle(limitCx, limitCy, 32f, limitRingPaint)
            canvas.drawText("${snap.speedLimitKmh}", limitCx - 20f, limitCy + 11f, hudTextPaint)
        } catch (e: Exception) {
            Log.d(TAG, "Surface draw skipped: ${e.message}")
        } finally {
            if (canvas != null) {
                runCatching { surface.unlockCanvasAndPost(canvas) }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val snap = navSnapshot
        val route = snap.activeRoute
        val sec = activeSector

        return try {
            buildNavigationTemplate(snap, route, sec)
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to ListTemplate for Android Auto host: ${e.message}")
            buildFallbackNavigationListTemplate(snap, route, sec)
        }
    }

    private fun buildNavigationTemplate(
        snap: CarAutoNavSnapshot,
        route: com.example.data.NavigationRoute?,
        sec: ActiveSectorProgress?
    ): Template {
        val actionStripBuilder = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Ieškoti")
                    .setOnClickListener {
                        carContext.getCarService(ScreenManager::class.java)
                            .push(TrasaCarSearchScreen(carContext))
                    }
                    .build()
            )

        if (route != null) {
            actionStripBuilder.addAction(
                Action.Builder()
                    .setTitle("Baigti")
                    .setOnClickListener {
                        NavigationStateBridge.sendCommand(CarAutoCommand.StopRoute)
                        CarToast.makeText(carContext, "Navigacija sustabdyta", CarToast.LENGTH_SHORT).show()
                    }
                    .build()
            )
        } else {
            snap.homePin?.let { home ->
                actionStripBuilder.addAction(
                    Action.Builder()
                        .setTitle("Namo")
                        .setOnClickListener {
                            startCarRoute(home.lat, home.lng, "Namai (${home.label})")
                        }
                        .build()
                )
            }
            snap.garagePin?.let { garage ->
                if (snap.homePin == null) {
                    actionStripBuilder.addAction(
                        Action.Builder()
                            .setTitle("Garažas")
                            .setOnClickListener {
                                startCarRoute(garage.lat, garage.lng, "Garažas (${garage.label})")
                            }
                            .build()
                    )
                }
            }
        }

        val navBuilder = NavigationTemplate.Builder()
            .setActionStrip(actionStripBuilder.build())
            .setBackgroundColor(CarColor.SECONDARY)

        if (route != null) {
            val currentStep = route.steps.getOrNull(snap.currentStepIndex)
            val stepDistMeters = snap.distanceToNextStepMeters.coerceAtLeast(0.0)
            val maneuverType = mapOsrmManeuver(currentStep?.maneuverType.orEmpty(), currentStep?.modifier.orEmpty())
            val maneuver = Maneuver.Builder(maneuverType).build()

            val cueText = buildString {
                append(currentStep?.instructionLt ?: "Važiuokite maršrutu")
                if (sec != null) {
                    append(" • SEKTORIUS ${sec.averageSpeedKmh.roundToInt()}/${sec.sector.speedLimitKmh} km/h")
                }
            }

            val step = Step.Builder(cueText)
                .setManeuver(maneuver)
                .setRoad(currentStep?.roadName?.ifBlank { route.destinationLabel } ?: route.destinationLabel)
                .build()

            val stepDistance = if (stepDistMeters >= 1000.0) {
                Distance.create(stepDistMeters / 1000.0, Distance.UNIT_KILOMETERS)
            } else {
                Distance.create(stepDistMeters.coerceAtLeast(10.0), Distance.UNIT_METERS)
            }

            val routingInfo = RoutingInfo.Builder()
                .setCurrentStep(step, stepDistance)
                .build()
            navBuilder.setNavigationInfo(routingInfo)

            val remKm = (snap.remainingRouteMeters.coerceAtLeast(10.0)) / 1000.0
            val remSec = snap.remainingRouteSeconds.toLong().coerceAtLeast(30L)
            val arrivalEpochMs = System.currentTimeMillis() + remSec * 1000L
            val arrivalDateTime = DateTimeWithZone.create(
                arrivalEpochMs,
                TimeZone.getDefault()
            )
            val travelEstimate = TravelEstimate.Builder(
                Distance.create(remKm, Distance.UNIT_KILOMETERS),
                arrivalDateTime
            )
                .setRemainingTimeSeconds(remSec)
                .build()
            navBuilder.setDestinationTravelEstimate(travelEstimate)
        }

        return navBuilder.build()
    }

    private fun buildFallbackNavigationListTemplate(
        snap: CarAutoNavSnapshot,
        route: com.example.data.NavigationRoute?,
        sec: ActiveSectorProgress?
    ): Template {
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Ieškoti adreso")
                    .setOnClickListener {
                        carContext.getCarService(ScreenManager::class.java)
                            .push(TrasaCarSearchScreen(carContext))
                    }
                    .build()
            )
            .build()

        val listBuilder = ItemList.Builder()

        if (route != null) {
            val step = route.steps.getOrNull(snap.currentStepIndex)
            val etaMins = (snap.remainingRouteSeconds / 60.0).roundToInt().coerceAtLeast(1)
            val remKm = String.format(Locale.US, "%.1f km", snap.remainingRouteMeters / 1000.0)
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(step?.instructionLt ?: "Važiuokite į ${route.destinationLabel}")
                    .addText("Tikslas: ${route.destinationLabel} • Liko $remKm (~$etaMins min.)")
                    .build()
            )
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Stabdyti navigaciją")
                    .addText("Baigti dabartinį maršrutą")
                    .setOnClickListener {
                        NavigationStateBridge.sendCommand(CarAutoCommand.StopRoute)
                    }
                    .build()
            )
        } else {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Ieškoti navigacijos tikslo")
                    .addText("Pasirinkite adresą Lietuvoje")
                    .setOnClickListener {
                        carContext.getCarService(ScreenManager::class.java)
                            .push(TrasaCarSearchScreen(carContext))
                    }
                    .build()
            )
            snap.homePin?.let { home ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("Važiuoti namo")
                        .addText(home.label)
                        .setOnClickListener {
                            startCarRoute(home.lat, home.lng, "Namai (${home.label})")
                        }
                        .build()
                )
            }
            snap.garagePin?.let { garage ->
                listBuilder.addItem(
                    Row.Builder()
                        .setTitle("Važiuoti į garažą")
                        .addText(garage.label)
                        .setOnClickListener {
                            startCarRoute(garage.lat, garage.lng, "Garažas (${garage.label})")
                        }
                        .build()
                )
            }
        }

        if (sec != null) {
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Sektorius: ${sec.sector.name} (${sec.sector.speedLimitKmh} km/h)")
                    .addText("Vidutinis: ${sec.averageSpeedKmh.roundToInt()} km/h • Liko ${sec.remainingMeters.roundToInt()} m")
                    .build()
            )
        } else {
            val road = snap.roadName.ifBlank { "Laisvas važiavimas" }
            listBuilder.addItem(
                Row.Builder()
                    .setTitle("Greitis: ${snap.speedKmh} km/h (Riba ${snap.speedLimitKmh} km/h)")
                    .addText(road)
                    .build()
            )
        }

        return ListTemplate.Builder()
            .setTitle("TRASA • Navigacija")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)
            .setSingleList(listBuilder.build())
            .build()
    }

    private fun startCarRoute(lat: Double, lng: Double, label: String) {
        NavigationStateBridge.sendCommand(CarAutoCommand.StartRoute(lat, lng, label))
        scope.launch {
            val snap = navSnapshot
            val res = OsrmRoutingClient.fetchDrivingRoute(
                startLat = snap.currentLat,
                startLng = snap.currentLng,
                endLat = lat,
                endLng = lng,
                destinationLabel = label
            )
            res.onSuccess { route ->
                NavigationStateBridge.updateSnapshot { prev ->
                    prev.copy(
                        activeRoute = route,
                        currentStepIndex = if (route.steps.size > 1) 1 else 0,
                        distanceToNextStepMeters = route.steps.firstOrNull()?.distanceMeters ?: route.totalDistanceMeters,
                        remainingRouteMeters = route.totalDistanceMeters,
                        remainingRouteSeconds = route.totalDurationSeconds
                    )
                }
            }
        }
    }

    private fun mapOsrmManeuver(type: String, modifier: String): Int {
        return when (type) {
            "depart" -> Maneuver.TYPE_DEPART
            "arrive" -> Maneuver.TYPE_DESTINATION
            "roundabout", "rotary" -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW
            "merge" -> Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED
            "on ramp" -> if (modifier.contains("left")) Maneuver.TYPE_ON_RAMP_NORMAL_LEFT else Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
            "off ramp" -> if (modifier.contains("left")) Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT else Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
            "fork" -> if (modifier.contains("left")) Maneuver.TYPE_FORK_LEFT else Maneuver.TYPE_FORK_RIGHT
            else -> when (modifier) {
                "left" -> Maneuver.TYPE_TURN_NORMAL_LEFT
                "sharp left" -> Maneuver.TYPE_TURN_SHARP_LEFT
                "slight left" -> Maneuver.TYPE_TURN_SLIGHT_LEFT
                "right" -> Maneuver.TYPE_TURN_NORMAL_RIGHT
                "sharp right" -> Maneuver.TYPE_TURN_SHARP_RIGHT
                "slight right" -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
                "uturn" -> Maneuver.TYPE_U_TURN_LEFT
                else -> Maneuver.TYPE_STRAIGHT
            }
        }
    }

    companion object {
        private const val TAG = "TrasaCarNav"
    }
}

/**
 * Android Auto address search screen so drivers can type a destination directly on the car screen.
 */
class TrasaCarSearchScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var searchJob: Job? = null
    private var results: List<AddressSearchResult> = emptyList()

    init {
        lifecycle.addObserver(this)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        searchJob?.cancel()
        scope.cancel()
    }

    override fun onGetTemplate(): Template {
        val listBuilder = ItemList.Builder()
            .setNoItemsMessage("Įveskite gatvę, miestą arba objektą Lietuvoje")

        results.take(6).forEach { item ->
            listBuilder.addItem(
                Row.Builder()
                    .setTitle(item.shortTitle)
                    .addText(item.subtitle.ifBlank { item.displayName })
                    .setOnClickListener {
                        startRouteAndPop(item)
                    }
                    .build()
            )
        }

        val callback = object : SearchTemplate.SearchCallback {
            override fun onSearchTextChanged(searchText: String) {
                runSearch(searchText)
            }

            override fun onSearchSubmitted(searchText: String) {
                runSearch(searchText, immediate = true)
            }
        }

        return SearchTemplate.Builder(callback)
            .setHeaderAction(Action.BACK)
            .setSearchHint("Kur važiuojame? (pvz., Gedimino pr.)")
            .setItemList(listBuilder.build())
            .build()
    }

    private fun runSearch(query: String, immediate: Boolean = false) {
        searchJob?.cancel()
        if (query.trim().length < 2) {
            results = emptyList()
            invalidate()
            return
        }
        searchJob = scope.launch {
            if (!immediate) delay(300L)
            results = OsrmRoutingClient.searchAddressLithuania(query)
            invalidate()
        }
    }

    private fun startRouteAndPop(target: AddressSearchResult) {
        NavigationStateBridge.sendCommand(
            CarAutoCommand.StartRoute(target.lat, target.lng, target.shortTitle)
        )
        scope.launch {
            val snap = NavigationStateBridge.snapshot.value
            val res = OsrmRoutingClient.fetchDrivingRoute(
                startLat = snap.currentLat,
                startLng = snap.currentLng,
                endLat = target.lat,
                endLng = target.lng,
                destinationLabel = target.shortTitle
            )
            res.onSuccess { route ->
                NavigationStateBridge.updateSnapshot { prev ->
                    prev.copy(
                        activeRoute = route,
                        currentStepIndex = if (route.steps.size > 1) 1 else 0,
                        distanceToNextStepMeters = route.steps.firstOrNull()?.distanceMeters ?: route.totalDistanceMeters,
                        remainingRouteMeters = route.totalDistanceMeters,
                        remainingRouteSeconds = route.totalDurationSeconds
                    )
                }
            }
            CarToast.makeText(carContext, "Maršrutas: ${target.shortTitle}", CarToast.LENGTH_SHORT).show()
            carContext.getCarService(ScreenManager::class.java).pop()
        }
    }
}
