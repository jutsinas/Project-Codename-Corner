package com.example.ui.garage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.CarBodyStyle
import com.example.data.CarPost
import com.example.data.GarageCar
import com.example.data.ImageCompression
import com.example.ui.map.parseHexColor
import com.example.ui.social.PostCommentsBottomSheet
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel

/**
 * Dedicated full-screen Car Detail Screen showing:
 * - Full hero photo & color accent
 * - Technical specs grid (Power kW, Engine Displacement, Year, Body Style, Plate)
 * - Complete list of modifications + overall project description
 * - 3-column grid of related posts/photos tagged with this car (with likes & comments)
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CarDetailScreen(
    car: GarageCar,
    ownerName: String,
    viewModel: TrasaViewModel,
    onBack: () -> Unit,
    onEditCar: ((GarageCar) -> Unit)?,
    onOpenDriverProfile: (String) -> Unit
) {
    BackHandler { onBack() }

    val allPosts by viewModel.posts.collectAsStateWithLifecycle()
    val myCars by viewModel.myCars.collectAsStateWithLifecycle()

    // Always reflect live updates if inspecting own car
    val liveCar = if (car.ownerUid == viewModel.currentUserId) {
        myCars.firstOrNull { it.id == car.id } ?: car
    } else {
        car
    }

    val isMine = liveCar.ownerUid == viewModel.currentUserId
    val heroBmp = remember(liveCar.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(liveCar.photoBase64) }
    val carColor = parseHexColor(liveCar.colorHex, AcidLime)

    val relatedPosts = remember(allPosts, liveCar.id, liveCar.ownerUid, liveCar.make, liveCar.model) {
        val titleNeedle = liveCar.fullTitle.trim()
        allPosts.filter { post ->
            (post.carId.isNotBlank() && post.carId == liveCar.id) ||
                (titleNeedle.length >= 3 && post.carLabel.contains(titleNeedle, ignoreCase = true) &&
                    (post.authorUid == liveCar.ownerUid || post.carId.isBlank()))
        }
    }

    var selectedPost by remember { mutableStateOf<CarPost?>(null) }
    var commentsPost by remember { mutableStateOf<CarPost?>(null) }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = liveCar.fullTitle.ifBlank { "Automobilis" },
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (ownerName.isNotBlank()) {
                            Text(
                                text = "Savininkas: $ownerName",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("car_detail_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                actions = {
                    if (isMine && onEditCar != null) {
                        IconButton(
                            onClick = { onEditCar(liveCar) },
                            modifier = Modifier.testTag("car_detail_edit_button")
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = "Redaguoti automobilį", tint = AcidLime)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 36.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 1. Hero Image
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .background(CarbonElevated)
                ) {
                    if (heroBmp != null) {
                        Image(
                            bitmap = heroBmp,
                            contentDescription = liveCar.fullTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Image(
                            painter = painterResource(id = R.drawable.img_garage_default_1796511546622),
                            contentDescription = liveCar.fullTitle,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, AsphaltBlack.copy(alpha = 0.88f))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(16.dp)
                    ) {
                        Text(
                            text = liveCar.fullTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        val subtitleParts = listOfNotNull(
                            liveCar.engineDisplacement.takeIf { it.isNotBlank() },
                            "${liveCar.powerKw} kW",
                            "${liveCar.year} m.",
                            CarBodyStyle.fromRaw(liveCar.bodyStyle).labelLt
                        )
                        Text(
                            text = subtitleParts.joinToString(" • "),
                            style = MaterialTheme.typography.titleSmall,
                            color = carColor,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // 2. Technical Specifications Grid
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Text(
                        text = "Techniniai duomenys",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        CarSpecTile(
                            label = "Galia",
                            value = "${liveCar.powerKw} kW",
                            accent = carColor,
                            modifier = Modifier.weight(1f)
                        )
                        CarSpecTile(
                            label = "Variklio tūris",
                            value = liveCar.engineDisplacement.ifBlank { "Nenurodyta" },
                            accent = NitroCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        CarSpecTile(
                            label = "Metai",
                            value = "${liveCar.year}",
                            accent = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        CarSpecTile(
                            label = "Kėbulas",
                            value = CarBodyStyle.fromRaw(liveCar.bodyStyle).labelLt,
                            accent = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (liveCar.plate.isNotBlank()) {
                        CarSpecTile(
                            label = "Valstybinis numeris",
                            value = liveCar.plate,
                            accent = AcidLime,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 3. Modifications & Description
            if (liveCar.modItems.isNotEmpty() || liveCar.modsSummary.isNotBlank()) {
                item {
                    Surface(
                        color = CarbonSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .border(1.dp, ChromeOutline, RoundedCornerShape(18.dp))
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp)
                        ) {
                            if (liveCar.modItems.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Build, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Atliktos modifikacijos (${liveCar.modItems.size})",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    liveCar.modItems.forEach { mod ->
                                        Surface(
                                            color = CarbonElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.border(1.dp, NitroCyan.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                        ) {
                                            Text(
                                                text = mod,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = TextPrimary,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            if (liveCar.modsSummary.isNotBlank()) {
                                if (liveCar.modItems.isNotEmpty()) {
                                    HorizontalDivider(color = ChromeOutline)
                                }
                                Text(
                                    text = "Aprašymas",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = liveCar.modsSummary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 4. Related Photos Header
            item {
                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = ChromeOutline)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    Icon(Icons.Filled.GridOn, contentDescription = null, tint = AcidLime, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "SUSIJUSIOS NUOTRAUKOS (${relatedPosts.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AcidLime,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 5. 3-Column Square Photo Grid of Related Posts
            if (relatedPosts.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 24.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(38.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Susijusių nuotraukų dar nėra",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = "Keliant naują postą pasirink šį automobilį ir nuotraukos atsiras čia.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                val rows = relatedPosts.chunked(3)
                items(rows.size) { rowIndex ->
                    val rowPosts = rows[rowIndex]
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 2.dp)
                    ) {
                        rowPosts.forEach { post ->
                            val bmp = remember(post.photoBase64) {
                                ImageCompression.decodeBase64ToImageBitmap(post.photoBase64)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .background(CarbonElevated)
                                    .clickable { selectedPost = post }
                                    .testTag("car_related_post_${post.id}")
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = post.caption.ifBlank { liveCar.fullTitle },
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                        repeat(3 - rowPosts.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    // Full Post Preview Dialog with Like & Comments
    selectedPost?.let { post ->
        val latestPost = allPosts.firstOrNull { it.id == post.id } ?: post
        val bmp = remember(latestPost.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(latestPost.photoBase64) }
        val isLiked = viewModel.currentUserId in latestPost.likedUids
        Dialog(
            onDismissRequest = { selectedPost = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = CarbonSurface,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .border(1.dp, ChromeOutline, RoundedCornerShape(22.dp))
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(
                            modifier = Modifier.clickable {
                                selectedPost = null
                                onOpenDriverProfile(latestPost.authorUid)
                            }
                        ) {
                            Text(latestPost.authorName, style = MaterialTheme.typography.titleSmall, color = TextPrimary, fontWeight = FontWeight.Bold)
                            if (latestPost.carLabel.isNotBlank()) {
                                Text(latestPost.carLabel, style = MaterialTheme.typography.labelSmall, color = AcidLime)
                            }
                        }
                        IconButton(onClick = { selectedPost = null }) {
                            Icon(Icons.Filled.Close, contentDescription = "Uždaryti", tint = TextPrimary)
                        }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = latestPost.caption.ifBlank { "Nuotrauka" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                        )
                    }
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.togglePostLike(latestPost) }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = "Patinka",
                                    tint = if (isLiked) RadarCrimson else TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${latestPost.likedUids.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isLiked) RadarCrimson else TextSecondary
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { commentsPost = latestPost }
                                    .padding(vertical = 4.dp, horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChatBubbleOutline,
                                    contentDescription = "Komentarai",
                                    tint = NitroCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${latestPost.commentCount} kom.",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NitroCyan
                                )
                            }
                        }
                        if (latestPost.caption.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            Text(latestPost.caption, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                }
            }
        }
    }

    commentsPost?.let { target ->
        val latest = allPosts.firstOrNull { it.id == target.id } ?: target
        PostCommentsBottomSheet(
            post = latest,
            viewModel = viewModel,
            onOpenDriverProfile = { uid ->
                commentsPost = null
                selectedPost = null
                onOpenDriverProfile(uid)
            },
            onDismiss = { commentsPost = null }
        )
    }
}

@Composable
private fun CarSpecTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, ChromeOutline, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFamily,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
