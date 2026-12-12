package com.example.ui.map

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.AlertType
import com.example.data.AutomotivePoi
import com.example.data.AutomotivePoiType
import com.example.data.CarMeet
import com.example.data.DestinationPin
import com.example.data.DriveMode
import com.example.data.DriverLocation
import com.example.data.EismoinfoCategory
import com.example.data.EismoinfoItem
import com.example.data.NavigationRoute
import com.example.data.RoadAlert
import com.example.data.SectorDirection
import com.example.data.SpeedSector
import com.example.data.WazeAlertCategory
import com.example.telemetry.RoadSnapper
import com.example.telemetry.SectorSpeedEngine
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextSecondary
import okhttp3.OkHttpClient
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.tan

private const val TILE_PX = 256.0
private const val OSM_USER_AGENT = "TRASAMotorsportApp/1.0 (Android; OpenStreetMap)"

/**
 * Dark-night motorsport color matrix applied to standard keyless OpenStreetMap tiles.
 * Inverts bright daytime map tiles into deep obsidian-slate roads with crisp readable labels.
 */
private val DarkMotorsportOsmFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.82f, 0f, 0f, 0f, 224f,
            0f, -0.78f, 0f, 0f, 232f,
            0f, 0f, -0.70f, 0f, 246f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

object WebMercator {
    fun worldSizePx(zoom: Float): Double = TILE_PX * 2.0.pow(zoom.toDouble())

    fun latLngToWorldPx(lat: Double, lng: Double, zoom: Float): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val scale = worldSizePx(zoom)
        val x = ((lng + 180.0) / 360.0) * scale
        val latRad = clampedLat * PI / 180.0
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * scale
        return x to y
    }

    fun worldPxToLatLng(worldX: Double, worldY: Double, zoom: Float): Pair<Double, Double> {
        val scale = worldSizePx(zoom)
        val lng = ((worldX / scale) * 360.0 - 180.0).let {
            var v = it
            while (v < -180.0) v += 360.0
            while (v > 180.0) v -= 360.0
            v
        }
        val n = PI - (2.0 * PI * worldY) / scale
        val lat = (180.0 / PI) * atan(sinh(n))
        return lat.coerceIn(-85.0, 85.0) to lng
    }
}

private data class MarkerHitTarget(
    val x: Float,
    val y: Float,
    val radiusPx: Float,
    val priority: Int,
    val onHit: () -> Unit
)

private data class AlertCluster(
    val x: Float,
    val y: Float,
    val lat: Double,
    val lng: Double,
    val items: List<RoadAlert>
)

private data class PoiCluster(
    val x: Float,
    val y: Float,
    val lat: Double,
    val lng: Double,
    val items: List<AutomotivePoi>
)

private data class EismoinfoCluster(
    val x: Float,
    val y: Float,
    val lat: Double,
    val lng: Double,
    val items: List<EismoinfoItem>
)

@Composable
fun rememberOsmImageLoader(): ImageLoader {
    val context = LocalContext.current
    return remember(context) {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", OSM_USER_AGENT)
                    .build()
                chain.proceed(req)
            }
            .build()
        ImageLoader.Builder(context)
            .okHttpClient(client)
            .crossfade(false)
            .build()
    }
}

private fun shortestAngleLerp(currentDeg: Double, targetDeg: Double, factor: Double): Double {
    val delta = (((targetDeg - currentDeg) + 540.0) % 360.0) - 180.0
    return (currentDeg + delta * factor + 360.0) % 360.0
}

/**
 * High-performance 60 FPS dark-styled OpenStreetMap view for TRASA.
 * - Single-Canvas marker & polyline renderer with strict viewport culling + zoom clustering (zero radar lag)
 * - Exact mathematical coordinate centering (eliminates pin / GPS dot offset on all densities)
 * - 3D perspective tilt + heading-up rotation in Waze-style Drive Mode
 * - 60 FPS predictive smoothing for self & friends' real-time locations
 * - Long-press destination selection and tap hit-testing across clusters, POIs, radars, sectors, meets, and friends
 */
@Composable
fun OpenStreetMapView(
    centerLat: Double,
    centerLng: Double,
    zoom: Float,
    myLat: Double,
    myLng: Double,
    myHeadingDeg: Double = 0.0,
    mySpeedMps: Double = 0.0,
    myFixTimestampMs: Long = 0L,
    driveMode: DriveMode = DriveMode.IDLE,
    followMyLocation: Boolean = false,
    currentUserId: String,
    locations: List<DriverLocation>,
    alerts: List<RoadAlert>,
    sectors: List<SpeedSector>,
    meets: List<CarMeet>,
    automotivePois: List<AutomotivePoi> = emptyList(),
    eismoinfoItems: List<EismoinfoItem> = emptyList(),
    showMeets: Boolean,
    recordingRoutePoints: List<Pair<Double, Double>>,
    activeRoute: NavigationRoute? = null,
    alternativeRoutes: List<NavigationRoute> = emptyList(),
    stopPin: DestinationPin? = null,
    destinationPin: DestinationPin? = null,
    onCameraChange: (lat: Double, lng: Double, zoom: Float) -> Unit,
    onViewportBoundsChange: (south: Double, west: Double, north: Double, east: Double, zoom: Float) -> Unit = { _, _, _, _, _ -> },
    onMapLongPress: (lat: Double, lng: Double) -> Unit = { _, _ -> },
    onSelectAlternativeRoute: (NavigationRoute) -> Unit = {},
    onAlertClick: (RoadAlert) -> Unit,
    onSectorClick: (SpeedSector) -> Unit,
    onDriverClick: (DriverLocation) -> Unit,
    onMeetClick: (CarMeet) -> Unit,
    onPoiClick: (AutomotivePoi) -> Unit = {},
    onEismoinfoClick: (EismoinfoItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imageLoader = rememberOsmImageLoader()

    // --- 1. 60 FPS Predictive Real-Time Smoother (Self + Friends) ---
    var smoothMyLat by remember { mutableDoubleStateOf(myLat) }
    var smoothMyLng by remember { mutableDoubleStateOf(myLng) }
    var smoothHeading by remember { mutableDoubleStateOf(myHeadingDeg) }

    val smoothFriendCoords = remember { mutableStateMapOf<String, Pair<Double, Double>>() }
    var frameTick by remember { mutableLongStateOf(0L) }

    val latestMyLat by rememberUpdatedState(myLat)
    val latestMyLng by rememberUpdatedState(myLng)
    val latestMyHeading by rememberUpdatedState(myHeadingDeg)
    val latestMySpeedMps by rememberUpdatedState(mySpeedMps)
    val latestFixTimeMs by rememberUpdatedState(myFixTimestampMs)
    val latestLocations by rememberUpdatedState(locations)
    val latestActiveRoute by rememberUpdatedState(activeRoute)

    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val dtSec = if (lastFrameNs == 0L) 0.016 else ((frameNs - lastFrameNs) / 1_000_000_000.0).coerceIn(0.004, 0.08)
                lastFrameNs = frameNs

                // Velocity-based dead-reckoning prediction between GPS updates (capped at 1.4s),
                // snapped smoothly onto the active road polyline so the car glides along curves without drift!
                var targetLat = latestMyLat
                var targetLng = latestMyLng
                var targetHeading = latestMyHeading
                val speedMps = latestMySpeedMps
                if (speedMps >= 1.2 && latestFixTimeMs > 0L) {
                    val elapsedSinceFix = ((System.currentTimeMillis() - latestFixTimeMs) / 1000.0).coerceIn(0.0, 1.4)
                    val predMeters = speedMps * elapsedSinceFix * 0.85
                    val projected = RoadSnapper.projectAlongBearing(
                        lat = latestMyLat,
                        lng = latestMyLng,
                        bearingDeg = latestMyHeading,
                        distanceMeters = predMeters
                    )
                    val routePts = latestActiveRoute?.points
                    if (routePts != null && routePts.size >= 2) {
                        val snapped = RoadSnapper.snapToPolyline(
                            lat = projected.first,
                            lng = projected.second,
                            polyline = routePts,
                            maxSnapMeters = 40.0
                        )
                        if (snapped != null) {
                            targetLat = snapped.snappedLat
                            targetLng = snapped.snappedLng
                            if (RoadSnapper.absAngleDiffDeg(latestMyHeading, snapped.segmentBearingDeg) <= 65.0) {
                                targetHeading = snapped.segmentBearingDeg
                            }
                        } else {
                            targetLat = projected.first
                            targetLng = projected.second
                        }
                    } else {
                        targetLat = projected.first
                        targetLng = projected.second
                    }
                }

                // Critically-damped smooth interpolation (zero jumping, instant glide)
                val posAlpha = (1.0 - kotlin.math.exp(-dtSec * 9.5)).coerceIn(0.06, 0.48)
                val distJump = hypot(targetLat - smoothMyLat, targetLng - smoothMyLng)
                var changed = false
                if (distJump > 0.02) {
                    smoothMyLat = targetLat
                    smoothMyLng = targetLng
                    changed = true
                } else if (distJump > 1e-7) {
                    smoothMyLat += (targetLat - smoothMyLat) * posAlpha
                    smoothMyLng += (targetLng - smoothMyLng) * posAlpha
                    changed = true
                }

                val headDelta = abs((((targetHeading - smoothHeading) + 540.0) % 360.0) - 180.0)
                // Deadband of 2.2 degrees + turn-rate cap (max 52 deg/s) prevents camera wobble from minor GPS jitter
                if (headDelta > 2.2) {
                    val maxStepThisFrame = dtSec * 52.0
                    val signedDiff = RoadSnapper.shortestAngleDiffDeg(smoothHeading, targetHeading)
                    val dampedStep = (signedDiff * (dtSec * 5.2).coerceIn(0.04, 0.25))
                        .coerceIn(-maxStepThisFrame, maxStepThisFrame)
                    smoothHeading = ((smoothHeading + dampedStep) % 360.0 + 360.0) % 360.0
                    changed = true
                }

                // Smoothly glide friends' car coordinates between 1.5s Firestore snapshots
                val friendAlpha = (1.0 - kotlin.math.exp(-dtSec * 4.5)).coerceIn(0.04, 0.30)
                latestLocations.forEach { driver ->
                    if (driver.userId != currentUserId && driver.sharingActive) {
                        val prev = smoothFriendCoords[driver.userId]
                        if (prev == null || hypot(driver.latitude - prev.first, driver.longitude - prev.second) > 0.03) {
                            smoothFriendCoords[driver.userId] = driver.latitude to driver.longitude
                            changed = true
                        } else {
                            val d = hypot(driver.latitude - prev.first, driver.longitude - prev.second)
                            if (d > 1e-7) {
                                smoothFriendCoords[driver.userId] =
                                    (prev.first + (driver.latitude - prev.first) * friendAlpha) to
                                        (prev.second + (driver.longitude - prev.second) * friendAlpha)
                                changed = true
                            }
                        }
                    }
                }

                if (changed) {
                    frameTick++
                }
            }
        }
    }

    // --- 2. Waze 3D Tilt, Heading-Up Camera & Smooth Zoom/Pan Animation Engine ---
    val isDriveMode = driveMode != DriveMode.IDLE
    val tiltDeg by animateFloatAsState(
        targetValue = if (isDriveMode) 31f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "drive_tilt"
    )
    val pivotYFraction by animateFloatAsState(
        targetValue = if (isDriveMode) 0.72f else 0.5f,
        animationSpec = tween(durationMillis = 420),
        label = "drive_pivot_y"
    )
    val mapRotationDeg = if (isDriveMode && followMyLocation) -smoothHeading.toFloat() else 0f

    // Smooth camera center & zoom interpolator (powers smooth fly-to on recenter/search, smooth zoom +/- buttons, and speed-adaptive zoom!)
    var smoothCamLat by remember { mutableDoubleStateOf(centerLat) }
    var smoothCamLng by remember { mutableDoubleStateOf(centerLng) }
    var smoothZoom by remember { mutableDoubleStateOf(zoom.toDouble()) }
    var isUserDragging by remember { mutableLongStateOf(0L) }

    val targetCameraLat = if (isDriveMode && followMyLocation) smoothMyLat else centerLat
    val targetCameraLng = if (isDriveMode && followMyLocation) smoothMyLng else centerLng
    val latestTargetCamLat by rememberUpdatedState(targetCameraLat)
    val latestTargetCamLng by rememberUpdatedState(targetCameraLng)
    val latestTargetZoom by rememberUpdatedState(zoom.toDouble())
    val latestFollowMyLocation by rememberUpdatedState(followMyLocation)
    val latestIsDriveMode by rememberUpdatedState(isDriveMode)

    LaunchedEffect(Unit) {
        var lastCamNs = 0L
        while (true) {
            withFrameNanos { nowNs ->
                val dt = if (lastCamNs == 0L) 0.016 else ((nowNs - lastCamNs) / 1_000_000_000.0).coerceIn(0.004, 0.08)
                lastCamNs = nowNs

                // CRITICAL: While the user is actively dragging or pinching (and for 260ms after touch event),
                // NEVER overwrite smoothCamLat/smoothCamLng/smoothZoom from latestTargetCamLat/latestTargetZoom!
                // Doing so caused a 1-frame rubber-band spring back to the pre-recomposition parent state.
                val draggingRecently = (System.currentTimeMillis() - isUserDragging) < 260L
                if (!draggingRecently) {
                    var camChanged = false

                    // Smoothly interpolate zoom (for + / - buttons, cluster tap zoom, and speed-adaptive zoom in Drive Mode)
                    val zDelta = latestTargetZoom - smoothZoom
                    if (abs(zDelta) > 4.5) {
                        smoothZoom = latestTargetZoom
                        camChanged = true
                    } else if (abs(zDelta) > 0.0015) {
                        val zRate = if (latestIsDriveMode && latestFollowMyLocation) 4.2 else 9.5
                        val zAlpha = (1.0 - kotlin.math.exp(-dt * zRate)).coerceIn(0.04, 0.45)
                        smoothZoom += zDelta * zAlpha
                        camChanged = true
                    } else if (abs(zDelta) > 1e-5) {
                        smoothZoom = latestTargetZoom
                        camChanged = true
                    }

                    // Smoothly interpolate camera lat/lng (glides smoothly when pressing MyLocation button or selecting an address)
                    val dLat = latestTargetCamLat - smoothCamLat
                    val dLng = latestTargetCamLng - smoothCamLng
                    val distDeg = hypot(dLat, dLng)

                    if (latestIsDriveMode && latestFollowMyLocation) {
                        if (distDeg > 1e-8) {
                            smoothCamLat = latestTargetCamLat
                            smoothCamLng = latestTargetCamLng
                            camChanged = true
                        }
                    } else if (distDeg > 1.8) {
                        smoothCamLat = latestTargetCamLat
                        smoothCamLng = latestTargetCamLng
                        camChanged = true
                    } else if (distDeg > 1e-6) {
                        val panAlpha = (1.0 - kotlin.math.exp(-dt * 9.0)).coerceIn(0.06, 0.45)
                        smoothCamLat += dLat * panAlpha
                        smoothCamLng += dLng * panAlpha
                        camChanged = true
                    } else if (distDeg > 1e-8) {
                        smoothCamLat = latestTargetCamLat
                        smoothCamLng = latestTargetCamLng
                        camChanged = true
                    }

                    if (camChanged) {
                        frameTick++
                    }
                }
            }
        }
    }

    val effCenterLat = smoothCamLat
    val effCenterLng = smoothCamLng
    val effZoom = smoothZoom.toFloat().coerceIn(5f, 18.5f)

    // Pre-decode sector polylines once per list update (eliminates per-frame string parsing)
    val decodedSectors = remember(sectors) {
        sectors.map { sector ->
            val pts = sector.decodedRoutePoints()
            val mid = SectorSpeedEngine.interpolateAlongPolyline(pts, 0.5f)
            Triple(sector, pts, mid)
        }
    }

    // Cached Android Paints for ultra-fast Canvas badges & crisp typography
    val badgeTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.White.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = with(density) { 11.sp.toPx() }
        }
    }
    val smallGlyphPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AsphaltBlack.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = with(density) { 10.5.sp.toPx() }
        }
    }
    val labelPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.White.toArgb()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = with(density) { 10.5.sp.toPx() }
        }
    }

    // Vector Pictogram Painters for 60 FPS Canvas map pins (replaces single-letter glyphs!)
    val cameraIconPainter = rememberVectorPainter(Icons.Filled.CameraAlt)
    val policeIconPainter = rememberVectorPainter(Icons.Filled.LocalPolice)
    val trafficLightIconPainter = rememberVectorPainter(Icons.Filled.Traffic)
    val warningIconPainter = rememberVectorPainter(Icons.Filled.Warning)
    val securityIconPainter = rememberVectorPainter(Icons.Filled.Security)
    val roadWorksIconPainter = rememberVectorPainter(Icons.Filled.Construction)
    val carWashIconPainter = rememberVectorPainter(Icons.Filled.LocalCarWash)
    val fuelIconPainter = rememberVectorPainter(Icons.Filled.LocalGasStation)
    val parkingIconPainter = rememberVectorPainter(Icons.Filled.LocalParking)
    val videoCamIconPainter = rememberVectorPainter(Icons.Filled.Videocam)
    val snowIconPainter = rememberVectorPainter(Icons.Filled.AcUnit)
    val thermostatIconPainter = rememberVectorPainter(Icons.Filled.Thermostat)
    val timelineIconPainter = rememberVectorPainter(Icons.Filled.Timeline)

    val latestLat by rememberUpdatedState(effCenterLat)
    val latestLng by rememberUpdatedState(effCenterLng)
    val latestZoom by rememberUpdatedState(effZoom)
    val latestPivotY by rememberUpdatedState(pivotYFraction)
    val latestOnCameraChange by rememberUpdatedState(onCameraChange)
    val latestOnLongPress by rememberUpdatedState(onMapLongPress)

    // Store hit targets computed on each draw/layout for instant tap detection
    val hitTargets = remember { ArrayList<MarkerHitTarget>(128) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E17))
            .clipToBounds()
            .testTag("osm_map_canvas")
    ) {
        val widthPx = with(density) { maxWidth.toPx().toDouble() }
        val heightPx = with(density) { maxHeight.toPx().toDouble() }

        // Symmetrical 360° overscan around the rotation & tilt pivot:
        // When the map is tilted 31° and rotated to ANY compass angle (90° East, 180° South, 270° West),
        // the top of the screen projects into what was originally the left, bottom, or right side of the inner surface!
        // Making padSide, padTop, and padBottom all >= 0.85 * max(widthPx, heightPx) guarantees 100% tile coverage at ALL 360° angles.
        val expandFor3D = isDriveMode || tiltDeg > 0.5f || abs(mapRotationDeg) > 0.5f
        val maxDimPx = maxOf(widthPx, heightPx)
        val padSidePx = if (expandFor3D) (maxDimPx * 0.82).roundToInt() else 0
        val padTopPx = if (expandFor3D) (maxDimPx * 0.92).roundToInt() else 0
        val padBottomPx = if (expandFor3D) (maxDimPx * 0.92).roundToInt() else 0

        val surfaceWidthPx = widthPx + padSidePx * 2.0
        val surfaceHeightPx = heightPx + padTopPx + padBottomPx
        val widthPxF = surfaceWidthPx.toFloat()
        val heightPxF = surfaceHeightPx.toFloat()
        val surfaceWidthDp = with(density) { surfaceWidthPx.toFloat().toDp() }
        val surfaceHeightDp = with(density) { surfaceHeightPx.toFloat().toDp() }

        // Consume frameTick inside this scope so 60fps smoother smoothly updates Canvas
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTick

        val (centerWx, centerWy) = WebMercator.latLngToWorldPx(effCenterLat, effCenterLng, effZoom)
        val anchorLocalX = padSidePx + widthPx * 0.5
        val anchorLocalY = padTopPx + heightPx * pivotYFraction.toDouble()
        val topLeftWx = centerWx - anchorLocalX
        val topLeftWy = centerWy - anchorLocalY
        val surfacePivotYFraction = (anchorLocalY / surfaceHeightPx).toFloat().coerceIn(0.08f, 0.92f)

        val latestPadSidePx by rememberUpdatedState(padSidePx)
        val latestPadTopPx by rememberUpdatedState(padTopPx)

        // Notify viewport bounds for debounced OSM Automotive POI loading
        val (northLat, westLng) = WebMercator.worldPxToLatLng(centerWx - widthPx * 0.5, centerWy - heightPx * 0.5, effZoom)
        val (southLat, eastLng) = WebMercator.worldPxToLatLng(centerWx + widthPx * 0.5, centerWy + heightPx * 0.5, effZoom)
        LaunchedEffect(
            (effCenterLat * 200).roundToInt(),
            (effCenterLng * 200).roundToInt(),
            (effZoom * 2).roundToInt()
        ) {
            onViewportBoundsChange(southLat, westLng, northLat, eastLng, effZoom)
        }

        val tileZoom = floor(effZoom).toInt().coerceIn(5, 18)
        val tileScale = 2.0.pow((effZoom - tileZoom).toDouble())
        val renderedTilePx = (TILE_PX * tileScale).toFloat()
        val renderedTileDp = with(density) { (renderedTilePx + 1.5f).toDp() }
        val maxTileIndex = (1 shl tileZoom)

        // Compute candidate tile range covering the entire symmetrical 3D surface
        val minTx = floor(topLeftWx / renderedTilePx).toInt() - 1
        val maxTx = ceil((topLeftWx + surfaceWidthPx) / renderedTilePx).toInt() + 1
        val minTy = (floor(topLeftWy / renderedTilePx).toInt() - 1).coerceAtLeast(0)
        val maxTy = (ceil((topLeftWy + surfaceHeightPx) / renderedTilePx).toInt() + 1).coerceAtMost(maxTileIndex - 1)

        // Radial distance filter from the 3D pivot (rotation-invariant across all 360° headings!)
        val maxVisibleRadiusPx = hypot(widthPx * 0.65, heightPx * 1.18) + renderedTilePx * 1.25

        fun latLngToScreen(lat: Double, lng: Double): Offset {
            val (wx, wy) = WebMercator.latLngToWorldPx(lat, lng, effZoom)
            return Offset((wx - topLeftWx).toFloat(), (wy - topLeftWy).toFloat())
        }

        // Pre-cluster Alerts & POIs strictly within expanded surface for 60 FPS performance
        val cullMarginPx = with(density) { 64.dp.toPx() }
        val clusterCellPx = with(density) { 46.dp.toPx() }
        val useClustering = effZoom < 11.2f

        val alertClusters = buildAlertClusters(
            alerts = alerts,
            widthPxF = widthPxF,
            heightPxF = heightPxF,
            marginPx = cullMarginPx,
            cellPx = clusterCellPx,
            enableCluster = useClustering,
            project = ::latLngToScreen
        )
        val poiClusters = buildPoiClusters(
            pois = automotivePois,
            widthPxF = widthPxF,
            heightPxF = heightPxF,
            marginPx = cullMarginPx,
            cellPx = clusterCellPx,
            enableCluster = effZoom < 14.0f,
            project = ::latLngToScreen
        )
        val eismoinfoClusters = buildEismoinfoClusters(
            items = eismoinfoItems,
            widthPxF = widthPxF,
            heightPxF = heightPxF,
            marginPx = cullMarginPx,
            cellPx = clusterCellPx,
            enableCluster = effZoom < 12.0f,
            project = ::latLngToScreen
        )

        // Rebuild interactive hit targets in sync with current screen projections
        hitTargets.clear()
        val hitRadius = with(density) { 26.dp.toPx() }

        // 3D perspective + heading-up transform container (symmetrically overscanned 360° to fill top horizon at any rotation!)
        Box(
            modifier = Modifier
                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                .offset { IntOffset(-padSidePx, -padTopPx) }
                .size(surfaceWidthDp, surfaceHeightDp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, surfacePivotYFraction)
                    rotationX = tiltDeg
                    rotationZ = mapRotationDeg
                    cameraDistance = 28f * density.density
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        isUserDragging = System.currentTimeMillis()
                        // Read smoothZoom / smoothCamLat / smoothCamLng directly from state (0-frame lag!)
                        val curZoom = smoothZoom.toFloat().coerceIn(5f, 18.5f)
                        val zoomDelta = (ln(zoomChange.coerceIn(0.5f, 2f)) / ln(2.0)).toFloat()
                        val newZoom = (curZoom + zoomDelta).coerceIn(5f, 18.5f)
                        val (wx, wy) = WebMercator.latLngToWorldPx(smoothCamLat, smoothCamLng, curZoom)
                        val scaleRatio = 2.0.pow((newZoom - curZoom).toDouble())
                        val newWx = (wx - pan.x) * scaleRatio
                        val newWy = (wy - pan.y) * scaleRatio
                        val (newLat, newLng) = WebMercator.worldPxToLatLng(newWx, newWy, newZoom)
                        smoothCamLat = newLat
                        smoothCamLng = newLng
                        smoothZoom = newZoom.toDouble()
                        frameTick++
                        latestOnCameraChange(newLat, newLng, newZoom)
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { tapOffset ->
                            var bestTarget: MarkerHitTarget? = null
                            var bestScore = Float.MAX_VALUE
                            for (i in 0 until hitTargets.size) {
                                val t = hitTargets[i]
                                val d = hypot(tapOffset.x - t.x, tapOffset.y - t.y)
                                if (d <= t.radiusPx) {
                                    val score = d - t.priority * 4f
                                    if (score < bestScore) {
                                        bestScore = score
                                        bestTarget = t
                                    }
                                }
                            }
                            bestTarget?.onHit?.invoke()
                        },
                        onLongPress = { pressOffset ->
                            val curZoom = latestZoom
                            val (cWx, cWy) = WebMercator.latLngToWorldPx(latestLat, latestLng, curZoom)
                            val tlWx = cWx - (latestPadSidePx + widthPx * 0.5)
                            val tlWy = cWy - (latestPadTopPx + heightPx * latestPivotY.toDouble())
                            val (lat, lng) = WebMercator.worldPxToLatLng(
                                tlWx + pressOffset.x,
                                tlWy + pressOffset.y,
                                curZoom
                            )
                            latestOnLongPress(lat, lng)
                        }
                    )
                }
        ) {
            // Subtle dark blueprint grid fallback behind tiles
            Canvas(modifier = Modifier.fillMaxSize()) {
                val step = 64f
                var x = 0f
                while (x < size.width) {
                    drawLine(Color(0xFF141B2B), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    x += step
                }
                var y = 0f
                while (y < size.height) {
                    drawLine(Color(0xFF141B2B), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    y += step
                }
            }

            // 1. Keyless Dark-Night OpenStreetMap Tiles (360° rotation-invariant radial horizon coverage!)
            val halfTile = renderedTilePx * 0.5
            for (tx in minTx..maxTx) {
                val wrappedTx = ((tx % maxTileIndex) + maxTileIndex) % maxTileIndex
                val rawTileX = tx * renderedTilePx - topLeftWx
                for (ty in minTy..maxTy) {
                    val rawTileY = ty * renderedTilePx - topLeftWy
                    if (expandFor3D) {
                        val relX = (rawTileX + halfTile) - anchorLocalX
                        val relY = (rawTileY + halfTile) - anchorLocalY
                        if (hypot(relX, relY) > maxVisibleRadiusPx) {
                            continue
                        }
                    }

                    val screenX = rawTileX.roundToInt()
                    val screenY = rawTileY.roundToInt()
                    val tileUrl = com.example.data.SelfHostedServerConfig.buildTileUrl(tileZoom, wrappedTx, ty)

                    AsyncImage(
                        model = remember(tileUrl) {
                            ImageRequest.Builder(context)
                                .data(tileUrl)
                                .memoryCachePolicy(CachePolicy.ENABLED)
                                .diskCachePolicy(CachePolicy.ENABLED)
                                .build()
                        },
                        imageLoader = imageLoader,
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = DarkMotorsportOsmFilter,
                        modifier = Modifier
                            .offset { IntOffset(screenX, screenY) }
                            .size(renderedTileDp)
                    )
                }
            }

            // 2. Single-Pass 60 FPS Vector Canvas (Routes, Sectors + Direction Arrows, POIs, Radars, Meets, Friends, GPS)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val sectorDash = PathEffect.dashPathEffect(floatArrayOf(18f, 10f), 0f)
                val densityPx = density.density
                val counterRotateDeg = -mapRotationDeg

                // A0. Waze-Style Unselected Alternative Routes (tap mid-route badge to switch!)
                alternativeRoutes.forEach { altRoute ->
                    if (altRoute != activeRoute && altRoute.points.size >= 2) {
                        val altPts = altRoute.points.map { latLngToScreen(it.first, it.second) }
                        val altPath = Path().apply {
                            moveTo(altPts.first().x, altPts.first().y)
                            for (i in 1 until altPts.size) {
                                lineTo(altPts[i].x, altPts[i].y)
                            }
                        }
                        drawPath(
                            path = altPath,
                            color = Color(0xFF64748B).copy(alpha = 0.55f),
                            style = Stroke(width = 10f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = altPath,
                            color = Color(0xFF94A3B8).copy(alpha = 0.88f),
                            style = Stroke(width = 4.5f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        val midIdx = (altPts.size / 2).coerceIn(0, altPts.lastIndex)
                        val midPos = altPts[midIdx]
                        if (isPointNearViewport(midPos, widthPxF, heightPxF, cullMarginPx)) {
                            val mins = (altRoute.totalDurationSeconds / 60.0).roundToInt().coerceAtLeast(1)
                            rotate(degrees = counterRotateDeg, pivot = midPos) {
                                drawLabelPill(
                                    anchor = Offset(midPos.x, midPos.y),
                                    text = "${mins} min.",
                                    accentColor = Color(0xFF94A3B8),
                                    labelPaint = labelPaint,
                                    densityPx = densityPx
                                )
                            }
                            hitTargets += MarkerHitTarget(
                                x = midPos.x,
                                y = midPos.y,
                                radiusPx = hitRadius * 1.35f,
                                priority = 2
                            ) { onSelectAlternativeRoute(altRoute) }
                        }
                    }
                }

                // A. Active OSRM Road Navigation Route Polyline
                activeRoute?.let { route ->
                    if (route.points.size >= 2) {
                        val screenPts = route.points.map { latLngToScreen(it.first, it.second) }
                        val routePath = Path().apply {
                            moveTo(screenPts.first().x, screenPts.first().y)
                            for (i in 1 until screenPts.size) {
                                lineTo(screenPts[i].x, screenPts[i].y)
                            }
                        }
                        drawPath(
                            path = routePath,
                            color = NitroCyan.copy(alpha = 0.28f),
                            style = Stroke(width = 16f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = routePath,
                            color = NitroCyan,
                            style = Stroke(width = 6.5f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = routePath,
                            color = AcidLime.copy(alpha = 0.9f),
                            style = Stroke(width = 2.5f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        // Destination Finish Ring
                        val destPos = screenPts.last()
                        drawDestinationMarker(destPos, densityPx)
                    }
                }

                // A2. Intermediate Waypoint / Stop Pin ("Stotelė")
                stopPin?.let { stop ->
                    val stopPos = latLngToScreen(stop.lat, stop.lng)
                    if (isPointNearViewport(stopPos, widthPxF, heightPxF, cullMarginPx)) {
                        drawCircle(color = AmberFlash.copy(alpha = 0.28f), radius = 15f * densityPx, center = stopPos)
                        drawCircle(color = AsphaltBlack, radius = 9f * densityPx, center = stopPos)
                        drawCircle(color = AmberFlash, radius = 6.5f * densityPx, center = stopPos)
                        rotate(degrees = counterRotateDeg, pivot = stopPos) {
                            drawLabelPill(
                                anchor = Offset(stopPos.x, stopPos.y + 18f * densityPx),
                                text = "Stotelė: ${stop.label.take(18)}",
                                accentColor = AmberFlash,
                                labelPaint = labelPaint,
                                densityPx = densityPx
                            )
                        }
                    }
                }

                // B. KTVIS & Community Speed Sectors with Directional Arrowheads
                decodedSectors.forEach { (sector, route, midLatLng) ->
                    if (route.size < 2) return@forEach
                    val startScreen = latLngToScreen(route.first().first, route.first().second)
                    val endScreen = latLngToScreen(route.last().first, route.last().second)
                    val midScreen = latLngToScreen(midLatLng.first, midLatLng.second)

                    // Quick viewport cull on start/mid/end
                    val visible = isPointNearViewport(startScreen, widthPxF, heightPxF, cullMarginPx * 2f) ||
                        isPointNearViewport(endScreen, widthPxF, heightPxF, cullMarginPx * 2f) ||
                        isPointNearViewport(midScreen, widthPxF, heightPxF, cullMarginPx * 2f)
                    if (!visible) return@forEach

                    val screenPts = route.map { latLngToScreen(it.first, it.second) }
                    val path = Path().apply {
                        moveTo(screenPts.first().x, screenPts.first().y)
                        for (idx in 1 until screenPts.size) {
                            lineTo(screenPts[idx].x, screenPts[idx].y)
                        }
                    }

                    val lineColor = when {
                        sector.direction == SectorDirection.BIDIRECTIONAL -> Color(0xFFFFC107)
                        sector.isOfficialKtvis -> Color(0xFFFF9800)
                        else -> AmberFlash
                    }

                    drawPath(
                        path = path,
                        color = lineColor.copy(alpha = 0.24f),
                        style = Stroke(width = 11f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(
                            width = 3.5f * densityPx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = sectorDash
                        )
                    )

                    // Draw directional chevron arrowheads along the sector curve!
                    drawSectorDirectionArrows(
                        screenPts = screenPts,
                        bidirectional = sector.direction == SectorDirection.BIDIRECTIONAL,
                        color = lineColor,
                        densityPx = densityPx
                    )

                    // Entry & Exit Gates centered EXACTLY at coordinates
                    val gateR = 5.5f * densityPx
                    if (sector.direction == SectorDirection.BIDIRECTIONAL) {
                        drawCircle(color = NitroCyan, radius = gateR, center = startScreen)
                        drawCircle(color = AsphaltBlack, radius = gateR * 0.45f, center = startScreen)
                        drawCircle(color = NitroCyan, radius = gateR, center = endScreen)
                        drawCircle(color = AsphaltBlack, radius = gateR * 0.45f, center = endScreen)
                    } else {
                        // Green entry gate -> Crimson exit gate
                        drawCircle(color = SectorSafeGreen, radius = gateR, center = startScreen)
                        drawCircle(color = AsphaltBlack, radius = gateR * 0.45f, center = startScreen)
                        drawCircle(color = RadarCrimson, radius = gateR, center = endScreen)
                        drawCircle(color = AsphaltBlack, radius = gateR * 0.45f, center = endScreen)
                    }

                    // Crisp Speed Limit Midpoint Pill (centered exactly at midScreen, upright in 3D Drive Mode)
                    if (effZoom >= 10.5f && isPointNearViewport(midScreen, widthPxF, heightPxF, cullMarginPx)) {
                        val dirGlyph = when (sector.direction) {
                            SectorDirection.BIDIRECTIONAL -> "⇄"
                            SectorDirection.FORWARD, SectorDirection.REVERSE -> "→"
                        }
                        val pillText = "$dirGlyph ${sector.speedLimitKmh}"
                        rotate(degrees = counterRotateDeg, pivot = midScreen) {
                            val pillW = 48f * densityPx
                            val pillH = 21f * densityPx
                            val topLeft = Offset(midScreen.x - pillW / 2f, midScreen.y - pillH / 2f)
                            drawRoundRect(
                                color = AsphaltBlack.copy(alpha = 0.92f),
                                topLeft = topLeft,
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx)
                            )
                            drawRoundRect(
                                color = lineColor,
                                topLeft = topLeft,
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx),
                                style = Stroke(width = 1.5f * densityPx)
                            )
                            badgeTextPaint.color = lineColor.toArgb()
                            val baselineY = midScreen.y - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                            drawContext.canvas.nativeCanvas.drawText(pillText, midScreen.x, baselineY, badgeTextPaint)
                        }
                        hitTargets += MarkerHitTarget(
                            x = midScreen.x,
                            y = midScreen.y,
                            radiusPx = hitRadius,
                            priority = 2,
                            onHit = { onSectorClick(sector) }
                        )
                    }
                }

                // C. Live Curved GPS Trail while recording a new Speed Sector
                if (recordingRoutePoints.isNotEmpty()) {
                    val livePts = recordingRoutePoints.map { latLngToScreen(it.first, it.second) } +
                        latLngToScreen(smoothMyLat, smoothMyLng)
                    if (livePts.size >= 2) {
                        val livePath = Path().apply {
                            moveTo(livePts.first().x, livePts.first().y)
                            for (idx in 1 until livePts.size) {
                                lineTo(livePts[idx].x, livePts[idx].y)
                            }
                        }
                        drawPath(
                            path = livePath,
                            color = AcidLime.copy(alpha = 0.28f),
                            style = Stroke(width = 12f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = livePath,
                            color = AcidLime,
                            style = Stroke(
                                width = 4f * densityPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = sectorDash
                            )
                        )
                    }
                    val start = livePts.first()
                    drawCircle(color = AcidLime.copy(alpha = 0.26f), radius = 16f * densityPx, center = start)
                    drawCircle(color = AcidLime, radius = 7f * densityPx, center = start)
                    drawCircle(color = AsphaltBlack, radius = 3f * densityPx, center = start)
                }

                // D. Automotive POIs (Car Washes [Self-Service vs Auto], Fuel Stations, Parking/Rest) with Vector Pictograms
                poiClusters.forEach { cluster ->
                    val center = Offset(cluster.x, cluster.y)
                    if (cluster.items.size == 1) {
                        val poi = cluster.items.first()
                        val accent = poiAccentColor(poi.type)
                        val painter = when (poi.type) {
                            AutomotivePoiType.CAR_WASH_SELF, AutomotivePoiType.CAR_WASH_AUTO -> carWashIconPainter
                            AutomotivePoiType.FUEL -> fuelIconPainter
                            AutomotivePoiType.PARKING_REST -> parkingIconPainter
                        }
                        val r = 13.5f * densityPx
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            drawCircle(color = AsphaltBlack.copy(alpha = 0.94f), radius = r, center = center)
                            drawCircle(color = accent, radius = r, center = center, style = Stroke(width = 2f * densityPx))
                            drawVectorIconCentered(
                                painter = painter,
                                center = center,
                                iconSizePx = 15.5f * densityPx,
                                tint = accent
                            )
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 1,
                            onHit = { onPoiClick(poi) }
                        )
                    } else {
                        val accent = poiAccentColor(cluster.items.first().type)
                        val r = 15f * densityPx
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            drawCircle(color = AsphaltBlack.copy(alpha = 0.94f), radius = r, center = center)
                            drawCircle(color = accent, radius = r, center = center, style = Stroke(width = 2.2f * densityPx))
                            badgeTextPaint.color = accent.toArgb()
                            val baselineY = center.y - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                            drawContext.canvas.nativeCanvas.drawText(
                                cluster.items.size.toString(),
                                center.x,
                                baselineY,
                                badgeTextPaint
                            )
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 1,
                            onHit = {
                                latestOnCameraChange(cluster.lat, cluster.lng, (effZoom + 2.2f).coerceAtMost(16.5f))
                            }
                        )
                    }
                }

                // D2. Official eismoinfo.lt (Via Lietuva) Road Works Polylines, KOS Weather, Cameras, Conditions & Flow
                eismoinfoItems.forEach { item ->
                    if (item.polylinePoints.size < 2) return@forEach
                    val firstScreen = latLngToScreen(item.polylinePoints.first().first, item.polylinePoints.first().second)
                    val lastScreen = latLngToScreen(item.polylinePoints.last().first, item.polylinePoints.last().second)
                    val midScreen = latLngToScreen(item.latitude, item.longitude)
                    val visible = isPointNearViewport(firstScreen, widthPxF, heightPxF, cullMarginPx * 2f) ||
                        isPointNearViewport(lastScreen, widthPxF, heightPxF, cullMarginPx * 2f) ||
                        isPointNearViewport(midScreen, widthPxF, heightPxF, cullMarginPx * 2f)
                    if (!visible) return@forEach

                    val polyPts = item.polylinePoints.map { latLngToScreen(it.first, it.second) }
                    val ePath = Path().apply {
                        moveTo(polyPts.first().x, polyPts.first().y)
                        for (idx in 1 until polyPts.size) {
                            lineTo(polyPts[idx].x, polyPts[idx].y)
                        }
                    }
                    val lineAccent = eismoinfoAccentColor(item.category)
                    drawPath(
                        path = ePath,
                        color = lineAccent.copy(alpha = 0.25f),
                        style = Stroke(width = 11f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = ePath,
                        color = lineAccent,
                        style = Stroke(
                            width = 3.5f * densityPx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = sectorDash
                        )
                    )
                }

                eismoinfoClusters.forEach { cluster ->
                    val center = Offset(cluster.x, cluster.y)
                    if (cluster.items.size == 1) {
                        val item = cluster.items.first()
                        val accent = eismoinfoItemAccentColor(item)
                        val isTempPill = item.category == EismoinfoCategory.WEATHER_STATIONS && item.airTempC != null
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            if (isTempPill) {
                                val glyph = eismoinfoGlyph(item)
                                val textW = badgeTextPaint.measureText(glyph)
                                val pillW = (textW + 14f * densityPx).coerceAtLeast(36f * densityPx)
                                val pillH = 22f * densityPx
                                val tl = Offset(center.x - pillW / 2f, center.y - pillH / 2f)
                                drawRoundRect(
                                    color = AsphaltBlack.copy(alpha = 0.94f),
                                    topLeft = tl,
                                    size = Size(pillW, pillH),
                                    cornerRadius = CornerRadius(11f * densityPx, 11f * densityPx)
                                )
                                drawRoundRect(
                                    color = accent,
                                    topLeft = tl,
                                    size = Size(pillW, pillH),
                                    cornerRadius = CornerRadius(11f * densityPx, 11f * densityPx),
                                    style = Stroke(width = 1.8f * densityPx)
                                )
                                badgeTextPaint.color = accent.toArgb()
                                val baselineY = center.y - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                                drawContext.canvas.nativeCanvas.drawText(glyph, center.x, baselineY, badgeTextPaint)
                            } else {
                                val r = 14f * densityPx
                                drawCircle(color = accent.copy(alpha = 0.20f), radius = r + 3f * densityPx, center = center)
                                drawCircle(color = AsphaltBlack.copy(alpha = 0.95f), radius = r, center = center)
                                drawCircle(color = accent, radius = r, center = center, style = Stroke(width = 2f * densityPx))
                                val painter = when (item.category) {
                                    EismoinfoCategory.ROAD_WORKS -> roadWorksIconPainter
                                    EismoinfoCategory.WEATHER_STATIONS -> thermostatIconPainter
                                    EismoinfoCategory.ROAD_CAMERAS -> videoCamIconPainter
                                    EismoinfoCategory.DRIVING_CONDITIONS -> snowIconPainter
                                    EismoinfoCategory.TRAFFIC_INTENSITY -> timelineIconPainter
                                }
                                drawVectorIconCentered(
                                    painter = painter,
                                    center = center,
                                    iconSizePx = 16f * densityPx,
                                    tint = accent
                                )
                            }
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 2,
                            onHit = { onEismoinfoClick(item) }
                        )
                    } else {
                        val accent = eismoinfoAccentColor(cluster.items.first().category)
                        val r = 15.5f * densityPx
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            drawCircle(color = accent.copy(alpha = 0.22f), radius = r + 3.5f * densityPx, center = center)
                            drawCircle(color = AsphaltBlack.copy(alpha = 0.94f), radius = r, center = center)
                            drawCircle(color = accent, radius = r, center = center, style = Stroke(width = 2.2f * densityPx))
                            badgeTextPaint.color = accent.toArgb()
                            val baselineY = center.y - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                            drawContext.canvas.nativeCanvas.drawText(
                                cluster.items.size.toString(),
                                center.x,
                                baselineY,
                                badgeTextPaint
                            )
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 2,
                            onHit = {
                                latestOnCameraChange(cluster.lat, cluster.lng, (effZoom + 2.2f).coerceAtMost(15.5f))
                            }
                        )
                    }
                }

                // E. KTVIS, Waze & Community Road Alert Pins / Clusters with Vector Pictograms (exact-centered, 60 FPS!)
                alertClusters.forEach { cluster ->
                    val center = Offset(cluster.x, cluster.y)
                    if (cluster.items.size == 1) {
                        val alert = cluster.items.first()
                        val accent = alertItemAccentColor(alert)
                        val painter = when (alert.wazeCategory) {
                            WazeAlertCategory.POLICE -> policeIconPainter
                            WazeAlertCategory.ACCIDENT -> warningIconPainter
                            WazeAlertCategory.HAZARD -> warningIconPainter
                            WazeAlertCategory.JAM -> trafficLightIconPainter
                            WazeAlertCategory.ROAD_WORKS -> roadWorksIconPainter
                            null -> when (alert.typeEnum()) {
                                AlertType.SPEED_CAMERA -> cameraIconPainter
                                AlertType.POLICE -> policeIconPainter
                                AlertType.TRAFFIC_LIGHT -> trafficLightIconPainter
                                AlertType.HAZARD -> warningIconPainter
                                AlertType.CHECKPOINT -> securityIconPainter
                            }
                        }
                        val r = 15f * densityPx
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            drawCircle(color = accent.copy(alpha = 0.24f), radius = r + 3.5f * densityPx, center = center)
                            drawCircle(color = AsphaltBlack.copy(alpha = 0.96f), radius = r, center = center)
                            drawCircle(color = accent, radius = r, center = center, style = Stroke(width = 2.2f * densityPx))
                            drawVectorIconCentered(
                                painter = painter,
                                center = center,
                                iconSizePx = 17f * densityPx,
                                tint = accent
                            )
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 3,
                            onHit = { onAlertClick(alert) }
                        )
                    } else {
                        val firstAlert = cluster.items.first()
                        val clusterAccent = if (cluster.items.all { it.isWazeLive }) {
                            alertItemAccentColor(firstAlert)
                        } else {
                            AmberFlash
                        }
                        val r = 16.5f * densityPx
                        rotate(degrees = counterRotateDeg, pivot = center) {
                            drawCircle(color = clusterAccent.copy(alpha = 0.24f), radius = r + 4f * densityPx, center = center)
                            drawCircle(color = AsphaltBlack.copy(alpha = 0.95f), radius = r, center = center)
                            drawCircle(color = clusterAccent, radius = r, center = center, style = Stroke(width = 2.4f * densityPx))
                            badgeTextPaint.color = clusterAccent.toArgb()
                            val baselineY = center.y - (badgeTextPaint.descent() + badgeTextPaint.ascent()) / 2f
                            drawContext.canvas.nativeCanvas.drawText(
                                cluster.items.size.toString(),
                                center.x,
                                baselineY,
                                badgeTextPaint
                            )
                        }
                        hitTargets += MarkerHitTarget(
                            x = center.x,
                            y = center.y,
                            radiusPx = hitRadius,
                            priority = 3,
                            onHit = {
                                latestOnCameraChange(cluster.lat, cluster.lng, (effZoom + 2.2f).coerceAtMost(16.0f))
                            }
                        )
                    }
                }

                // F. Meets / Spots Pins (exact-centered dot at coordinate + upright pill right above it)
                if (showMeets) {
                    meets.forEach { meet ->
                        val pos = latLngToScreen(meet.latitude, meet.longitude)
                        if (!isPointNearViewport(pos, widthPxF, heightPxF, cullMarginPx)) return@forEach
                        rotate(degrees = counterRotateDeg, pivot = pos) {
                            // Anchor dot right on exact coordinate
                            drawCircle(color = NitroCyan.copy(alpha = 0.28f), radius = 10f * densityPx, center = pos)
                            drawCircle(color = NitroCyan, radius = 5.5f * densityPx, center = pos)
                            drawCircle(color = AsphaltBlack, radius = 2.5f * densityPx, center = pos)

                            // Clean upright pill directly above anchor dot
                            val label = meet.spotName.take(13)
                            val textW = labelPaint.measureText(label)
                            val pillW = (textW + 18f * densityPx).coerceAtLeast(48f * densityPx)
                            val pillH = 21f * densityPx
                            val pillCenterY = pos.y - 20f * densityPx
                            val tl = Offset(pos.x - pillW / 2f, pillCenterY - pillH / 2f)
                            drawRoundRect(
                                color = AsphaltBlack.copy(alpha = 0.92f),
                                topLeft = tl,
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx)
                            )
                            drawRoundRect(
                                color = NitroCyan,
                                topLeft = tl,
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx),
                                style = Stroke(width = 1.5f * densityPx)
                            )
                            labelPaint.color = NitroCyan.toArgb()
                            val baselineY = pillCenterY - (labelPaint.descent() + labelPaint.ascent()) / 2f
                            drawContext.canvas.nativeCanvas.drawText(label, pos.x, baselineY, labelPaint)
                        }
                        hitTargets += MarkerHitTarget(
                            x = pos.x,
                            y = pos.y,
                            radiusPx = hitRadius * 1.15f,
                            priority = 4,
                            onHit = { onMeetClick(meet) }
                        )
                    }
                }

                // G. Friends' Live Car Pins (60 FPS smoothly interpolated positions, exact-centered!)
                locations.forEach { driver ->
                    if (driver.userId == currentUserId || !driver.sharingActive) return@forEach
                    val smoothCoord = smoothFriendCoords[driver.userId] ?: (driver.latitude to driver.longitude)
                    val pos = latLngToScreen(smoothCoord.first, smoothCoord.second)
                    if (!isPointNearViewport(pos, widthPxF, heightPxF, cullMarginPx)) return@forEach
                    val carColor = parseHexColor(driver.carColorHex, NitroCyan)

                    // Exact-centered directional car chevron or dot
                    rotate(degrees = driver.heading.toFloat(), pivot = pos) {
                        drawCircle(color = carColor.copy(alpha = 0.26f), radius = 13f * densityPx, center = pos)
                        drawNavigationChevron(center = pos, radius = 9.5f * densityPx, fill = carColor, stroke = AsphaltBlack)
                    }

                    // Upright name + car make/model tag above friend's exact position (no speed or extra clutter)
                    rotate(degrees = counterRotateDeg, pivot = pos) {
                        val cleanMakeModel = driver.carName.substringBefore("•").trim()
                        val tag = if (cleanMakeModel.isNotBlank()) {
                            "${driver.displayName.take(12)} • ${cleanMakeModel.take(16)}"
                        } else {
                            driver.displayName.take(16)
                        }
                        val textW = labelPaint.measureText(tag)
                        val pillW = (textW + 16f * densityPx).coerceAtLeast(48f * densityPx)
                        val pillH = 20f * densityPx
                        val pillCenterY = pos.y - 21f * densityPx
                        val tl = Offset(pos.x - pillW / 2f, pillCenterY - pillH / 2f)
                        drawRoundRect(
                            color = AsphaltBlack.copy(alpha = 0.92f),
                            topLeft = tl,
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(9f * densityPx, 9f * densityPx)
                        )
                        drawRoundRect(
                            color = carColor,
                            topLeft = tl,
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(9f * densityPx, 9f * densityPx),
                            style = Stroke(width = 1.4f * densityPx)
                        )
                        labelPaint.color = Color.White.toArgb()
                        val baselineY = pillCenterY - (labelPaint.descent() + labelPaint.ascent()) / 2f
                        drawContext.canvas.nativeCanvas.drawText(tag, pos.x, baselineY, labelPaint)
                    }
                    hitTargets += MarkerHitTarget(
                        x = pos.x,
                        y = pos.y,
                        radiusPx = hitRadius * 1.15f,
                        priority = 5,
                        onHit = { onDriverClick(driver) }
                    )
                }

                // H. Long-Press Destination Pin (exact-centered!)
                destinationPin?.let { pin ->
                    val destPos = latLngToScreen(pin.lat, pin.lng)
                    if (isPointNearViewport(destPos, widthPxF, heightPxF, cullMarginPx)) {
                        drawDestinationMarker(destPos, densityPx)
                    }
                }

                // I. My Live GPS Beacon / Waze Navigation Arrow (EXACTLY centered at smoothMyLat/Lng!)
                val myPos = latLngToScreen(smoothMyLat, smoothMyLng)
                if (isPointNearViewport(myPos, widthPxF, heightPxF, cullMarginPx)) {
                    drawCircle(color = AcidLime.copy(alpha = 0.22f), radius = 22f * densityPx, center = myPos)
                    if (isDriveMode || mySpeedMps >= 1.5) {
                        rotate(degrees = smoothHeading.toFloat(), pivot = myPos) {
                            drawNavigationChevron(
                                center = myPos,
                                radius = 14.5f * densityPx,
                                fill = AcidLime,
                                stroke = AsphaltBlack
                            )
                        }
                    } else {
                        drawCircle(color = AsphaltBlack, radius = 10f * densityPx, center = myPos)
                        drawCircle(color = AcidLime, radius = 7.5f * densityPx, center = myPos)
                        drawCircle(color = Color.White, radius = 2.5f * densityPx, center = myPos)
                    }
                }
            }
        }

        // Subtle Waze-style dark night horizon fade at the top edge in 3D Drive Mode
        if (isDriveMode || tiltDeg > 1f) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                AsphaltBlack.copy(alpha = 0.88f),
                                AsphaltBlack.copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // Compact Attribution Pill (non-rotated)
        Surface(
            color = AsphaltBlack.copy(alpha = 0.68f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        ) {
            Text(
                text = "© OpenStreetMap • KTVIS • eismoinfo.lt • OSRM",
                fontSize = 9.5.sp,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

private fun isPointNearViewport(pt: Offset, width: Float, height: Float, margin: Float): Boolean =
    pt.x in -margin..(width + margin) && pt.y in -margin..(height + margin)

private fun DrawScope.drawNavigationChevron(
    center: Offset,
    radius: Float,
    fill: Color,
    stroke: Color
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.78f, center.y + radius * 0.82f)
        lineTo(center.x, center.y + radius * 0.36f)
        lineTo(center.x - radius * 0.78f, center.y + radius * 0.82f)
        close()
    }
    drawPath(path = path, color = fill)
    drawPath(path = path, color = stroke, style = Stroke(width = radius * 0.2f, join = StrokeJoin.Round))
}

private fun DrawScope.drawDestinationMarker(center: Offset, densityPx: Float) {
    drawCircle(color = RadarCrimson.copy(alpha = 0.25f), radius = 20f * densityPx, center = center)
    drawCircle(color = AsphaltBlack, radius = 12f * densityPx, center = center)
    drawCircle(color = RadarCrimson, radius = 9.5f * densityPx, center = center)
    drawCircle(color = Color.White, radius = 4f * densityPx, center = center)
}

private fun DrawScope.drawLabelPill(
    anchor: Offset,
    text: String,
    accentColor: Color,
    labelPaint: android.graphics.Paint,
    densityPx: Float
) {
    val textW = labelPaint.measureText(text)
    val pillW = (textW + 16f * densityPx).coerceAtLeast(48f * densityPx)
    val pillH = 20f * densityPx
    val tl = Offset(anchor.x - pillW / 2f, anchor.y - pillH / 2f)
    drawRoundRect(
        color = AsphaltBlack.copy(alpha = 0.92f),
        topLeft = tl,
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx)
    )
    drawRoundRect(
        color = accentColor,
        topLeft = tl,
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(10f * densityPx, 10f * densityPx),
        style = Stroke(width = 1.5f * densityPx)
    )
    labelPaint.color = accentColor.toArgb()
    val baselineY = anchor.y - (labelPaint.descent() + labelPaint.ascent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(text, anchor.x, baselineY, labelPaint)
}

private fun DrawScope.drawSectorDirectionArrows(
    screenPts: List<Offset>,
    bidirectional: Boolean,
    color: Color,
    densityPx: Float
) {
    if (screenPts.size < 2) return
    val arrowSize = 6.5f * densityPx
    val minSpacing = 62f * densityPx
    var accum = minSpacing * 0.55f

    for (i in 0 until screenPts.lastIndex) {
        val a = screenPts[i]
        val b = screenPts[i + 1]
        val dx = b.x - a.x
        val dy = b.y - a.y
        val segLen = hypot(dx, dy)
        if (segLen < 1f) continue

        var distAlong = accum
        while (distAlong < segLen) {
            val t = distAlong / segLen
            val px = a.x + dx * t
            val py = a.y + dy * t
            val angleRad = atan2(dy, dx)

            drawArrowChevron(px, py, angleRad, arrowSize, color, densityPx)
            if (bidirectional) {
                drawArrowChevron(px, py, angleRad + PI.toFloat(), arrowSize * 0.88f, NitroCyan, densityPx)
            }
            distAlong += minSpacing
        }
        accum = (distAlong - segLen).coerceAtLeast(0f)
    }
}

private fun DrawScope.drawArrowChevron(
    x: Float,
    y: Float,
    angleRad: Float,
    size: Float,
    color: Color,
    densityPx: Float
) {
    val backAngle1 = angleRad + Math.toRadians(145.0).toFloat()
    val backAngle2 = angleRad - Math.toRadians(145.0).toFloat()
    val p1 = Offset(x + cos(backAngle1) * size, y + sin(backAngle1) * size)
    val p2 = Offset(x + cos(backAngle2) * size, y + sin(backAngle2) * size)
    val tip = Offset(x, y)
    val path = Path().apply {
        moveTo(p1.x, p1.y)
        lineTo(tip.x, tip.y)
        lineTo(p2.x, p2.y)
    }
    drawPath(
        path = path,
        color = AsphaltBlack,
        style = Stroke(width = 3.8f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = 2.1f * densityPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun buildAlertClusters(
    alerts: List<RoadAlert>,
    widthPxF: Float,
    heightPxF: Float,
    marginPx: Float,
    cellPx: Float,
    enableCluster: Boolean,
    project: (Double, Double) -> Offset
): List<AlertCluster> {
    if (alerts.isEmpty()) return emptyList()
    if (!enableCluster) {
        val result = ArrayList<AlertCluster>()
        for (a in alerts) {
            val pt = project(a.latitude, a.longitude)
            if (isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) {
                result += AlertCluster(pt.x, pt.y, a.latitude, a.longitude, listOf(a))
            }
        }
        return result
    }
    val buckets = HashMap<String, MutableList<Pair<RoadAlert, Offset>>>()
    for (a in alerts) {
        val pt = project(a.latitude, a.longitude)
        if (!isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) continue
        val gx = floor(pt.x / cellPx).toLong()
        val gy = floor(pt.y / cellPx).toLong()
        val kindTag = a.wazeCategory?.name ?: "STD_${a.typeEnum().name}"
        val key = "${kindTag}_${gx}_${gy}"
        buckets.getOrPut(key) { ArrayList(4) }.add(a to pt)
    }
    return buckets.values.map { list ->
        var sx = 0f
        var sy = 0f
        var sLat = 0.0
        var sLng = 0.0
        for ((item, pt) in list) {
            sx += pt.x
            sy += pt.y
            sLat += item.latitude
            sLng += item.longitude
        }
        val n = list.size
        AlertCluster(
            x = sx / n,
            y = sy / n,
            lat = sLat / n,
            lng = sLng / n,
            items = list.map { it.first }
        )
    }
}

private fun buildPoiClusters(
    pois: List<AutomotivePoi>,
    widthPxF: Float,
    heightPxF: Float,
    marginPx: Float,
    cellPx: Float,
    enableCluster: Boolean,
    project: (Double, Double) -> Offset
): List<PoiCluster> {
    if (pois.isEmpty()) return emptyList()
    if (!enableCluster) {
        val result = ArrayList<PoiCluster>()
        for (p in pois) {
            val pt = project(p.latitude, p.longitude)
            if (isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) {
                result += PoiCluster(pt.x, pt.y, p.latitude, p.longitude, listOf(p))
            }
        }
        return result
    }
    val buckets = HashMap<Long, MutableList<Pair<AutomotivePoi, Offset>>>()
    for (p in pois) {
        val pt = project(p.latitude, p.longitude)
        if (!isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) continue
        val gx = floor(pt.x / cellPx).toLong()
        val gy = floor(pt.y / cellPx).toLong()
        val key = (gx shl 32) xor (gy and 0xFFFFFFFFL)
        buckets.getOrPut(key) { ArrayList(4) }.add(p to pt)
    }
    return buckets.values.map { list ->
        var sx = 0f
        var sy = 0f
        var sLat = 0.0
        var sLng = 0.0
        for ((item, pt) in list) {
            sx += pt.x
            sy += pt.y
            sLat += item.latitude
            sLng += item.longitude
        }
        val n = list.size
        PoiCluster(
            x = sx / n,
            y = sy / n,
            lat = sLat / n,
            lng = sLng / n,
            items = list.map { it.first }
        )
    }
}

private fun buildEismoinfoClusters(
    items: List<EismoinfoItem>,
    widthPxF: Float,
    heightPxF: Float,
    marginPx: Float,
    cellPx: Float,
    enableCluster: Boolean,
    project: (Double, Double) -> Offset
): List<EismoinfoCluster> {
    if (items.isEmpty()) return emptyList()
    if (!enableCluster) {
        val result = ArrayList<EismoinfoCluster>()
        for (item in items) {
            val pt = project(item.latitude, item.longitude)
            if (isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) {
                result += EismoinfoCluster(pt.x, pt.y, item.latitude, item.longitude, listOf(item))
            }
        }
        return result
    }
    val buckets = HashMap<Long, MutableList<Pair<EismoinfoItem, Offset>>>()
    for (item in items) {
        val pt = project(item.latitude, item.longitude)
        if (!isPointNearViewport(pt, widthPxF, heightPxF, marginPx)) continue
        val gx = floor(pt.x / cellPx).toLong()
        val gy = floor(pt.y / cellPx).toLong()
        val key = (gx shl 32) xor (gy and 0xFFFFFFFFL)
        buckets.getOrPut(key) { ArrayList(4) }.add(item to pt)
    }
    return buckets.values.map { list ->
        var sx = 0f
        var sy = 0f
        var sLat = 0.0
        var sLng = 0.0
        for ((item, pt) in list) {
            sx += pt.x
            sy += pt.y
            sLat += item.latitude
            sLng += item.longitude
        }
        val n = list.size
        EismoinfoCluster(
            x = sx / n,
            y = sy / n,
            lat = sLat / n,
            lng = sLng / n,
            items = list.map { it.first }
        )
    }
}

/**
 * Reusable interactive OpenStreetMap location picker for creating Meets/Spots at any chosen map point.
 */
@Composable
fun OsmLocationPickerMap(
    centerLat: Double,
    centerLng: Double,
    zoom: Float,
    myLat: Double,
    myLng: Double,
    onCameraChange: (lat: Double, lng: Double, zoom: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.clipToBounds()) {
        OpenStreetMapView(
            centerLat = centerLat,
            centerLng = centerLng,
            zoom = zoom,
            myLat = myLat,
            myLng = myLng,
            currentUserId = "",
            locations = emptyList(),
            alerts = emptyList(),
            sectors = emptyList(),
            meets = emptyList(),
            showMeets = false,
            recordingRoutePoints = emptyList(),
            onCameraChange = onCameraChange,
            onAlertClick = {},
            onSectorClick = {},
            onDriverClick = {},
            onMeetClick = {},
            modifier = Modifier.fillMaxSize()
        )

        // Centered NitroCyan Meet Pin Crosshair (exact tip on center)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-22).dp)
        ) {
            Surface(
                color = NitroCyan,
                shape = CircleShape,
                modifier = Modifier
                    .size(44.dp)
                    .border(2.5.dp, AsphaltBlack, CircleShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = "Pasirinkta vieta",
                        tint = AsphaltBlack,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(AcidLime)
                    .border(1.5.dp, AsphaltBlack, CircleShape)
            )
        }
    }
}

private fun DrawScope.drawVectorIconCentered(
    painter: VectorPainter,
    center: Offset,
    iconSizePx: Float,
    tint: Color
) {
    val half = iconSizePx * 0.5f
    translate(left = center.x - half, top = center.y - half) {
        with(painter) {
            draw(
                size = Size(iconSizePx, iconSizePx),
                alpha = 1f,
                colorFilter = ColorFilter.tint(tint)
            )
        }
    }
}

fun wazeAccentColor(category: WazeAlertCategory): Color = when (category) {
    WazeAlertCategory.POLICE -> Color(0xFF38BDF8)
    WazeAlertCategory.HAZARD -> Color(0xFFFFAB00)
    WazeAlertCategory.ACCIDENT -> Color(0xFFFF5252)
    WazeAlertCategory.JAM -> Color(0xFFFF7043)
    WazeAlertCategory.ROAD_WORKS -> Color(0xFFFF9100)
}

fun wazeIcon(category: WazeAlertCategory): ImageVector = when (category) {
    WazeAlertCategory.POLICE -> Icons.Filled.LocalPolice
    WazeAlertCategory.HAZARD -> Icons.Filled.Warning
    WazeAlertCategory.ACCIDENT -> Icons.Filled.Warning
    WazeAlertCategory.JAM -> Icons.Filled.Traffic
    WazeAlertCategory.ROAD_WORKS -> Icons.Filled.Construction
}

fun alertAccentColor(type: AlertType): Color = when (type) {
    AlertType.SPEED_CAMERA -> AmberFlash
    AlertType.POLICE -> Color(0xFF448AFF)
    AlertType.TRAFFIC_LIGHT -> Color(0xFFFF6D00)
    AlertType.HAZARD -> RadarCrimson
    AlertType.CHECKPOINT -> Color(0xFFD500F9)
}

fun alertItemAccentColor(alert: RoadAlert): Color =
    alert.wazeCategory?.let { wazeAccentColor(it) } ?: alertAccentColor(alert.typeEnum())

fun alertGlyph(type: AlertType): String = when (type) {
    AlertType.SPEED_CAMERA -> "R"
    AlertType.POLICE -> "P"
    AlertType.TRAFFIC_LIGHT -> "Š"
    AlertType.HAZARD -> "!"
    AlertType.CHECKPOINT -> "K"
}

fun alertIcon(type: AlertType): ImageVector = when (type) {
    AlertType.SPEED_CAMERA -> Icons.Filled.CameraAlt
    AlertType.POLICE -> Icons.Filled.LocalPolice
    AlertType.TRAFFIC_LIGHT -> Icons.Filled.Traffic
    AlertType.HAZARD -> Icons.Filled.Warning
    AlertType.CHECKPOINT -> Icons.Filled.Security
}

fun alertItemIcon(alert: RoadAlert): ImageVector =
    alert.wazeCategory?.let { wazeIcon(it) } ?: alertIcon(alert.typeEnum())

fun poiAccentColor(type: AutomotivePoiType): Color = when (type) {
    AutomotivePoiType.CAR_WASH_SELF -> Color(0xFF29B6F6)
    AutomotivePoiType.CAR_WASH_AUTO -> Color(0xFF7C4DFF)
    AutomotivePoiType.FUEL -> Color(0xFF00E676)
    AutomotivePoiType.PARKING_REST -> Color(0xFF90A4AE)
}

fun poiGlyph(type: AutomotivePoiType): String = when (type) {
    AutomotivePoiType.CAR_WASH_SELF -> "S"
    AutomotivePoiType.CAR_WASH_AUTO -> "A"
    AutomotivePoiType.FUEL -> "D"
    AutomotivePoiType.PARKING_REST -> "P"
}

fun poiIcon(type: AutomotivePoiType): ImageVector = when (type) {
    AutomotivePoiType.CAR_WASH_SELF -> Icons.Filled.LocalCarWash
    AutomotivePoiType.CAR_WASH_AUTO -> Icons.Filled.LocalCarWash
    AutomotivePoiType.FUEL -> Icons.Filled.LocalGasStation
    AutomotivePoiType.PARKING_REST -> Icons.Filled.LocalParking
}

fun eismoinfoAccentColor(category: EismoinfoCategory): Color = when (category) {
    EismoinfoCategory.ROAD_WORKS -> Color(0xFFFF6D00)
    EismoinfoCategory.WEATHER_STATIONS -> Color(0xFF00E5FF)
    EismoinfoCategory.ROAD_CAMERAS -> Color(0xFFB388FF)
    EismoinfoCategory.DRIVING_CONDITIONS -> Color(0xFF40C4FF)
    EismoinfoCategory.TRAFFIC_INTENSITY -> Color(0xFF69F0AE)
}

fun eismoinfoItemAccentColor(item: EismoinfoItem): Color {
    if (item.category == EismoinfoCategory.WEATHER_STATIONS && item.roadTempC != null && item.roadTempC <= 0.5) {
        return Color(0xFF80D8FF)
    }
    return eismoinfoAccentColor(item.category)
}

fun eismoinfoGlyph(item: EismoinfoItem): String = when (item.category) {
    EismoinfoCategory.ROAD_WORKS -> item.speedLimitKmh?.toString() ?: "D"
    EismoinfoCategory.WEATHER_STATIONS -> item.airTempC?.let {
        val rounded = it.roundToInt()
        if (rounded > 0) "+${rounded}°" else "${rounded}°"
    } ?: "O"
    EismoinfoCategory.ROAD_CAMERAS -> "K"
    EismoinfoCategory.DRIVING_CONDITIONS -> "!"
    EismoinfoCategory.TRAFFIC_INTENSITY -> item.avgTrafficSpeedKmh?.toString() ?: "S"
}

fun eismoinfoIcon(category: EismoinfoCategory): ImageVector = when (category) {
    EismoinfoCategory.ROAD_WORKS -> Icons.Filled.Construction
    EismoinfoCategory.WEATHER_STATIONS -> Icons.Filled.Thermostat
    EismoinfoCategory.ROAD_CAMERAS -> Icons.Filled.Videocam
    EismoinfoCategory.DRIVING_CONDITIONS -> Icons.Filled.AcUnit
    EismoinfoCategory.TRAFFIC_INTENSITY -> Icons.Filled.Timeline
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex.trim()))
    } catch (_: Exception) {
        fallback
    }
}
