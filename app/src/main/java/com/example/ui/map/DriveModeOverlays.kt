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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AddressSearchResult
import com.example.data.AutomotivePoi
import com.example.data.AutomotivePoiType
import com.example.data.DestinationPin
import com.example.data.NavigationRoute
import com.example.data.RoadAlert
import com.example.data.RouteStep
import com.example.data.UpcomingRoadAlert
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
    val accent = alertAccentColor(type)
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
                        imageVector = alertIcon(type),
                        contentDescription = type.labelLt,
                        tint = accent,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (passed) "${type.labelLt.uppercase()} • PRAVAŽIUOTA" else "${type.labelLt.uppercase()} PRIEKYJE",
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

            if (!alert.isOfficialKtvis) {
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
 * Unified Map Layers & Locations Filter Bottom Sheet Content (KTVIS, Car Washes, Fuel, Parking, Meets).
 */
@Composable
fun MapFiltersSheetContent(
    ktvisEnabled: Boolean,
    ktvisLoading: Boolean,
    enabledPoiTypes: Set<AutomotivePoiType>,
    poisLoading: Boolean,
    showMeets: Boolean,
    meetsCount: Int,
    onToggleKtvis: () -> Unit,
    onTogglePoiType: (AutomotivePoiType) -> Unit,
    onToggleMeets: () -> Unit,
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
            Column {
                Text(
                    text = "Žemėlapio filtrai",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = "Pasirink, kurias vietas ir matuoklius rodyti žemėlapyje.",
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
