package com.example.ui.garage

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Garage
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CarBodyStyle
import com.example.data.GarageCar
import com.example.data.ImageCompression
import com.example.ui.map.parseHexColor
import com.example.ui.social.DriverAvatarCircle
import com.example.ui.theme.AcidLime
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
import com.example.viewmodel.TrasaViewModel

private val PresetCarColors = listOf(
    "#CCFF00", "#00E5FF", "#FF3B4E", "#FFB020", "#FFFFFF", "#7C4DFF", "#22E58A"
)

private val PresetModificationItems = listOf(
    "Stage 1",
    "Stage 2",
    "Išmetimas",
    "Pakaba / Coilovers",
    "Ratlankiai",
    "Stabdžiai",
    "Įsiurbimas",
    "Bodykit",
    "Intercooleris",
    "Downpipe"
)

private val PresetEngineDisplacements = listOf(
    "1.4 L", "1.6 L", "1.8 L", "2.0 L", "2.5 L", "3.0 L", "3.5 L", "4.0 L", "4.4 L", "5.0 L", "EV"
)

@Composable
fun GarageScreen(
    viewModel: TrasaViewModel,
    onSignOutClick: () -> Unit,
    onOpenCarEditor: (GarageCar?) -> Unit,
    onOpenCarDetail: (GarageCar, String) -> Unit,
    onOpenProfileEditor: () -> Unit,
    onOpenMyProfile: () -> Unit,
    onOpenAdminPanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val profile by viewModel.myProfile.collectAsStateWithLifecycle()
    val cars by viewModel.myCars.collectAsStateWithLifecycle()
    val avatarBmp = remember(profile?.avatarBase64) {
        ImageCompression.decodeBase64ToImageBitmap(profile?.avatarBase64)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltBlack)
            .statusBarsPadding()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Driver Profile Header
            item {
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ChromeOutline, RoundedCornerShape(22.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenMyProfile() }
                            ) {
                                DriverAvatarCircle(
                                    avatarBitmap = avatarBmp,
                                    displayName = profile?.displayName ?: "Vairuotojas",
                                    sizeDp = 56,
                                    borderColor = AcidLime
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = profile?.displayName?.ifBlank { "Vairuotojas" } ?: "Vairuotojas",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = profile?.handle?.ifBlank { "@trasa" } ?: "@trasa",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = AcidLime
                                    )
                                }
                            }
                            Row {
                                IconButton(
                                    onClick = onOpenProfileEditor,
                                    modifier = Modifier.testTag("edit_profile_button")
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Redaguoti profilį", tint = TextPrimary)
                                }
                                IconButton(
                                    onClick = onSignOutClick,
                                    modifier = Modifier.testTag("sign_out_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Atsijungti", tint = RadarCrimson)
                                }
                            }
                        }

                        if (!profile?.bio.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(profile!!.bio, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }

                        Spacer(Modifier.height(10.dp))
                        // Home & Garage locations summary + quick setup button
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, ChromeOutline, RoundedCornerShape(14.dp))
                                .clickable { onOpenProfileEditor() }
                                .testTag("garage_home_location_card")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Home, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (profile?.homeLat != null) {
                                                "Namai: ${profile!!.homeAddress.ifBlank { "Nustatyta" }}"
                                            } else {
                                                "Namų lokacija nenustatyta (paspausk nustatyti)"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (profile?.homeLat != null) TextPrimary else TextSecondary
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Garage, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (profile?.garageLat != null) {
                                                "Garažas: ${profile!!.garageAddress.ifBlank { "Nustatyta" }}"
                                            } else {
                                                "Garažo lokacija nenustatyta (paspausk nustatyti)"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (profile?.garageLat != null) TextPrimary else TextSecondary
                                        )
                                    }
                                }
                                Icon(Icons.Filled.Edit, contentDescription = "Nustatyti lokacijas", tint = AcidLime, modifier = Modifier.size(18.dp))
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Surface(
                            color = SectorSafeGreen.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, SectorSafeGreen.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Filled.Speed, contentDescription = null, tint = SectorSafeGreen, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Android Auto Navigacija paruošta • Prijunk prie automobilio ekrano",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SectorSafeGreen
                                )
                            }
                        }

                        if (viewModel.isCurrentUserAdmin) {
                            Spacer(Modifier.height(10.dp))
                            Surface(
                                color = AcidLime.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.2.dp, AcidLime, RoundedCornerShape(14.dp))
                                    .clickable(onClick = onOpenAdminPanel)
                                    .testTag("open_admin_panel_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Filled.AdminPanelSettings,
                                            contentDescription = "Admin valdymas",
                                            tint = AcidLime,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "Admin valdymas",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = AcidLime,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = "KTVIS greičių keitimas ir pranešimų moderavimas",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = TextSecondary
                                            )
                                        }
                                    }
                                    Text(
                                        text = "PIN →",
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        color = AcidLime
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("Mano garažas (${cars.size})", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }

            if (cars.isEmpty()) {
                item {
                    Surface(
                        color = CarbonSurface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ChromeOutline, RoundedCornerShape(20.dp))
                    ) {
                        Column {
                            Image(
                                painter = painterResource(id = R.drawable.img_garage_default_1796511546622),
                                contentDescription = "Tuščias garažas",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                            )
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Pridėk savo automobilį", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                                Text(
                                    "Įkelk nuotrauką, nurodyk galią kilovatais (kW), atliktas modifikacijas ir aprašymą.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }
            } else {
                items(cars, key = { it.id }) { car ->
                    GarageCarCard(
                        car = car,
                        onOpenDetail = { onOpenCarDetail(car, profile?.displayName ?: "Vairuotojas") },
                        onSetActive = { viewModel.setActiveCar(car) },
                        onEdit = { onOpenCarEditor(car) },
                        onDelete = { viewModel.deleteCar(car.id) }
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { onOpenCarEditor(null) },
            containerColor = AcidLime,
            contentColor = OnAcidLime,
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Pridėti automobilį", fontWeight = FontWeight.Bold) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_car_fab")
        )
    }
}

/**
 * Dedicated full-screen Car Editor with structured Modification Items list + overall Description below.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CarEditorScreen(
    existingCar: GarageCar?,
    viewModel: TrasaViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current

    var makeInput by remember(existingCar) { mutableStateOf(existingCar?.make ?: "") }
    var modelInput by remember(existingCar) { mutableStateOf(existingCar?.model ?: "") }
    var yearInput by remember(existingCar) { mutableStateOf((existingCar?.year ?: 2021).toString()) }
    var powerKwInput by remember(existingCar) { mutableStateOf((existingCar?.powerKw ?: 180).toString()) }
    var engineDisplacementInput by remember(existingCar) { mutableStateOf(existingCar?.engineDisplacement ?: "2.0 L") }
    var plateInput by remember(existingCar) { mutableStateOf(existingCar?.plate ?: "") }
    var modItemsInput by remember(existingCar) { mutableStateOf(existingCar?.modItems ?: emptyList()) }
    var newModText by remember { mutableStateOf("") }
    var descriptionInput by remember(existingCar) { mutableStateOf(existingCar?.modsSummary ?: "") }
    var bodyStyleInput by remember(existingCar) { mutableStateOf(CarBodyStyle.fromRaw(existingCar?.bodyStyle)) }
    var colorHexInput by remember(existingCar) { mutableStateOf(existingCar?.colorHex ?: "#CCFF00") }
    var photoBase64Input by remember(existingCar) { mutableStateOf(existingCar?.photoBase64) }

    val carPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            photoBase64Input = ImageCompression.compressUriToBase64(context, uri)
        }
    }

    val previewBmp = remember(photoBase64Input) {
        ImageCompression.decodeBase64ToImageBitmap(photoBase64Input)
    }

    fun addModItem(raw: String) {
        val cleaned = raw.trim().take(80)
        if (cleaned.isNotEmpty() && cleaned !in modItemsInput && modItemsInput.size < 30) {
            modItemsInput = modItemsInput + cleaned
        }
    }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (existingCar == null) "Naujas automobilis" else "Redaguoti automobilį",
                        color = TextPrimary
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("car_editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Photo Picker preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(164.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CarbonElevated)
                    .border(1.dp, ChromeOutline, RoundedCornerShape(16.dp))
                    .clickable {
                        carPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .testTag("pick_car_photo_box")
            ) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp,
                        contentDescription = "Automobilio nuotrauka",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_garage_default_1796511546622),
                        contentDescription = "Numatytoji automobilio nuotrauka",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    color = AsphaltBlack.copy(alpha = 0.8f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Įkelti nuotrauką", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = makeInput,
                    onValueChange = { makeInput = it.take(40) },
                    label = { Text("Markė (pvz., BMW)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("car_make_input")
                )
                OutlinedTextField(
                    value = modelInput,
                    onValueChange = { modelInput = it.take(40) },
                    label = { Text("Modelis (pvz., M340i)") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("car_model_input")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = yearInput,
                    onValueChange = { yearInput = it.filter(Char::isDigit).take(4) },
                    label = { Text("Metai") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = powerKwInput,
                    onValueChange = { powerKwInput = it.filter(Char::isDigit).take(4) },
                    label = { Text("Galia (kW)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("car_power_kw_input")
                )
                OutlinedTextField(
                    value = plateInput,
                    onValueChange = { plateInput = it.uppercase().take(12) },
                    label = { Text("Valst. nr.") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // Engine Displacement selector chips + custom input
            Text("Variklio tūris", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                PresetEngineDisplacements.forEach { preset ->
                    FilterChip(
                        selected = engineDisplacementInput.equals(preset, ignoreCase = true),
                        onClick = { engineDisplacementInput = preset },
                        label = { Text(preset) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AcidLime,
                            selectedLabelColor = OnAcidLime
                        )
                    )
                }
            }
            OutlinedTextField(
                value = engineDisplacementInput,
                onValueChange = { engineDisplacementInput = it.take(24) },
                label = { Text("Variklio tūris (pvz., 3.0 L, 2.0 TDI, EV)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("car_engine_displacement_input")
            )

            Text("Kėbulo tipas", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                CarBodyStyle.entries.forEach { style ->
                    FilterChip(
                        selected = bodyStyleInput == style,
                        onClick = { bodyStyleInput = style },
                        label = { Text(style.labelLt) }
                    )
                }
            }

            Text("Žymeklio spalva žemėlapyje", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PresetCarColors.forEach { hex ->
                    val c = parseHexColor(hex, AcidLime)
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (colorHexInput == hex) 3.dp else 1.dp,
                                color = if (colorHexInput == hex) Color.White else ChromeOutline,
                                shape = CircleShape
                            )
                            .clickable { colorHexInput = hex }
                    )
                }
            }

            // Structured Modification Items Section
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChromeOutline, RoundedCornerShape(18.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Build, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Atliktos modifikacijos (${modItemsInput.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Quick-add preset modification chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        PresetModificationItems.forEach { preset ->
                            val alreadyAdded = preset in modItemsInput
                            FilterChip(
                                selected = alreadyAdded,
                                onClick = {
                                    modItemsInput = if (alreadyAdded) {
                                        modItemsInput - preset
                                    } else if (modItemsInput.size < 30) {
                                        modItemsInput + preset
                                    } else {
                                        modItemsInput
                                    }
                                },
                                label = { Text(preset) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = NitroCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = NitroCyan
                                )
                            )
                        }
                    }

                    // Custom modification input + Add button
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = newModText,
                            onValueChange = { newModText = it.take(80) },
                            placeholder = { Text("Pridėti modifikaciją (pvz., Akrapovič)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("car_mod_item_input")
                        )
                        Button(
                            onClick = {
                                addModItem(newModText)
                                newModText = ""
                            },
                            enabled = newModText.isNotBlank() && modItemsInput.size < 30,
                            colors = ButtonDefaults.buttonColors(containerColor = NitroCyan, contentColor = AsphaltBlack),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                            modifier = Modifier
                                .height(54.dp)
                                .testTag("add_car_mod_item_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Pridėti modifikaciją", modifier = Modifier.size(20.dp))
                        }
                    }

                    // Added modification elements (removable)
                    if (modItemsInput.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            modItemsInput.forEach { mod ->
                                Surface(
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.border(1.dp, AcidLime.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                                    ) {
                                        Text(mod, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Pašalinti $mod",
                                            tint = RadarCrimson,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clickable { modItemsInput = modItemsInput - mod }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Overall Car Description (below modification items)
            OutlinedTextField(
                value = descriptionInput,
                onValueChange = { descriptionInput = it.take(500) },
                label = { Text("Automobilio aprašymas") },
                placeholder = { Text("Papasakok apie savo projektą, planus ar įspūdžius…") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("car_description_input")
            )

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = {
                    val finalMods = if (newModText.isNotBlank() && newModText.trim() !in modItemsInput && modItemsInput.size < 30) {
                        modItemsInput + newModText.trim().take(80)
                    } else {
                        modItemsInput
                    }
                    viewModel.saveCar(
                        existingCarId = existingCar?.id,
                        make = makeInput,
                        model = modelInput,
                        year = yearInput.toIntOrNull() ?: 2021,
                        powerKw = powerKwInput.toIntOrNull() ?: 150,
                        engineDisplacement = engineDisplacementInput,
                        bodyStyle = bodyStyleInput,
                        colorHex = colorHexInput,
                        plate = plateInput,
                        modItems = finalMods,
                        modsSummary = descriptionInput,
                        photoBase64 = photoBase64Input,
                        makeActive = existingCar?.activeCar ?: true
                    )
                    onBack()
                },
                enabled = makeInput.isNotBlank() && modelInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_car_button")
            ) {
                Text("Išsaugoti garaže", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Dedicated full-screen Driver Profile Editor with circular profile photo picker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileEditorScreen(
    viewModel: TrasaViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by viewModel.myProfile.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()

    var nameVal by remember(profile) { mutableStateOf(profile?.displayName ?: "") }
    var handleVal by remember(profile) { mutableStateOf(profile?.handle ?: "") }
    var bioVal by remember(profile) { mutableStateOf(profile?.bio ?: "") }
    var avatarBase64Input by remember(profile) { mutableStateOf(profile?.avatarBase64) }

    var homeLatVal by remember(profile) { mutableStateOf(profile?.homeLat) }
    var homeLngVal by remember(profile) { mutableStateOf(profile?.homeLng) }
    var homeAddressVal by remember(profile) { mutableStateOf(profile?.homeAddress ?: "") }
    var homeSuggestions by remember { mutableStateOf<List<com.example.data.AddressSearchResult>>(emptyList()) }

    var garageLatVal by remember(profile) { mutableStateOf(profile?.garageLat) }
    var garageLngVal by remember(profile) { mutableStateOf(profile?.garageLng) }
    var garageAddressVal by remember(profile) { mutableStateOf(profile?.garageAddress ?: "") }
    var garageSuggestions by remember { mutableStateOf<List<com.example.data.AddressSearchResult>>(emptyList()) }

    // Map picker target: "HOME", "GARAGE", or null
    var mapPickerTarget by remember { mutableStateOf<String?>(null) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            avatarBase64Input = ImageCompression.compressUriToBase64(context, uri)
        }
    }

    val avatarBmp = remember(avatarBase64Input) {
        ImageCompression.decodeBase64ToImageBitmap(avatarBase64Input)
    }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = { Text("Redaguoti profilį", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("profile_editor_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Circular Profile Avatar Picker
            Box(
                contentAlignment = Alignment.BottomEnd,
                modifier = Modifier
                    .clickable {
                        avatarPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .testTag("pick_profile_avatar_button")
            ) {
                DriverAvatarCircle(
                    avatarBitmap = avatarBmp,
                    displayName = nameVal.ifBlank { "V" },
                    sizeDp = 96,
                    borderColor = AcidLime
                )
                Surface(
                    color = AcidLime,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(32.dp)
                        .border(2.dp, AsphaltBlack, CircleShape)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Keisti profilio nuotrauką", tint = OnAcidLime, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text("Keisti profilio nuotrauką", style = MaterialTheme.typography.labelMedium, color = AcidLime)

            OutlinedTextField(
                value = nameVal,
                onValueChange = { nameVal = it.take(40) },
                label = { Text("Vardas") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = handleVal,
                onValueChange = { handleVal = it.take(24) },
                label = { Text("Slapyvardis (pvz., @gt86)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = bioVal,
                onValueChange = { bioVal = it.take(160) },
                label = { Text("Trumpas aprašymas") },
                minLines = 3,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            // --- Home & Garage Locations Card (shown to friends when at Home or in Garage) ---
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, ChromeOutline, RoundedCornerShape(18.dp))
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = "Namų ir Garažo lokacijos",
                        style = MaterialTheme.typography.titleSmall,
                        color = AcidLime,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Nustačius šias vietas, draugams automatiškai rodys, kai būsi „Namuose“ arba „Garaže“ (135 m spinduliu).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    // 1. Home Location Picker
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Home, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (homeLatVal != null) "Namų lokacija (Nustatyta ✓)" else "Namų lokacija",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (homeLatVal != null) NitroCyan else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = homeAddressVal,
                        onValueChange = { q ->
                            homeAddressVal = q.take(100)
                            scope.launch {
                                homeSuggestions = if (q.trim().length >= 2) {
                                    com.example.data.OsrmRoutingClient.searchAddressLithuania(q)
                                } else emptyList()
                            }
                        },
                        label = { Text("Namų adresas (pvz., Ozo g. 18, Vilnius)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_home_address_input")
                    )
                    if (homeSuggestions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            homeSuggestions.take(3).forEach { s ->
                                Surface(
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            homeLatVal = s.lat
                                            homeLngVal = s.lng
                                            homeAddressVal = listOfNotNull(
                                                s.shortTitle.takeIf { it.isNotBlank() },
                                                s.subtitle.takeIf { it.isNotBlank() }
                                            ).joinToString(", ").take(90)
                                            homeSuggestions = emptyList()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Filled.Place, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("${s.shortTitle} (${s.subtitle})", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val curLat = telemetry.latitude
                                val curLng = telemetry.longitude
                                homeLatVal = curLat
                                homeLngVal = curLng
                                homeSuggestions = emptyList()
                                scope.launch {
                                    homeAddressVal = com.example.data.OsrmRoutingClient.reverseGeocodeShort(curLat, curLng)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("set_home_current_gps_button")
                        ) {
                            Icon(Icons.Filled.MyLocation, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("GPS vieta", color = NitroCyan)
                        }
                        OutlinedButton(
                            onClick = {
                                homeSuggestions = emptyList()
                                mapPickerTarget = "HOME"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("set_home_on_map_button")
                        ) {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Žemėlapyje", color = NitroCyan)
                        }
                        if (homeLatVal != null) {
                            OutlinedButton(
                                onClick = {
                                    homeLatVal = null
                                    homeLngVal = null
                                    homeAddressVal = ""
                                    homeSuggestions = emptyList()
                                }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Išvalyti namus", tint = RadarCrimson, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // 2. Garage Location Picker
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Garage, contentDescription = null, tint = AcidLime, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (garageLatVal != null) "Garažo lokacija (Nustatyta ✓)" else "Garažo lokacija",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (garageLatVal != null) AcidLime else TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = garageAddressVal,
                        onValueChange = { q ->
                            garageAddressVal = q.take(100)
                            scope.launch {
                                garageSuggestions = if (q.trim().length >= 2) {
                                    com.example.data.OsrmRoutingClient.searchAddressLithuania(q)
                                } else emptyList()
                            }
                        },
                        label = { Text("Garažo adresas (pvz., Savanorių pr. 178)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_garage_address_input")
                    )
                    if (garageSuggestions.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            garageSuggestions.take(3).forEach { s ->
                                Surface(
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            garageLatVal = s.lat
                                            garageLngVal = s.lng
                                            garageAddressVal = listOfNotNull(
                                                s.shortTitle.takeIf { it.isNotBlank() },
                                                s.subtitle.takeIf { it.isNotBlank() }
                                            ).joinToString(", ").take(90)
                                            garageSuggestions = emptyList()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Icon(Icons.Filled.Place, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("${s.shortTitle} (${s.subtitle})", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val curLat = telemetry.latitude
                                val curLng = telemetry.longitude
                                garageLatVal = curLat
                                garageLngVal = curLng
                                garageSuggestions = emptyList()
                                scope.launch {
                                    garageAddressVal = com.example.data.OsrmRoutingClient.reverseGeocodeShort(curLat, curLng)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("set_garage_current_gps_button")
                        ) {
                            Icon(Icons.Filled.MyLocation, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("GPS vieta", color = AcidLime)
                        }
                        OutlinedButton(
                            onClick = {
                                garageSuggestions = emptyList()
                                mapPickerTarget = "GARAGE"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("set_garage_on_map_button")
                        ) {
                            Icon(Icons.Filled.Place, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Žemėlapyje", color = AcidLime)
                        }
                        if (garageLatVal != null) {
                            OutlinedButton(
                                onClick = {
                                    garageLatVal = null
                                    garageLngVal = null
                                    garageAddressVal = ""
                                    garageSuggestions = emptyList()
                                }
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Išvalyti garažą", tint = RadarCrimson, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    viewModel.updateProfile(
                        displayName = nameVal,
                        handle = handleVal,
                        bio = bioVal,
                        avatarBase64 = avatarBase64Input,
                        homeLat = homeLatVal,
                        homeLng = homeLngVal,
                        homeAddress = homeAddressVal,
                        garageLat = garageLatVal,
                        garageLng = garageLngVal,
                        garageAddress = garageAddressVal
                    )
                    onBack()
                },
                enabled = nameVal.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("save_profile_button")
            ) {
                Text("Išsaugoti profilį", fontWeight = FontWeight.Bold)
            }
        }
    }

    // Interactive OpenStreetMap Dialog for picking Home or Garage location on the map
    mapPickerTarget?.let { target ->
        val isPickingHome = target == "HOME"
        val initialLat = if (isPickingHome) {
            homeLatVal ?: telemetry.latitude
        } else {
            garageLatVal ?: telemetry.latitude
        }
        val initialLng = if (isPickingHome) {
            homeLngVal ?: telemetry.longitude
        } else {
            garageLngVal ?: telemetry.longitude
        }

        var pickerLat by remember(target) { mutableStateOf(initialLat) }
        var pickerLng by remember(target) { mutableStateOf(initialLng) }
        var pickerZoom by remember(target) { mutableStateOf(16.0f) }

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { mapPickerTarget = null },
            containerColor = CarbonSurface,
            title = {
                Text(
                    text = if (isPickingHome) "Pasirink namų vietą žemėlapyje" else "Pasirink garažo vietą žemėlapyje",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Pastumk žemėlapį taip, kad žymeklis viduryje rodytų tikslią vietą.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(270.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .border(
                                1.5.dp,
                                if (isPickingHome) NitroCyan else AcidLime,
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        com.example.ui.map.OsmLocationPickerMap(
                            centerLat = pickerLat,
                            centerLng = pickerLng,
                            zoom = pickerZoom,
                            myLat = telemetry.latitude,
                            myLng = telemetry.longitude,
                            onCameraChange = { lat, lng, zoom ->
                                pickerLat = lat
                                pickerLng = lng
                                pickerZoom = zoom
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Text(
                        text = String.format(java.util.Locale.US, "Koordinatės: %.5f, %.5f", pickerLat, pickerLng),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPickingHome) NitroCyan else AcidLime
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosenLat = pickerLat
                        val chosenLng = pickerLng
                        if (isPickingHome) {
                            homeLatVal = chosenLat
                            homeLngVal = chosenLng
                            scope.launch {
                                homeAddressVal = com.example.data.OsrmRoutingClient.reverseGeocodeShort(chosenLat, chosenLng)
                            }
                        } else {
                            garageLatVal = chosenLat
                            garageLngVal = chosenLng
                            scope.launch {
                                garageAddressVal = com.example.data.OsrmRoutingClient.reverseGeocodeShort(chosenLat, chosenLng)
                            }
                        }
                        mapPickerTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isPickingHome) NitroCyan else AcidLime,
                        contentColor = AsphaltBlack
                    ),
                    modifier = Modifier.testTag("confirm_profile_map_location_button")
                ) {
                    Text("Patvirtinti vietą", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { mapPickerTarget = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GarageCarCard(
    car: GarageCar,
    onOpenDetail: () -> Unit,
    onSetActive: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val decoded = remember(car.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(car.photoBase64) }
    val carColor = parseHexColor(car.colorHex, AcidLime)

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (car.activeCar) 2.dp else 1.dp,
                color = if (car.activeCar) AcidLime else ChromeOutline,
                shape = RoundedCornerShape(22.dp)
            )
            .clickable { onOpenDetail() }
            .testTag("garage_car_card_${car.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
            ) {
                if (decoded != null) {
                    Image(
                        bitmap = decoded,
                        contentDescription = car.fullTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.img_garage_default_1796511546622),
                        contentDescription = car.fullTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, AsphaltBlack.copy(alpha = 0.85f))
                            )
                        )
                )
                if (car.activeCar) {
                    Surface(
                        color = AcidLime,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = OnAcidLime, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("AKTYVUS ŽEMĖLAPYJE", style = MaterialTheme.typography.labelSmall, color = OnAcidLime, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Surface(
                    color = AsphaltBlack.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .border(1.dp, carColor, RoundedCornerShape(10.dp))
                ) {
                    val powerBadge = if (car.engineDisplacement.isNotBlank()) {
                        "${car.engineDisplacement} • ${car.powerKw} kW"
                    } else {
                        "${car.powerKw} kW"
                    }
                    Text(
                        text = powerBadge,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = carColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    Text("${car.make} ${car.model}", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                    Text(
                        "${car.year} • ${CarBodyStyle.fromRaw(car.bodyStyle).labelLt}" +
                            if (car.plate.isNotBlank()) " • ${car.plate}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }
            }

            Column(modifier = Modifier.padding(14.dp)) {
                if (car.modItems.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        car.modItems.forEach { mod ->
                            Surface(
                                color = CarbonElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.border(1.dp, NitroCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Filled.Build, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(12.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(mod, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                if (car.modsSummary.isNotBlank()) {
                    Text(car.modsSummary, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (!car.activeCar) {
                        OutlinedButton(onClick = onSetActive) {
                            Icon(Icons.Filled.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Rodyti žemėlapyje")
                        }
                    } else {
                        Text("Rodomas draugams", style = MaterialTheme.typography.labelMedium, color = AcidLime)
                    }
                    Row {
                        IconButton(onClick = onEdit) {
                            Icon(Icons.Filled.Edit, contentDescription = "Redaguoti automobilį", tint = TextPrimary)
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Filled.Delete, contentDescription = "Pašalinti automobilį", tint = RadarCrimson)
                        }
                    }
                }
            }
        }
    }
}
