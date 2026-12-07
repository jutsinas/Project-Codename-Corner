package com.example.ui.social

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.example.data.PresenceStatus
import com.example.ui.map.parseHexColor
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel

/**
 * Instagram-inspired Driver Profile screen displaying:
 * - Circular profile avatar + Posts / Cars / Power (kW) stats
 * - Live presence badge, bio, Chat / Locate actions
 * - Horizontal Cars showcase with kW, structured modifications, and description
 * - 3-column square photo grid of the driver's visible posts
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DriverProfileScreen(
    targetUid: String,
    viewModel: TrasaViewModel,
    onBack: () -> Unit,
    onOpenFriendChat: (String, String) -> Unit,
    onOpenCarDetail: (GarageCar, String) -> Unit,
    onOpenDriverProfile: (String) -> Unit,
    onShowOnMap: (Double, Double) -> Unit
) {
    BackHandler { onBack() }

    val myUid = viewModel.currentUserId
    val isMe = targetUid == myUid

    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()
    val discoverableUsers by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val myCars by viewModel.myCars.collectAsStateWithLifecycle()
    val otherCars by remember(targetUid) { viewModel.observeFriendCars(targetUid) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val locations by viewModel.locations.collectAsStateWithLifecycle()
    val friendships by viewModel.friendships.collectAsStateWithLifecycle()
    val allPosts by viewModel.posts.collectAsStateWithLifecycle()

    val profile = if (isMe) myProfile else discoverableUsers.firstOrNull { it.userId == targetUid }
    val cars = if (isMe) myCars else otherCars
    val driverPosts = remember(allPosts, targetUid) { allPosts.filter { it.authorUid == targetUid } }
    val location = locations.firstOrNull { it.userId == targetUid }
    val friendship = friendships.firstOrNull { it.otherUid(myUid) == targetUid }
    val isAcceptedFriend = friendship?.accepted == true

    val displayName = profile?.displayName?.ifBlank { location?.displayName ?: "Vairuotojas" }
        ?: location?.displayName
        ?: "Vairuotojas"
    val handle = profile?.handle?.ifBlank { location?.handle.orEmpty() } ?: location?.handle.orEmpty()
    val avatarBmp = remember(profile?.avatarBase64) { ImageCompression.decodeBase64ToImageBitmap(profile?.avatarBase64) }
    val activeCar = cars.firstOrNull { it.activeCar } ?: cars.firstOrNull()
    val topPowerKw = activeCar?.powerKw ?: profile?.activeCarPowerKw ?: location?.carPowerKw ?: 0
    val accentColor = parseHexColor(activeCar?.colorHex ?: profile?.activeCarColorHex ?: "#CCFF00", AcidLime)

    var selectedPost by remember { mutableStateOf<CarPost?>(null) }
    var commentsPost by remember { mutableStateOf<CarPost?>(null) }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = handle.ifBlank { displayName },
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("driver_profile_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 1. Instagram-Style Header: Avatar + Stats + Bio + Action Buttons
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DriverAvatarCircle(
                            avatarBitmap = avatarBmp,
                            displayName = displayName,
                            sizeDp = 84,
                            borderColor = accentColor
                        )
                        Spacer(Modifier.width(18.dp))
                        Row(
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            modifier = Modifier.weight(1f)
                        ) {
                            ProfileStatColumn(value = "${driverPosts.size}", label = "Postai")
                            ProfileStatColumn(value = "${cars.size}", label = "Automob.")
                            ProfileStatColumn(
                                value = if (topPowerKw > 0) "$topPowerKw" else "–",
                                label = "kW"
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                        fontWeight = FontWeight.Bold
                    )

                    if (location != null && (isAcceptedFriend || isMe)) {
                        Spacer(Modifier.height(4.dp))
                        val statusColor = when (location.statusEnum()) {
                            PresenceStatus.DRIVING -> AcidLime
                            PresenceStatus.AT_SPOT -> NitroCyan
                            else -> TextSecondary
                        }
                        Text(
                            text = location.formattedStatusLt(),
                            style = MaterialTheme.typography.labelMedium,
                            color = statusColor,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (!profile?.bio.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = profile!!.bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }

                    // Action Buttons Row
                    if (!isMe) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isAcceptedFriend) {
                                Button(
                                    onClick = { onOpenFriendChat(targetUid, displayName) },
                                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_chat_button")
                                ) {
                                    Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Rašyti žinutę", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (location != null && location.sharingActive) {
                                            onShowOnMap(location.latitude, location.longitude)
                                        }
                                    },
                                    enabled = location != null && location.sharingActive,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("profile_locate_button")
                                ) {
                                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Žemėlapyje")
                                }
                            } else if (friendship == null && profile != null) {
                                Button(
                                    onClick = { viewModel.sendFriendRequest(profile) },
                                    colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pridėti į draugus", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = {},
                                    enabled = false,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Kvietimas išsiųstas")
                                }
                            }
                        }
                    }
                }
            }

            // 2. Cars Showcase Section
            item {
                Column(modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = AcidLime, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Automobiliai (${cars.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    }
                    if (cars.isEmpty()) {
                        Text(
                            text = "Automobilių garaže dar nepridėta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    } else {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp)
                        ) {
                            cars.forEach { car ->
                                ProfileCarShowcaseCard(
                                    car = car,
                                    onClick = { onOpenCarDetail(car, displayName) }
                                )
                            }
                        }
                    }
                }
            }

            // 3. Instagram-Style Photo Grid Divider & Header
            item {
                HorizontalDivider(color = ChromeOutline)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp)
                ) {
                    Icon(Icons.Filled.GridOn, contentDescription = null, tint = AcidLime, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "NUOTRAUKOS",
                        style = MaterialTheme.typography.labelMedium,
                        color = AcidLime,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 4. 3-Column Instagram Square Photo Grid
            if (driverPosts.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp, horizontal = 24.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Nuotraukų dar nėra", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Kai $displayName įkels postų, jie pasirodys čia.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                val rows = driverPosts.chunked(3)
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
                                    .testTag("profile_grid_post_${post.id}")
                            ) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = post.carLabel.ifBlank { "Nuotrauka" },
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                if (post.carLabel.isNotBlank()) {
                                    Surface(
                                        color = AsphaltBlack.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(5.dp)
                                    ) {
                                        Text(
                                            text = post.carLabel.take(14),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AcidLime,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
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

    // Full Post Preview Dialog when tapping a square grid photo
    selectedPost?.let { post ->
        val latestPost = allPosts.firstOrNull { it.id == post.id } ?: post
        val bmp = remember(latestPost.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(latestPost.photoBase64) }
        val isLiked = myUid in latestPost.likedUids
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
                        Column {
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
                            contentDescription = latestPost.caption.ifBlank { "Posto nuotrauka" },
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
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
                                    text = "${latestPost.likedUids.size} patinka",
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
                if (uid != targetUid) onOpenDriverProfile(uid)
            },
            onDismiss = { commentsPost = null }
        )
    }
}

@Composable
private fun ProfileStatColumn(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = JetBrainsMonoFamily,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileCarShowcaseCard(
    car: GarageCar,
    onClick: () -> Unit
) {
    val bmp = remember(car.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(car.photoBase64) }
    val carColor = parseHexColor(car.colorHex, AcidLime)

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .width(268.dp)
            .border(1.dp, if (car.activeCar) AcidLime else ChromeOutline, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("profile_car_card_${car.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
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
                            Brush.verticalGradient(listOf(Color.Transparent, AsphaltBlack.copy(alpha = 0.85f)))
                        )
                )
                Surface(
                    color = AsphaltBlack.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .border(1.dp, carColor, RoundedCornerShape(8.dp))
                ) {
                    val badgeText = if (car.engineDisplacement.isNotBlank()) {
                        "${car.engineDisplacement} • ${car.powerKw} kW"
                    } else {
                        "${car.powerKw} kW"
                    }
                    Text(
                        text = badgeText,
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        color = carColor,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp)
                ) {
                    Text(car.fullTitle, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        "${car.year} • ${CarBodyStyle.fromRaw(car.bodyStyle).labelLt} • Spausk plačiau ›",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            if (car.modItems.isNotEmpty() || car.modsSummary.isNotBlank()) {
                Column(modifier = Modifier.padding(10.dp)) {
                    if (car.modItems.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            car.modItems.take(5).forEach { mod ->
                                Surface(
                                    color = CarbonElevated,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.border(1.dp, NitroCyan.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    ) {
                                        Icon(Icons.Filled.Build, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(11.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(mod, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                    if (car.modsSummary.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = car.modsSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
