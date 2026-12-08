package com.example.ui.map

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ActiveSectorProgress
import com.example.data.CompletedSectorResult
import com.example.data.SectorAlertLevel
import com.example.ui.theme.AmberFlash
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.PoliceBlueFlash
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SectorSafeGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Full-screen red/blue flashing emergency border overlay whenever average speed
 * exceeds the sector speed limit by more than 10 km/h (both during and after the sector).
 */
@Composable
fun RedBlueEmergencyFlashOverlay(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    if (!active) return
    val infinite = rememberInfiniteTransition(label = "policeFlash")
    val flashColor by infinite.animateColor(
        initialValue = RadarCrimson,
        targetValue = PoliceBlueFlash,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 280),
            repeatMode = RepeatMode.Reverse
        ),
        label = "flashColor"
    )
    val oppositeColor by infinite.animateColor(
        initialValue = PoliceBlueFlash,
        targetValue = RadarCrimson,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 280),
            repeatMode = RepeatMode.Reverse
        ),
        label = "oppositeColor"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    flashColor.copy(alpha = 0.42f),
                    Color.Transparent,
                    Color.Transparent,
                    oppositeColor.copy(alpha = 0.42f)
                )
            )
        )
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(
                    flashColor.copy(alpha = 0.35f),
                    Color.Transparent,
                    oppositeColor.copy(alpha = 0.35f)
                )
            )
        )
        drawRect(
            color = flashColor.copy(alpha = 0.85f),
            style = Stroke(width = 8.dp.toPx())
        )
    }
}

@Composable
fun ActiveSectorHudCard(
    progress: ActiveSectorProgress,
    simTargetSpeedKmh: Int,
    onSimSpeedChange: (Int) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "hudFlash")
    val flashingAccent by infinite.animateColor(
        initialValue = RadarCrimson,
        targetValue = PoliceBlueFlash,
        animationSpec = infiniteRepeatable(tween(280), RepeatMode.Reverse),
        label = "hudFlashColor"
    )

    val statusColor = when (progress.alertLevel) {
        SectorAlertLevel.SAFE_GREEN -> SectorSafeGreen
        SectorAlertLevel.WARN_YELLOW -> AmberFlash
        SectorAlertLevel.DANGER_RED_BLUE_FLASH -> flashingAccent
    }
    val statusText = when (progress.alertLevel) {
        SectorAlertLevel.SAFE_GREEN -> "NORMOS RIBOSE"
        SectorAlertLevel.WARN_YELLOW -> "VIRŠIJI IKI +10 KM/H"
        SectorAlertLevel.DANGER_RED_BLUE_FLASH -> "PAVOJUS! VIRŠIJI >10 KM/H"
    }

    Surface(
        color = CarbonSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(2.dp, statusColor, RoundedCornerShape(20.dp))
            .testTag("active_sector_hud")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = Icons.Filled.Speed,
                        contentDescription = "Sektorinis matuoklis",
                        tint = statusColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = progress.sector.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                fontWeight = FontWeight.Bold
                            )
                            if (progress.simulationMode) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "BANDYMO REŽIMAS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AmberFlash,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(AmberFlash.copy(alpha = 0.16f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = onCancel, modifier = Modifier.testTag("cancel_sector_button")) {
                    Icon(Icons.Filled.Close, contentDescription = "Stabdyti matavimą", tint = TextSecondary)
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                SpeedStatBlock(
                    label = "DABARTINIS",
                    value = "${progress.currentSpeedKmh}",
                    unit = "km/h",
                    accent = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                SpeedStatBlock(
                    label = "VIDUTINIS",
                    value = "${progress.averageSpeedKmh.roundToInt()}",
                    unit = "km/h",
                    accent = statusColor,
                    modifier = Modifier.weight(1f)
                )
                SpeedStatBlock(
                    label = "RIBA",
                    value = "${progress.sector.speedLimitKmh}",
                    unit = "km/h",
                    accent = AmberFlash,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { progress.progressFraction },
                color = statusColor,
                trackColor = CarbonElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
            )

            Spacer(Modifier.height(6.dp))

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Liko: ${progress.remainingMeters.roundToInt()} m",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                Text(
                    text = "Iš viso: ${progress.sector.distanceMeters} m",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
            }

            if (progress.simulationMode) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Bandomas greitis: $simTargetSpeedKmh km/h",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                Slider(
                    value = simTargetSpeedKmh.toFloat(),
                    onValueChange = { onSimSpeedChange(it.roundToInt()) },
                    valueRange = 50f..170f,
                    colors = SliderDefaults.colors(
                        thumbColor = statusColor,
                        activeTrackColor = statusColor
                    ),
                    modifier = Modifier.testTag("sim_speed_slider")
                )
            }
        }
    }
}

@Composable
fun CompletedSectorResultCard(
    result: CompletedSectorResult,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val autoDismissMs = 8000L
    var remainingProgress by androidx.compose.runtime.remember(result) {
        androidx.compose.runtime.mutableFloatStateOf(1f)
    }

    androidx.compose.runtime.LaunchedEffect(result) {
        val startMs = System.currentTimeMillis()
        while (true) {
            val elapsed = System.currentTimeMillis() - startMs
            val fraction = (1f - (elapsed.toFloat() / autoDismissMs.toFloat())).coerceIn(0f, 1f)
            remainingProgress = fraction
            if (elapsed >= autoDismissMs) {
                onDismiss()
                break
            }
            kotlinx.coroutines.delay(40L)
        }
    }

    val infinite = rememberInfiniteTransition(label = "resultFlash")
    val flashColor by infinite.animateColor(
        initialValue = RadarCrimson,
        targetValue = PoliceBlueFlash,
        animationSpec = infiniteRepeatable(tween(280), RepeatMode.Reverse),
        label = "resultFlashColor"
    )

    val accent = when (result.alertLevel) {
        SectorAlertLevel.SAFE_GREEN -> SectorSafeGreen
        SectorAlertLevel.WARN_YELLOW -> AmberFlash
        SectorAlertLevel.DANGER_RED_BLUE_FLASH -> flashColor
    }
    val headline = when (result.alertLevel) {
        SectorAlertLevel.SAFE_GREEN -> "Sektorius pravažiuotas švariai!"
        SectorAlertLevel.WARN_YELLOW -> "Viršyta iki +10 km/h!"
        SectorAlertLevel.DANGER_RED_BLUE_FLASH -> "SMARKIAI VIRŠYTAS VIDURKIS!"
    }
    val deltaInt = result.deltaFromLimitKmh.roundToInt()
    val deltaLabel = if (deltaInt > 0) "+$deltaInt km/h virš ribos" else "$deltaInt km/h nuo ribos"

    Surface(
        color = CarbonSurface.copy(alpha = 0.98f),
        shape = RoundedCornerShape(24.dp),
        modifier = modifier
            .fillMaxWidth()
            .border(2.5.dp, accent, RoundedCornerShape(24.dp))
            .testTag("completed_sector_card")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(20.dp)
        ) {
            Text(
                text = result.sector.name.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = headline,
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${result.finalAverageSpeedKmh.roundToInt()}",
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 52.sp,
                    color = accent
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "km/h VID.",
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
            }
            Text(
                text = "Riba: ${result.sector.speedLimitKmh} km/h • $deltaLabel",
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
            Spacer(Modifier.height(14.dp))

            // "Supratau" button with integrated auto-dismiss loading bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
            ) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent.copy(alpha = 0.24f),
                        contentColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .border(1.5.dp, accent, RoundedCornerShape(16.dp))
                        .testTag("dismiss_sector_result_button")
                ) {
                    Text(
                        text = "Supratau",
                        fontWeight = FontWeight.ExtraBold,
                        color = TextPrimary
                    )
                }
                LinearProgressIndicator(
                    progress = { remainingProgress },
                    color = accent,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                        .testTag("sector_result_autodismiss_progress")
                )
            }
        }
    }
}

@Composable
private fun SpeedStatBlock(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CarbonElevated)
            .padding(vertical = 8.dp, horizontal = 6.dp)
    ) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            color = accent
        )
        Text(text = unit, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}
