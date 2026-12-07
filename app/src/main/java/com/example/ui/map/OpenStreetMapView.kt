package com.example.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalPolice
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.AlertType
import com.example.data.CarMeet
import com.example.data.DriverLocation
import com.example.data.RoadAlert
import com.example.data.SpeedSector
import com.example.telemetry.SectorSpeedEngine
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import okhttp3.OkHttpClient
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.tan

private const val TILE_PX = 256.0
private const val OSM_USER_AGENT = "TrasaMotorsportApp/1.0 (Android; OpenStreetMap)"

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

/**
 * Keyless interactive dark-styled OpenStreetMap view for Trasa.
 * Strictly clipped to bounds so tiles never bleed over bottom/side navigation chrome in any orientation.
 */
@Composable
fun OpenStreetMapView(
    centerLat: Double,
    centerLng: Double,
    zoom: Float,
    myLat: Double,
    myLng: Double,
    currentUserId: String,
    locations: List<DriverLocation>,
    alerts: List<RoadAlert>,
    sectors: List<SpeedSector>,
    meets: List<CarMeet>,
    showMeets: Boolean,
    recordingRoutePoints: List<Pair<Double, Double>>,
    onCameraChange: (lat: Double, lng: Double, zoom: Float) -> Unit,
    onAlertClick: (RoadAlert) -> Unit,
    onSectorClick: (SpeedSector) -> Unit,
    onDriverClick: (DriverLocation) -> Unit,
    onMeetClick: (CarMeet) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val imageLoader = rememberOsmImageLoader()

    val latestLat by rememberUpdatedState(centerLat)
    val latestLng by rememberUpdatedState(centerLng)
    val latestZoom by rememberUpdatedState(zoom)
    val latestOnCameraChange by rememberUpdatedState(onCameraChange)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0B0E17))
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    val curZoom = latestZoom
                    val newZoom = (curZoom + (ln(zoomChange.coerceIn(0.5f, 2f)) / ln(2.0)).toFloat())
                        .coerceIn(5f, 18.5f)
                    val (wx, wy) = WebMercator.latLngToWorldPx(latestLat, latestLng, curZoom)
                    val scaleRatio = 2.0.pow((newZoom - curZoom).toDouble())
                    val newWx = (wx - pan.x) * scaleRatio
                    val newWy = (wy - pan.y) * scaleRatio
                    val (newLat, newLng) = WebMercator.worldPxToLatLng(newWx, newWy, newZoom)
                    latestOnCameraChange(newLat, newLng, newZoom)
                }
            }
            .testTag("osm_map_canvas")
    ) {
        val widthPx = with(density) { maxWidth.toPx().toDouble() }
        val heightPx = with(density) { maxHeight.toPx().toDouble() }
        val widthPxF = widthPx.toFloat()
        val heightPxF = heightPx.toFloat()

        val (centerWx, centerWy) = WebMercator.latLngToWorldPx(centerLat, centerLng, zoom)
        val topLeftWx = centerWx - widthPx / 2.0
        val topLeftWy = centerWy - heightPx / 2.0

        val tileZoom = floor(zoom).toInt().coerceIn(5, 18)
        val tileScale = 2.0.pow((zoom - tileZoom).toDouble())
        val renderedTilePx = (TILE_PX * tileScale).toFloat()
        val renderedTileDp = with(density) { (renderedTilePx + 1f).toDp() }
        val maxTileIndex = (1 shl tileZoom)

        val minTx = floor(topLeftWx / renderedTilePx).toInt() - 1
        val maxTx = ceil((topLeftWx + widthPx) / renderedTilePx).toInt() + 1
        val minTy = floor(topLeftWy / renderedTilePx).toInt().coerceAtLeast(0)
        val maxTy = ceil((topLeftWy + heightPx) / renderedTilePx).toInt().coerceAtMost(maxTileIndex - 1)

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

        // 1. Standard OpenStreetMap Tiles styled Dark Night Motorsport (No API key!)
        for (tx in minTx..maxTx) {
            val wrappedTx = ((tx % maxTileIndex) + maxTileIndex) % maxTileIndex
            for (ty in minTy..maxTy) {
                val screenX = (tx * renderedTilePx - topLeftWx).roundToInt()
                val screenY = (ty * renderedTilePx - topLeftWy).roundToInt()
                val tileUrl = "https://tile.openstreetmap.org/$tileZoom/$wrappedTx/$ty.png"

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

        fun latLngToScreen(lat: Double, lng: Double): Offset {
            val (wx, wy) = WebMercator.latLngToWorldPx(lat, lng, zoom)
            return Offset((wx - topLeftWx).toFloat(), (wy - topLeftWy).toFloat())
        }

        // 2. Curved Speed Sector Polylines & Live GPS Recording Trail
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sectorDash = PathEffect.dashPathEffect(floatArrayOf(20f, 12f), 0f)

            sectors.forEach { sector ->
                val route = sector.decodedRoutePoints()
                if (route.size >= 2) {
                    val screenPts = route.map { latLngToScreen(it.first, it.second) }
                    val path = Path().apply {
                        moveTo(screenPts.first().x, screenPts.first().y)
                        for (idx in 1 until screenPts.size) {
                            lineTo(screenPts[idx].x, screenPts[idx].y)
                        }
                    }
                    val lineColor = if (sector.isOfficialKtvis) Color(0xFFFFB300) else AmberFlash
                    drawPath(
                        path = path,
                        color = lineColor.copy(alpha = 0.28f),
                        style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = path,
                        color = lineColor,
                        style = Stroke(
                            width = 6f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = sectorDash
                        )
                    )
                    val start = screenPts.first()
                    val end = screenPts.last()
                    drawCircle(color = SectorSafeGreen, radius = 11f, center = start)
                    drawCircle(color = AsphaltBlack, radius = 4f, center = start)
                    drawCircle(color = RadarCrimson, radius = 11f, center = end)
                    drawCircle(color = AsphaltBlack, radius = 4f, center = end)
                }
            }

            // Live curved GPS breadcrumb trail while recording a new Speed Sector
            if (recordingRoutePoints.isNotEmpty()) {
                val livePts = recordingRoutePoints.map { latLngToScreen(it.first, it.second) } +
                    latLngToScreen(myLat, myLng)
                if (livePts.size >= 2) {
                    val livePath = Path().apply {
                        moveTo(livePts.first().x, livePts.first().y)
                        for (idx in 1 until livePts.size) {
                            lineTo(livePts[idx].x, livePts[idx].y)
                        }
                    }
                    drawPath(
                        path = livePath,
                        color = AcidLime.copy(alpha = 0.30f),
                        style = Stroke(width = 18f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = livePath,
                        color = AcidLime,
                        style = Stroke(
                            width = 6f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = sectorDash
                        )
                    )
                }
                val start = livePts.first()
                drawCircle(color = AcidLime.copy(alpha = 0.28f), radius = 26f, center = start)
                drawCircle(color = AcidLime, radius = 12f, center = start)
                drawCircle(color = AsphaltBlack, radius = 5f, center = start)

                // Subtle waypoint dots along recorded turns
                livePts.drop(1).dropLast(1).forEach { pt ->
                    drawCircle(color = AcidLime, radius = 5f, center = pt)
                }
            }
        }

        // 3. Speed Sector Clickable Midpoint Pills (placed on true curve midpoint)
        sectors.forEach { sector ->
            val (midLat, midLng) = SectorSpeedEngine.interpolateAlongPolyline(sector.decodedRoutePoints(), 0.5f)
            val pos = latLngToScreen(midLat, midLng)
            if (pos.x in -100f..(widthPxF + 100f) && pos.y in -100f..(heightPxF + 100f)) {
                Surface(
                    color = AsphaltBlack.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .offset { IntOffset(pos.x.roundToInt() - 48, pos.y.roundToInt() - 18) }
                        .border(1.5.dp, AmberFlash, RoundedCornerShape(12.dp))
                        .clickable { onSectorClick(sector) }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Filled.Speed, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (sector.isOfficialKtvis) "KTVIS ${sector.speedLimitKmh}" else "VID ${sector.speedLimitKmh}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = AmberFlash
                        )
                    }
                }
            }
        }

        // 4. Community Road Alert Pins
        alerts.forEach { alert ->
            val pos = latLngToScreen(alert.latitude, alert.longitude)
            if (pos.x in -80f..(widthPxF + 80f) && pos.y in -80f..(heightPxF + 80f)) {
                val type = alert.typeEnum()
                val accent = alertAccentColor(type)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset { IntOffset(pos.x.roundToInt() - 22, pos.y.roundToInt() - 22) }
                        .clickable { onAlertClick(alert) }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(AsphaltBlack.copy(alpha = 0.94f))
                            .border(2.dp, accent, CircleShape)
                    ) {
                        Icon(
                            imageVector = alertIcon(type),
                            contentDescription = type.labelLt,
                            tint = accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // 5. Meets / Spots Pins
        if (showMeets) {
            meets.forEach { meet ->
                val pos = latLngToScreen(meet.latitude, meet.longitude)
                if (pos.x in -100f..(widthPxF + 100f) && pos.y in -100f..(heightPxF + 100f)) {
                    Surface(
                        color = AsphaltBlack.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .offset { IntOffset(pos.x.roundToInt() - 56, pos.y.roundToInt() - 20) }
                            .border(1.5.dp, NitroCyan, RoundedCornerShape(14.dp))
                            .clickable { onMeetClick(meet) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Icon(Icons.Filled.Flag, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = meet.spotName.take(12),
                                style = MaterialTheme.typography.labelSmall,
                                color = NitroCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 6. Friends' Live Car Pins (privacy-scoped)
        locations.filter { it.userId != currentUserId && it.sharingActive }.forEach { driver ->
            val pos = latLngToScreen(driver.latitude, driver.longitude)
            if (pos.x in -120f..(widthPxF + 120f) && pos.y in -120f..(heightPxF + 120f)) {
                val carColor = parseHexColor(driver.carColorHex, NitroCyan)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset { IntOffset(pos.x.roundToInt() - 48, pos.y.roundToInt() - 36) }
                        .clickable { onDriverClick(driver) }
                ) {
                    Surface(
                        color = AsphaltBlack.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.border(1.5.dp, carColor, RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                Icons.Filled.DirectionsCar,
                                contentDescription = driver.displayName,
                                tint = carColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = driver.displayName.take(10),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.padding(top = 2.dp))
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(carColor)
                            .border(2.dp, AsphaltBlack, CircleShape)
                    )
                }
            }
        }

        // 7. My Live GPS Beacon
        val myPos = latLngToScreen(myLat, myLng)
        if (myPos.x in -40f..(widthPxF + 40f) && myPos.y in -40f..(heightPxF + 40f)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .offset { IntOffset(myPos.x.roundToInt() - 18, myPos.y.roundToInt() - 18) }
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(AcidLime.copy(alpha = 0.24f))
            ) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(AcidLime)
                        .border(2.5.dp, AsphaltBlack, CircleShape)
                )
            }
        }

        // 8. Compact OpenStreetMap Attribution
        Surface(
            color = AsphaltBlack.copy(alpha = 0.65f),
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 4.dp)
        ) {
            Text(
                text = "© OpenStreetMap • KTVIS",
                fontSize = 10.sp,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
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

        // Centered NitroCyan Meet Pin Crosshair
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = (-18).dp)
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

fun alertAccentColor(type: AlertType): Color = when (type) {
    AlertType.SPEED_CAMERA -> AmberFlash
    AlertType.POLICE -> Color(0xFF448AFF)
    AlertType.TRAFFIC_LIGHT -> Color(0xFFFF6D00)
    AlertType.HAZARD -> RadarCrimson
    AlertType.CHECKPOINT -> Color(0xFFD500F9)
}

fun alertIcon(type: AlertType): ImageVector = when (type) {
    AlertType.SPEED_CAMERA -> Icons.Filled.CameraAlt
    AlertType.POLICE -> Icons.Filled.LocalPolice
    AlertType.TRAFFIC_LIGHT -> Icons.Filled.Traffic
    AlertType.HAZARD -> Icons.Filled.Warning
    AlertType.CHECKPOINT -> Icons.Filled.Security
}

fun parseHexColor(hex: String, fallback: Color): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex.trim()))
    } catch (_: Exception) {
        fallback
    }
}
