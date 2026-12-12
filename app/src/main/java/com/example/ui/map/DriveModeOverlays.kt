package com.example.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.data.AddressSearchResult
import com.example.data.AutomotivePoi
import com.example.data.AutomotivePoiType
import com.example.data.DestinationPin
import com.example.data.EismoinfoCategory
import com.example.data.EismoinfoItem
import com.example.data.NavigationRoute
import com.example.data.RoadAlert
import com.example.data.RouteStep
import com.example.data.UpcomingRoadAlert
import com.example.data.WazeAlertCategory
import com.example.telemetry.SectorSpeedEngine
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Waze-style top turn-by-turn navigation banner shown during active OSRM road guidance.
 */
@Composable
fun TurnByTurnNavigationBanner(
    route: NavigationRoute,
    currentStep: RouteStep?,
    distanceToNextStepMeters: Double,
    remainingMeters: Double,
    remainingSeconds: Double,
    isRerouting: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.5.dp,
                if (isRerouting) AmberFlash else NitroCyan,
                RoundedCornerShape(20.dp)
            )
            .testTag("turn_by_turn_nav_banner")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (isRerouting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AmberFlash.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("rerouting_indicator_pill")
                ) {
                    CircularProgressIndicator(
                        color = AmberFlash,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Perskaičiuojamas maršrutas...",
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberFlash,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(NitroCyan.copy(alpha = 0.18f))
                        .border(1.dp, NitroCyan, RoundedCornerShape(14.dp))
                ) {
                    Icon(
                        imageVector = maneuverIcon(currentStep?.maneuverType.orEmpty(), currentStep?.modifier.orEmpty()),
                        contentDescription = "Kitas manevras",
                        tint = AcidLime,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = formatNavDistance(distanceToNextStepMeters),
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        color = AcidLime
                    )
                    Text(
                        text = currentStep?.instructionLt ?: "Važiuokite link ${route.destinationLabel}",
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(CarbonElevated)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = route.destinationLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${formatNavDuration(remainingSeconds)} • ${formatNavDistance(remainingMeters)}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = NitroCyan
                )
            }
        }
    }
}

/**
 * Waze-style upcoming road alert HUD banner styled consistently with ActiveSectorHudCard.
 * Automatically appears ahead of an alert and dismisses shortly after the driver passes it.
 */
@Composable
fun UpcomingRoadAlertHudCard(
    upcoming: UpcomingRoadAlert,
    onConfirm: (RoadAlert) -> Unit,
    onDismissVote: (RoadAlert) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alert = upcoming.alert
    val type = alert.typeEnum()
    val accent = alertItemAccentColor(alert)
    val labelTitle = alert.wazeCategory?.labelLt ?: type.labelLt
    val passed = upcoming.passedAtMs > 0L

    Surface(
        color = CarbonSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, accent, RoundedCornerShape(20.dp))
            .testTag("upcoming_road_alert_hud")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f))
                        .border(1.5.dp, accent, CircleShape)
                ) {
                    Icon(
                        imageVector = alertItemIcon(alert),
                        contentDescription = labelTitle,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (passed) "${labelTitle.uppercase()} • PRAVAŽIUOTA" else "${labelTitle.uppercase()} PRIEKYJE",
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (passed) "Pravažiuota" else "Už ${formatNavDistance(upcoming.distanceMeters)}",
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = TextPrimary
                        )
                    }
                    val subtitle = when {
                        alert.note.isNotBlank() -> alert.note
                        alert.isOfficialKtvis -> "Oficialus KTVIS matuoklis"
                        alert.isWazeLive -> "Gyvas Waze vartotojų pranešimas"
                        else -> "Pranešė ${alert.reporterName}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_upcoming_alert_hud")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Slėpti įspėjimą", tint = TextSecondary)
                }
            }

            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { upcoming.progressFraction },
                color = accent,
                trackColor = CarbonElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            if (!alert.isOfficialKtvis && !alert.isWazeLive) {
                Spacer(Modifier.height(9.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Button(
                        onClick = { onConfirm(alert) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SectorSafeGreen.copy(alpha = 0.2f),
                            contentColor = SectorSafeGreen
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("hud_alert_confirm_button")
                    ) {
                        Icon(Icons.Filled.ThumbUp, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Dar stovi", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { onDismissVote(alert) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .testTag("hud_alert_dismiss_button")
                    ) {
                        Icon(Icons.Filled.ThumbDown, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Nebėra", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

/**
 * Top floating navigation address search bar (visible in Browse/Idle mode when not driving).
 */
@Composable
fun TopAddressSearchBar(
    query: String,
    suggestions: List<AddressSearchResult>,
    isSearching: Boolean,
    myLat: Double,
    myLng: Double,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onSelectSuggestion: (AddressSearchResult) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            color = CarbonSurface.copy(alpha = 0.95f),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    1.2.dp,
                    if (query.isNotBlank()) AcidLime.copy(alpha = 0.75f) else ChromeOutline,
                    RoundedCornerShape(18.dp)
                )
                .testTag("top_address_search_bar")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 11.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Ieškoti adreso",
                    tint = AcidLime,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Kur važiuojame? Įvesk adresą…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(AcidLime),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("address_search_input")
                    )
                }
                if (isSearching) {
                    CircularProgressIndicator(
                        color = NitroCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Išvalyti paiešką",
                        tint = TextSecondary,
                        modifier = Modifier
                            .size(22.dp)
                            .clickable(onClick = onClear)
                            .testTag("clear_address_search_button")
                    )
                }
            }
        }

        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                color = CarbonSurface.copy(alpha = 0.98f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChromeOutline, RoundedCornerShape(16.dp))
                    .testTag("address_suggestions_dropdown")
            ) {
                Column {
                    suggestions.forEachIndexed { idx, item ->
                        val distM = SectorSpeedEngine.haversineMeters(myLat, myLng, item.lat, item.lng)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSuggestion(item) }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                                .testTag("address_suggestion_$idx")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = NitroCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.shortTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (item.subtitle.isNotBlank()) {
                                    Text(
                                        text = item.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formatNavDistance(distM),
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 11.sp,
                                color = AcidLime,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (idx < suggestions.lastIndex) {
                            HorizontalDivider(color = ChromeOutline.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Unified Map Layers & Locations Filter Bottom Sheet Content (KTVIS, Waze, eismoinfo.lt, Car Washes, Fuel, Parking, Meets).
 */
@Composable
fun MapFiltersSheetContent(
    ktvisEnabled: Boolean,
    ktvisLoading: Boolean,
    enabledWazeCategories: Set<WazeAlertCategory>,
    wazeCounts: Map<WazeAlertCategory, Int>,
    wazeLoading: Boolean,
    enabledEismoinfoCategories: Set<EismoinfoCategory>,
    eismoinfoCounts: Map<EismoinfoCategory, Int>,
    eismoinfoLoading: Boolean,
    enabledPoiTypes: Set<AutomotivePoiType>,
    poisLoading: Boolean,
    showMeets: Boolean,
    meetsCount: Int,
    onToggleKtvis: () -> Unit,
    onToggleWazeCategory: (WazeAlertCategory) -> Unit,
    onRefreshWaze: () -> Unit,
    onToggleEismoinfoCategory: (EismoinfoCategory) -> Unit,
    onRefreshEismoinfo: () -> Unit,
    onTogglePoiType: (AutomotivePoiType) -> Unit,
    onToggleMeets: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "Žemėlapio filtrai",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "Pasirink, kurias vietas, Waze pranešimus, KTVIS ir eismoinfo.lt rodyti.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("close_filters_sheet")) {
                Icon(Icons.Filled.Close, contentDescription = "Uždaryti filtrus", tint = TextSecondary)
            }
        }

        Spacer(Modifier.height(14.dp))

        MapFilterToggleRow(
            title = if (ktvisLoading) "KTVIS matuokliai (kraunama...)" else "KTVIS radarai ir sektoriai",
            subtitle = "Oficialūs Via Lietuva greičio matuokliai ir sektoriai",
            icon = Icons.Filled.Speed,
            accent = AmberFlash,
            checked = ktvisEnabled,
            onToggle = onToggleKtvis,
            testTag = "filter_toggle_ktvis"
        )

        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (wazeLoading) "WAZE GYVI PRANEŠIMAI (ATNAUJINAMA...)" else "WAZE GYVI PRANEŠIMAI",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF38BDF8),
                fontWeight = FontWeight.ExtraBold
            )
            TextButton(
                onClick = onRefreshWaze,
                enabled = !wazeLoading,
                modifier = Modifier.testTag("refresh_waze_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Atnaujinti Waze", tint = AcidLime, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Atnaujinti", color = AcidLime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(4.dp))

        val wazeDescriptions = mapOf(
            WazeAlertCategory.POLICE to "Gyvi Waze vartotojų pranešimai apie policijos ekipažus",
            WazeAlertCategory.HAZARD to "Kliūtys kelyje, sustoję automobiliai, duobės ir pavojai",
            WazeAlertCategory.ACCIDENT to "Eismo įvykiai ir avarijos kelyje",
            WazeAlertCategory.JAM to "Eismo spūstys ir sulėtėjęs eismas",
            WazeAlertCategory.ROAD_WORKS to "Waze pažymėti kelio darbai ir uždarymai"
        )

        WazeAlertCategory.entries.forEachIndexed { idx, category ->
            val count = wazeCounts[category] ?: 0
            val titleWithCount = if (count > 0) "${category.labelLt} ($count)" else category.labelLt
            MapFilterToggleRow(
                title = titleWithCount,
                subtitle = wazeDescriptions[category].orEmpty(),
                icon = wazeIcon(category),
                accent = wazeAccentColor(category),
                checked = category in enabledWazeCategories,
                onToggle = { onToggleWazeCategory(category) },
                testTag = "filter_toggle_waze_${category.name.lowercase()}"
            )
            if (idx < WazeAlertCategory.entries.lastIndex) {
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = if (eismoinfoLoading) "EISMOINFO.LT (ATNAUJINAMA...)" else "EISMOINFO.LT (VIA LIETUVA)",
                style = MaterialTheme.typography.labelMedium,
                color = NitroCyan,
                fontWeight = FontWeight.ExtraBold
            )
            TextButton(
                onClick = onRefreshEismoinfo,
                enabled = !eismoinfoLoading,
                modifier = Modifier.testTag("refresh_eismoinfo_button")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Atnaujinti eismoinfo.lt", tint = AcidLime, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Atnaujinti", color = AcidLime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(4.dp))

        val eismoDescriptions = mapOf(
            EismoinfoCategory.ROAD_WORKS to "Remontai, uždarymai ir laikini greičio ribojimai",
            EismoinfoCategory.WEATHER_STATIONS to "Oro ir dangos temperatūra, vėjas, kelio būklė",
            EismoinfoCategory.ROAD_CAMERAS to "Tiesioginiai valstybinių kelių kamerų vaizdai",
            EismoinfoCategory.TRAFFIC_INTENSITY to "Vidutinis srauto greitis ir automobilių skaičius"
        )

        val visibleEismoCategories = EismoinfoCategory.entries.filter { it != EismoinfoCategory.DRIVING_CONDITIONS }
        visibleEismoCategories.forEachIndexed { idx, category ->
            val count = eismoinfoCounts[category] ?: 0
            val titleWithCount = if (count > 0) "${category.labelLt} ($count)" else category.labelLt
            MapFilterToggleRow(
                title = titleWithCount,
                subtitle = eismoDescriptions[category].orEmpty(),
                icon = eismoinfoIcon(category),
                accent = eismoinfoAccentColor(category),
                checked = category in enabledEismoinfoCategories,
                onToggle = { onToggleEismoinfoCategory(category) },
                testTag = "filter_toggle_eismo_${category.name.lowercase()}"
            )
            if (idx < visibleEismoCategories.lastIndex) {
                Spacer(Modifier.height(8.dp))
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "VIETOS IR PASLAUGOS",
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            fontWeight = FontWeight.ExtraBold
        )
        Spacer(Modifier.height(8.dp))

        MapFilterToggleRow(
            title = if (poisLoading && AutomotivePoiType.CAR_WASH_SELF in enabledPoiTypes) "Savitarnos plovyklos..." else "Savitarnos plovyklos",
            subtitle = "Savitarnos automobilių plovyklos šalia",
            icon = Icons.Filled.LocalCarWash,
            accent = Color(0xFF29B6F6),
            checked = AutomotivePoiType.CAR_WASH_SELF in enabledPoiTypes,
            onToggle = { onTogglePoiType(AutomotivePoiType.CAR_WASH_SELF) },
            testTag = "filter_toggle_wash_self"
        )
        Spacer(Modifier.height(8.dp))
        MapFilterToggleRow(
            title = "Automatinės plovyklos",
            subtitle = "Tunelinės ir automatinės plovyklos",
            icon = Icons.Filled.LocalCarWash,
            accent = Color(0xFF7C4DFF),
            checked = AutomotivePoiType.CAR_WASH_AUTO in enabledPoiTypes,
            onToggle = { onTogglePoiType(AutomotivePoiType.CAR_WASH_AUTO) },
            testTag = "filter_toggle_wash_auto"
        )
        Spacer(Modifier.height(8.dp))
        MapFilterToggleRow(
            title = "Degalinės",
            subtitle = "Degalinės ir kuro stotelės kelyje",
            icon = Icons.Filled.LocalGasStation,
            accent = Color(0xFF00E676),
            checked = AutomotivePoiType.FUEL in enabledPoiTypes,
            onToggle = { onTogglePoiType(AutomotivePoiType.FUEL) },
            testTag = "filter_toggle_fuel"
        )
        Spacer(Modifier.height(8.dp))
        MapFilterToggleRow(
            title = "Aikštelės ir poilsio vietos",
            subtitle = "Stovėjimo aikštelės bei poilsio zonos",
            icon = Icons.Filled.LocalParking,
            accent = Color(0xFF90A4AE),
            checked = AutomotivePoiType.PARKING_REST in enabledPoiTypes,
            onToggle = { onTogglePoiType(AutomotivePoiType.PARKING_REST) },
            testTag = "filter_toggle_parking"
        )
        Spacer(Modifier.height(8.dp))
        MapFilterToggleRow(
            title = "Susitikimai ir spotai ($meetsCount)",
            subtitle = "Automobilių entuziastų spotai ir renginiai",
            icon = Icons.Filled.Flag,
            accent = NitroCyan,
            checked = showMeets,
            onToggle = onToggleMeets,
            testTag = "filter_toggle_meets"
        )

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MapFilterToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    checked: Boolean,
    onToggle: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (checked) accent.copy(alpha = 0.12f) else CarbonElevated,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (checked) accent.copy(alpha = 0.7f) else ChromeOutline,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onToggle)
            .testTag(testTag)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f))
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = AsphaltBlack,
                    checkedTrackColor = accent
                )
            )
        }
    }
}

/**
 * Bottom card shown when the driver long-presses anywhere on the map to set a route destination.
 */
@Composable
fun LongPressDestinationCard(
    pin: DestinationPin,
    distanceMeters: Double,
    routeLoading: Boolean,
    onNavigateClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.97f),
        shape = RoundedCornerShape(22.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(1.5.dp, AcidLime, RoundedCornerShape(22.dp))
            .testTag("long_press_destination_card")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(RadarCrimson.copy(alpha = 0.18f))
                        .border(1.5.dp, RadarCrimson, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = RadarCrimson,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (pin.isLoadingLabel) "Ieškoma adreso..." else pin.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Atstumas tiesiai: ${formatNavDistance(distanceMeters)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("dismiss_destination_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Uždaryti", tint = TextSecondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = onNavigateClick,
                enabled = !routeLoading,
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("start_route_to_pin_button")
            ) {
                if (routeLoading) {
                    CircularProgressIndicator(
                        color = OnAcidLime,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Skaičiuojamas maršrutas...", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Važiuoti čia", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }
    }
}

/**
 * Detail bottom sheet content for an OSM Automotive POI (Car Wash, Fuel Station, Parking/Rest Area).
 */
@Composable
fun AutomotivePoiSheetContent(
    poi: AutomotivePoi,
    distanceMeters: Double,
    routeLoading: Boolean,
    onNavigateClick: () -> Unit
) {
    val accent = poiAccentColor(poi.type)
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.5.dp, accent, CircleShape)
            ) {
                Icon(poiIcon(poi.type), contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(poi.name, style = MaterialTheme.typography.headlineSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(
                    text = "${poi.type.labelLt} • ${formatNavDistance(distanceMeters)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent
                )
            }
        }

        if (poi.brand.isNotBlank() && !poi.name.contains(poi.brand, ignoreCase = true)) {
            Spacer(Modifier.height(10.dp))
            Text("Tinklas: ${poi.brand}", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        }
        if (poi.details.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(poi.details, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        if (poi.openingHours.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("Darbo laikas: ${poi.openingHours}", style = MaterialTheme.typography.bodySmall, color = NitroCyan)
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onNavigateClick,
            enabled = !routeLoading,
            colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("poi_navigate_button")
        ) {
            Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Važiuoti čia", fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Rich detail bottom sheet content for live eismoinfo.lt (Via Lietuva) road items:
 * CCTV live camera snapshots, KOS weather telemetry, road works & temporary speed limits,
 * driving conditions, and traffic intensity counters.
 */
@Composable
fun EismoinfoDetailSheetContent(
    item: EismoinfoItem,
    distanceMeters: Double,
    routeLoading: Boolean,
    onNavigateClick: () -> Unit
) {
    val context = LocalContext.current
    val accent = eismoinfoItemAccentColor(item)
    var cameraReloadNonce by remember(item.id) { mutableIntStateOf(0) }
    var useFallbackCameraUrl by remember(item.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .testTag("eismoinfo_detail_sheet")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f))
                    .border(1.5.dp, accent, CircleShape)
            ) {
                Icon(eismoinfoIcon(item.category), contentDescription = null, tint = accent, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${item.category.labelLt} • ${formatNavDistance(distanceMeters)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = accent
                )
            }
            if (item.speedLimitKmh != null) {
                Spacer(Modifier.width(8.dp))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(4.dp, RadarCrimson, CircleShape)
                ) {
                    Text(
                        text = "${item.speedLimitKmh}",
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        color = AsphaltBlack
                    )
                }
            }
        }

        // 1. Live CCTV Road Camera Snapshot
        if (item.category == EismoinfoCategory.ROAD_CAMERAS && item.imageUrl.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            val activeUrl = if (useFallbackCameraUrl && item.fallbackImageUrl.isNotBlank()) {
                item.fallbackImageUrl
            } else {
                item.imageUrl
            }
            val cacheBustedUrl = if (activeUrl.contains("?")) {
                "$activeUrl&_t=$cameraReloadNonce"
            } else {
                "$activeUrl?_t=$cameraReloadNonce"
            }

            Surface(
                color = CarbonElevated,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            ) {
                Column {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(cacheBustedUrl)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .diskCachePolicy(CachePolicy.DISABLED)
                            .crossfade(true)
                            .listener(
                                onError = { _, _ ->
                                    if (!useFallbackCameraUrl && item.fallbackImageUrl.isNotBlank()) {
                                        useFallbackCameraUrl = true
                                    }
                                }
                            )
                            .build(),
                        contentDescription = "Tiesioginis kelio kameros vaizdas",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(AsphaltBlack)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (item.updatedAtLabel.isNotBlank()) "Atnaujinta: ${item.updatedAtLabel}" else "Tiesioginis vaizdas iš eismoinfo.lt",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        TextButton(
                            onClick = { cameraReloadNonce++ },
                            modifier = Modifier.testTag("reload_eismoinfo_camera_button")
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Atnaujinti", color = AcidLime, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 2. KOS Road Weather Telemetry Grid
        if (item.airTempC != null || item.roadTempC != null || item.windSpeedMs != null) {
            Spacer(Modifier.height(14.dp))
            if (item.roadTempC != null && item.roadTempC <= 0.5) {
                Surface(
                    color = RadarCrimson.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .border(1.dp, RadarCrimson.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = RadarCrimson, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Dėmesio - galima plikledžio / slidžios dangos rizika!",
                            style = MaterialTheme.typography.labelMedium,
                            color = RadarCrimson,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item.airTempC?.let { temp ->
                    EismoinfoMetricTile(
                        label = "ORAS",
                        value = String.format(Locale.US, "%.1f°C", temp),
                        accent = NitroCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
                item.roadTempC?.let { rTemp ->
                    EismoinfoMetricTile(
                        label = "DANGA",
                        value = String.format(Locale.US, "%.1f°C", rTemp),
                        accent = if (rTemp <= 0.5) Color(0xFF80D8FF) else AcidLime,
                        modifier = Modifier.weight(1f)
                    )
                }
                item.windSpeedMs?.let { wind ->
                    EismoinfoMetricTile(
                        label = "VĖJAS",
                        value = String.format(Locale.US, "%.1f m/s", wind),
                        accent = AmberFlash,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Traffic Intensity Metrics Grid
        if (item.avgTrafficSpeedKmh != null || item.trafficVolumePerHour != null) {
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item.avgTrafficSpeedKmh?.let { spd ->
                    EismoinfoMetricTile(
                        label = "VID. GREITIS",
                        value = "$spd km/h",
                        accent = AcidLime,
                        modifier = Modifier.weight(1f)
                    )
                }
                item.trafficVolumePerHour?.let { vol ->
                    EismoinfoMetricTile(
                        label = "SRAUTAS",
                        value = "$vol aut./v",
                        accent = NitroCyan,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (item.roadNumber.isNotBlank() || item.roadKm.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = listOfNotNull(
                    item.roadNumber.takeIf { it.isNotBlank() }?.let { "Kelias: $it" },
                    item.roadKm.takeIf { it.isNotBlank() }?.let { "Kilometras: $it km" }
                ).joinToString(" • "),
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }

        if (item.roadSurfaceState.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text("Kelio dangos būklė: ${item.roadSurfaceState}", style = MaterialTheme.typography.bodyMedium, color = NitroCyan)
        }
        if (item.precipitation.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text("Krituliai: ${item.precipitation}", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        if (item.details.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(item.details, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
        if (item.validFromLabel.isNotBlank() || item.validUntilLabel.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            val period = listOf(item.validFromLabel, item.validUntilLabel).filter { it.isNotBlank() }.joinToString(" - ")
            Text("Galioja: $period", style = MaterialTheme.typography.bodySmall, color = AmberFlash)
        }

        Spacer(Modifier.height(12.dp))
        Surface(
            color = CarbonElevated,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, ChromeOutline, RoundedCornerShape(12.dp))
        ) {
            Text(
                text = "Oficialūs realaus laiko duomenys iš eismoinfo.lt (AB „Via Lietuva“).",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onNavigateClick,
            enabled = !routeLoading,
            colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("eismoinfo_navigate_button")
        ) {
            Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Važiuoti čia", fontWeight = FontWeight.ExtraBold)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EismoinfoMetricTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonElevated,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = TextSecondary,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                color = accent,
                maxLines = 1
            )
        }
    }
}

private fun maneuverIcon(type: String, modifier: String): ImageVector = when (type) {
    "arrive" -> Icons.Filled.Flag
    "roundabout", "rotary", "exit roundabout", "exit rotary" -> Icons.Filled.Refresh
    else -> when (modifier) {
        "left", "sharp left" -> Icons.Filled.TurnLeft
        "slight left" -> Icons.Filled.TurnSlightLeft
        "right", "sharp right" -> Icons.Filled.TurnRight
        "slight right" -> Icons.Filled.TurnSlightRight
        "uturn" -> Icons.Filled.UTurnLeft
        "straight" -> Icons.Filled.Straight
        else -> Icons.AutoMirrored.Filled.ArrowForward
    }
}

fun formatNavDistance(meters: Double): String {
    val clamped = meters.coerceAtLeast(0.0)
    return when {
        clamped >= 1000.0 -> String.format(Locale.US, "%.1f km", clamped / 1000.0)
        clamped >= 100.0 -> "${(clamped / 10.0).roundToInt() * 10} m"
        else -> "${clamped.roundToInt()} m"
    }
}

fun formatNavDuration(seconds: Double): String {
    val totalMin = (seconds / 60.0).roundToInt().coerceAtLeast(1)
    return if (totalMin >= 60) {
        val h = totalMin / 60
        val m = totalMin % 60
        if (m == 0) "$h val." else "$h val. $m min."
    } else {
        "$totalMin min."
    }
}

fun formatEtaClockTime(remainingSeconds: Double): String {
    val arrivalMs = System.currentTimeMillis() + (remainingSeconds.coerceAtLeast(0.0) * 1000.0).toLong()
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = arrivalMs }
    return String.format(
        Locale.US,
        "%02d:%02d",
        cal.get(java.util.Calendar.HOUR_OF_DAY),
        cal.get(java.util.Calendar.MINUTE)
    )
}

/**
 * Waze-style bottom ETA & navigation bar shown at the bottom of the screen in Drive Mode ("Važiuoti").
 * Includes:
 * - Waze Search button (🔍) to add an intermediate stop or change destination
 * - Arrival time (ETA), remaining minutes, and remaining kilometers (plus active stop chip if set)
 * - Alternative routes selector button ("Maršrutai")
 * - Exit Drive Mode button ("Baigti")
 */
@Composable
fun WazeDriveBottomEtaBar(
    activeRoute: NavigationRoute?,
    alternativeRoutesCount: Int,
    routeStopPin: DestinationPin?,
    remainingMeters: Double,
    remainingSeconds: Double,
    onOpenSearchSheet: () -> Unit,
    onOpenAlternativeRoutesSheet: () -> Unit,
    onRemoveStop: () -> Unit,
    onExitDriveMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface.copy(alpha = 0.97f),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(
                1.5.dp,
                if (activeRoute != null) NitroCyan.copy(alpha = 0.85f) else AcidLime.copy(alpha = 0.75f),
                RoundedCornerShape(24.dp)
            )
            .testTag("waze_drive_bottom_eta_bar")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            if (routeStopPin != null) {
                Surface(
                    color = AmberFlash.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(1.dp, AmberFlash.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.Flag,
                                contentDescription = null,
                                tint = AmberFlash,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Tarpinė stotelė: ${routeStopPin.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberFlash,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Pašalinti stotelę",
                            tint = TextSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onRemoveStop() }
                                .testTag("remove_route_stop_button")
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 1. Waze Search Button (🔍) — Add Stop or Change Address
                Surface(
                    color = AcidLime.copy(alpha = 0.18f),
                    shape = CircleShape,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.5.dp, AcidLime, CircleShape)
                        .clickable { onOpenSearchSheet() }
                        .testTag("waze_drive_search_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Paieška / Pridėti stotelę",
                            tint = AcidLime,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                // 2. Center Waze ETA / Duration / Distance Summary
                if (activeRoute != null) {
                    val etaClock = formatEtaClockTime(remainingSeconds)
                    val durationText = formatNavDuration(remainingSeconds)
                    val distText = formatNavDistance(remainingMeters)

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenAlternativeRoutesSheet() }
                            .padding(vertical = 2.dp)
                            .testTag("waze_eta_summary_center")
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = etaClock,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp,
                                color = AcidLime
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "• $durationText",
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = TextPrimary,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Text(
                            text = if (alternativeRoutesCount > 0) {
                                "$distText • ${activeRoute.destinationLabel} (${1 + alternativeRoutesCount} maršr.)"
                            } else {
                                "$distText • ${activeRoute.destinationLabel}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = NitroCyan,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(8.dp))
                } else {
                    // Free Drive Mode summary — tapping opens Waze address search
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onOpenSearchSheet() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Kur važiuojame?",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Paspausk čia arba 🔍 įvesti adresą / stotelę",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }

                // 4. Exit Drive Mode Button ("Baigti")
                Surface(
                    color = RadarCrimson.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .border(1.5.dp, RadarCrimson.copy(alpha = 0.85f), RoundedCornerShape(16.dp))
                        .clickable { onExitDriveMode() }
                        .testTag("exit_drive_mode_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Baigti važiavimą",
                            tint = RadarCrimson,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Baigti",
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Waze-style Drive Mode search sheet allowing the driver to either:
 * - Add an intermediate stop ("Pridėti stotelę") along the current route, OR
 * - Change the final destination ("Pakeisti tikslą")
 * Plus 1-tap shortcuts for Home, Garage, Fuel Station, Car Wash, and Parking.
 */
@Composable
fun WazeDriveSearchSheet(
    hasActiveRoute: Boolean,
    query: String,
    suggestions: List<AddressSearchResult>,
    isSearching: Boolean,
    myLat: Double,
    myLng: Double,
    homeLat: Double?,
    homeLng: Double?,
    homeAddress: String,
    garageLat: Double?,
    garageLng: Double?,
    garageAddress: String,
    nearbyPois: List<AutomotivePoi>,
    addAsStopMode: Boolean,
    onToggleAddAsStopMode: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onSelectTarget: (lat: Double, lng: Double, label: String, asStop: Boolean) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (hasActiveRoute && addAsStopMode) "Pridėti stotelę kelyje" else "Pasirinkti kelionės tikslą",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = if (hasActiveRoute) {
                        "Pridėkite tarpinę stotelę arba pakeiskite galutinį maršruto adresą."
                    } else {
                        "Įveskite adresą arba pasirinkite greitą vietą vienu paspaudimu."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Uždaryti", tint = TextSecondary)
            }
        }

        if (hasActiveRoute) {
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = if (addAsStopMode) AmberFlash.copy(alpha = 0.22f) else CarbonElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            1.5.dp,
                            if (addAsStopMode) AmberFlash else ChromeOutline,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onToggleAddAsStopMode(true) }
                        .testTag("waze_mode_add_stop")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                    ) {
                        Icon(Icons.Filled.Flag, contentDescription = null, tint = if (addAsStopMode) AmberFlash else TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Pridėti stotelę",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (addAsStopMode) AmberFlash else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Surface(
                    color = if (!addAsStopMode) AcidLime.copy(alpha = 0.22f) else CarbonElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .border(
                            1.5.dp,
                            if (!addAsStopMode) AcidLime else ChromeOutline,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable { onToggleAddAsStopMode(false) }
                        .testTag("waze_mode_change_dest")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp)
                    ) {
                        Icon(Icons.Filled.Navigation, contentDescription = null, tint = if (!addAsStopMode) AcidLime else TextSecondary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Pakeisti adresą",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (!addAsStopMode) AcidLime else TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Quick 1-Tap Waze Shortcuts (Namai, Garažas, Degalinė, Plovykla, Aikštelė)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (homeLat != null && homeLng != null) {
                OutlinedButton(
                    onClick = {
                        onSelectTarget(
                            homeLat,
                            homeLng,
                            homeAddress.ifBlank { "Namai" },
                            hasActiveRoute && addAsStopMode
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("🏠 Namai", color = NitroCyan, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
            if (garageLat != null && garageLng != null) {
                OutlinedButton(
                    onClick = {
                        onSelectTarget(
                            garageLat,
                            garageLng,
                            garageAddress.ifBlank { "Garažas" },
                            hasActiveRoute && addAsStopMode
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("🔧 Garažas", color = AcidLime, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }

        val nearestFuel = nearbyPois
            .filter { it.type == AutomotivePoiType.FUEL }
            .minByOrNull { SectorSpeedEngine.haversineMeters(myLat, myLng, it.latitude, it.longitude) }
        val nearestWash = nearbyPois
            .filter { it.type == AutomotivePoiType.CAR_WASH_SELF || it.type == AutomotivePoiType.CAR_WASH_AUTO }
            .minByOrNull { SectorSpeedEngine.haversineMeters(myLat, myLng, it.latitude, it.longitude) }
        val nearestParking = nearbyPois
            .filter { it.type == AutomotivePoiType.PARKING_REST }
            .minByOrNull { SectorSpeedEngine.haversineMeters(myLat, myLng, it.latitude, it.longitude) }

        if (nearestFuel != null || nearestWash != null || nearestParking != null) {
            Spacer(Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                nearestFuel?.let { fuel ->
                    OutlinedButton(
                        onClick = {
                            onSelectTarget(
                                fuel.latitude,
                                fuel.longitude,
                                fuel.name,
                                hasActiveRoute && addAsStopMode
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.LocalGasStation, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Degalinė", fontSize = 11.sp, maxLines = 1)
                    }
                }
                nearestWash?.let { wash ->
                    OutlinedButton(
                        onClick = {
                            onSelectTarget(
                                wash.latitude,
                                wash.longitude,
                                wash.name,
                                hasActiveRoute && addAsStopMode
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.LocalCarWash, contentDescription = null, tint = Color(0xFF29B6F6), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Plovykla", fontSize = 11.sp, maxLines = 1)
                    }
                }
                nearestParking?.let { park ->
                    OutlinedButton(
                        onClick = {
                            onSelectTarget(
                                park.latitude,
                                park.longitude,
                                park.name,
                                hasActiveRoute && addAsStopMode
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.LocalParking, contentDescription = null, tint = Color(0xFF90A4AE), modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Parkingas", fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        TopAddressSearchBar(
            query = query,
            suggestions = suggestions,
            isSearching = isSearching,
            myLat = myLat,
            myLng = myLng,
            onQueryChange = onQueryChange,
            onClear = onClearQuery,
            onSelectSuggestion = { result ->
                onSelectTarget(
                    result.lat,
                    result.lng,
                    result.shortTitle,
                    hasActiveRoute && addAsStopMode
                )
            }
        )

        Spacer(Modifier.height(24.dp))
    }
}

/**
 * Waze-style Alternative Routes comparison bottom sheet showing the primary route and all OSRM alternative routes
 * with arrival time (ETA), duration, distance, and main road summary ("per ...").
 */
@Composable
fun WazeAlternativeRoutesSheet(
    activeRoute: NavigationRoute,
    alternativeRoutes: List<NavigationRoute>,
    onSelectRoute: (NavigationRoute) -> Unit,
    onAddStopClick: () -> Unit,
    onClose: () -> Unit
) {
    val allRoutes = listOf(activeRoute) + alternativeRoutes
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Maršrutai į ${activeRoute.destinationLabel}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Pasirinkite greičiausią arba alternatyvų kelią kaip Waze.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Uždaryti", tint = TextSecondary)
            }
        }

        Spacer(Modifier.height(12.dp))

        allRoutes.forEachIndexed { idx, route ->
            val isSelected = idx == 0
            val etaClock = formatEtaClockTime(route.totalDurationSeconds)
            val durationLabel = formatNavDuration(route.totalDurationSeconds)
            val distLabel = formatNavDistance(route.totalDistanceMeters)
            val roadSummary = route.summaryRoadLabel.ifBlank { "Pagrindinis kelias" }

            Surface(
                color = if (isSelected) AcidLime.copy(alpha = 0.14f) else CarbonElevated,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .border(
                        1.5.dp,
                        if (isSelected) AcidLime else NitroCyan.copy(alpha = 0.55f),
                        RoundedCornerShape(18.dp)
                    )
                    .clickable {
                        onSelectRoute(route)
                        onClose()
                    }
                    .testTag("waze_route_option_$idx")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = durationLabel,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = if (isSelected) AcidLime else TextPrimary
                            )
                            Surface(
                                color = if (isSelected) AcidLime else NitroCyan.copy(alpha = 0.22f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (isSelected) "PASIRINKTAS" else "ALTERNATYVA #${idx + 1}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isSelected) OnAcidLime else NitroCyan,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "per $roadSummary",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Atvykimas $etaClock • $distLabel",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = if (isSelected) AcidLime else NitroCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = {
                onClose()
                onAddStopClick()
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Icon(Icons.Filled.Flag, contentDescription = null, tint = AmberFlash, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Pridėti tarpinę stotelę kelyje", color = AmberFlash, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(24.dp))
    }
}
