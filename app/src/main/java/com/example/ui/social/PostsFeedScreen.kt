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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CarPost
import com.example.data.ImageCompression
import com.example.data.PostVisibility
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel

@Composable
fun PostsFeedScreen(
    viewModel: TrasaViewModel,
    onOpenCreatePost: () -> Unit,
    onOpenDriverProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val posts by viewModel.posts.collectAsStateWithLifecycle()
    val users by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()

    var postPendingDelete by remember { mutableStateOf<CarPost?>(null) }
    var commentsPost by remember { mutableStateOf<CarPost?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltBlack)
            .statusBarsPadding()
    ) {
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Postai", style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
                        Text(
                            "Automobilių akimirkos iš visų vairuotojų ir draugų",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        color = AcidLime,
                        shape = CircleShape,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = onOpenCreatePost,
                            modifier = Modifier.testTag("posts_top_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = "Fotografuoti naują postą",
                                tint = OnAcidLime
                            )
                        }
                    }
                }
            }

            if (posts.isEmpty()) {
                item {
                    Surface(
                        color = CarbonSurface,
                        shape = RoundedCornerShape(22.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, ChromeOutline, RoundedCornerShape(22.dp))
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CameraAlt,
                                contentDescription = null,
                                tint = AcidLime,
                                modifier = Modifier.size(46.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Dar nėra įkeltų postų",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Nufotografuok savo arba pastebėtą automobilį ir pasidalink viešai arba su draugais!",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = onOpenCreatePost,
                                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                                modifier = Modifier.testTag("empty_create_post_button")
                            ) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Įkelti pirmą foto", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(posts, key = { it.id }) { post ->
                    val latestAuthor = if (post.authorUid == viewModel.currentUserId) {
                        myProfile
                    } else {
                        users.firstOrNull { it.userId == post.authorUid }
                    }
                    PostFeedCard(
                        post = post,
                        avatarBase64 = latestAuthor?.avatarBase64 ?: post.authorAvatarBase64,
                        isMine = post.authorUid == viewModel.currentUserId,
                        isLiked = viewModel.currentUserId in post.likedUids,
                        onAuthorClick = { onOpenDriverProfile(post.authorUid) },
                        onOpenDriverProfile = onOpenDriverProfile,
                        onToggleLike = { viewModel.togglePostLike(post) },
                        onOpenComments = { commentsPost = post },
                        onDeleteClick = { postPendingDelete = post }
                    )
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = onOpenCreatePost,
            containerColor = AcidLime,
            contentColor = OnAcidLime,
            icon = { Icon(Icons.Filled.CameraAlt, contentDescription = null) },
            text = { Text("Įkelti foto", fontWeight = FontWeight.Bold) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("create_post_fab")
        )
    }

    postPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { postPendingDelete = null },
            containerColor = CarbonSurface,
            title = { Text("Ištrinti postą?", color = TextPrimary) },
            text = { Text("Ar tikrai nori pašalinti šį postą iš srauto?", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePost(target.id)
                        postPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RadarCrimson, contentColor = Color.White)
                ) {
                    Text("Ištrinti", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { postPendingDelete = null }) {
                    Text("Atšaukti", color = TextSecondary)
                }
            }
        )
    }

    commentsPost?.let { target ->
        val latest = posts.firstOrNull { it.id == target.id } ?: target
        PostCommentsBottomSheet(
            post = latest,
            viewModel = viewModel,
            onOpenDriverProfile = { uid ->
                commentsPost = null
                onOpenDriverProfile(uid)
            },
            onDismiss = { commentsPost = null }
        )
    }
}

@Composable
private fun PostFeedCard(
    post: CarPost,
    avatarBase64: String?,
    isMine: Boolean,
    isLiked: Boolean,
    onAuthorClick: () -> Unit,
    onOpenDriverProfile: (String) -> Unit,
    onToggleLike: () -> Unit,
    onOpenComments: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val photoBmp = remember(post.photoBase64) { ImageCompression.decodeBase64ToImageBitmap(post.photoBase64) }
    val avatarBmp = remember(avatarBase64) { ImageCompression.decodeBase64ToImageBitmap(avatarBase64) }
    val visibility = post.visibilityEnum()
    val taggedDrivers = remember(post.taggedDriverLabels) { post.parsedTaggedDrivers() }

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ChromeOutline, RoundedCornerShape(22.dp))
            .testTag("post_card_${post.id}")
    ) {
        Column {
            // Author Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onAuthorClick() }
                ) {
                    DriverAvatarCircle(
                        avatarBitmap = avatarBmp,
                        displayName = post.authorName,
                        sizeDp = 40
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = post.authorName.ifBlank { "Vairuotojas" },
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (post.authorHandle.isNotBlank()) {
                            Text(
                                text = post.authorHandle,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (visibility == PostVisibility.PUBLIC) NitroCyan.copy(alpha = 0.14f) else AcidLime.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.border(
                            1.dp,
                            if (visibility == PostVisibility.PUBLIC) NitroCyan.copy(alpha = 0.5f) else AcidLime.copy(alpha = 0.5f),
                            RoundedCornerShape(10.dp)
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = if (visibility == PostVisibility.PUBLIC) Icons.Filled.Public else Icons.Filled.Group,
                                contentDescription = null,
                                tint = if (visibility == PostVisibility.PUBLIC) NitroCyan else AcidLime,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = visibility.badgeLt,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (visibility == PostVisibility.PUBLIC) NitroCyan else AcidLime
                            )
                        }
                    }
                    if (isMine) {
                        IconButton(onClick = onDeleteClick) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Ištrinti postą",
                                tint = RadarCrimson,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Photo
            if (photoBmp != null) {
                Image(
                    bitmap = photoBmp,
                    contentDescription = post.caption.ifBlank { post.carLabel.ifBlank { "Automobilio nuotrauka" } },
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(290.dp)
                        .background(AsphaltBlack)
                )
            }

            // Footer: Tagged Car, Tagged Drivers & Other Cars, Like Button, Caption
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (post.carLabel.isNotBlank()) {
                        Surface(
                            color = CarbonElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.border(1.dp, AcidLime.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DirectionsCar,
                                    contentDescription = null,
                                    tint = AcidLime,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = post.carLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AcidLime,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpenComments() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("comment_post_${post.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ChatBubbleOutline,
                                contentDescription = "Komentarai",
                                tint = NitroCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "${post.commentCount}",
                                style = MaterialTheme.typography.labelLarge,
                                color = NitroCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onToggleLike() }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("like_post_${post.id}")
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = "Patinka",
                                tint = if (isLiked) RadarCrimson else TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "${post.likedUids.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isLiked) RadarCrimson else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Tagged drivers & their cars badges
                if (taggedDrivers.isNotEmpty() || post.taggedCarLabels.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        taggedDrivers.forEach { (uid, label) ->
                            Surface(
                                color = NitroCyan.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .border(1.dp, NitroCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                    .clickable(enabled = uid != null) {
                                        uid?.let(onOpenDriverProfile)
                                    }
                                    .testTag("tagged_driver_chip_${uid ?: label}")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PersonAdd,
                                        contentDescription = null,
                                        tint = NitroCyan,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = NitroCyan,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        post.taggedCarLabels.forEach { carTag ->
                            Surface(
                                color = AcidLime.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .border(1.dp, AcidLime.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                                    .testTag("tagged_car_chip_$carTag")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DirectionsCar,
                                        contentDescription = null,
                                        tint = AcidLime,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = carTag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AcidLime,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                if (post.caption.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = post.caption,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Post creation flow:
 * 1) Launches in-app CameraX camera (with gallery fallback)
 * 2) Lets user pick visibility (Viešai / Tik draugams), photographed car, tagged drivers & their cars, and caption, then publishes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePostScreen(
    viewModel: TrasaViewModel,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val myCars by viewModel.myCars.collectAsStateWithLifecycle()
    val allUsers by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val acceptedFriends by viewModel.acceptedFriendUids.collectAsStateWithLifecycle()

    var capturedPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var visibility by remember { mutableStateOf(PostVisibility.PUBLIC) }

    // Car selection: specific carId from myCars, "CUSTOM", or "NONE"
    val defaultCar = myCars.firstOrNull { it.activeCar } ?: myCars.firstOrNull()
    var selectedCarMode by remember(defaultCar?.id) {
        mutableStateOf(defaultCar?.id ?: "CUSTOM")
    }
    var customCarName by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }

    // Tagging other drivers and their cars
    var taggedDriverUids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var taggedCarsSet by remember { mutableStateOf<Set<String>>(emptySet()) }
    var driverSearchQuery by remember { mutableStateOf("") }
    var customTaggedCarInput by remember { mutableStateOf("") }

    val otherDrivers = remember(allUsers, acceptedFriends, driverSearchQuery, viewModel.currentUserId) {
        val candidates = allUsers.filter { it.userId != viewModel.currentUserId }
            .sortedWith(
                compareByDescending<com.example.data.UserProfile> { it.userId in acceptedFriends }
                    .thenBy { it.displayName.lowercase() }
            )
        val q = driverSearchQuery.trim()
        if (q.isEmpty()) {
            candidates
        } else {
            candidates.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.handle.contains(q, ignoreCase = true) ||
                    it.activeCarName.contains(q, ignoreCase = true)
            }
        }
    }

    val readyPhoto = capturedPhotoBase64
    if (readyPhoto == null) {
        InAppCameraCaptureScreen(
            title = "Naujas postas",
            subtitle = "Nufotografuok automobilį",
            onPhotoCaptured = { capturedPhotoBase64 = it },
            onClose = onBack
        )
        return
    }

    val previewBmp = remember(readyPhoto) { ImageCompression.decodeBase64ToImageBitmap(readyPhoto) }

    Scaffold(
        containerColor = AsphaltBlack,
        topBar = {
            TopAppBar(
                title = { Text("Skelbti postą", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("create_post_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CarbonSurface)
            )
        }
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            // Captured Photo Preview with Retake button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(240.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(CarbonElevated)
                    .border(1.dp, ChromeOutline, RoundedCornerShape(18.dp))
            ) {
                if (previewBmp != null) {
                    Image(
                        bitmap = previewBmp,
                        contentDescription = "Nufotografuota nuotrauka",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Surface(
                    color = AsphaltBlack.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .clickable { capturedPhotoBase64 = null }
                        .testTag("post_retake_photo_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = AcidLime, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Perfotografuoti", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }
            }

            // Visibility Selector: Public vs Friends Only
            Text("Kas matys šį postą?", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                PostVisibility.entries.forEach { option ->
                    val selected = visibility == option
                    val accent = if (option == PostVisibility.PUBLIC) NitroCyan else AcidLime
                    Surface(
                        color = if (selected) accent.copy(alpha = 0.18f) else CarbonElevated,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) accent else ChromeOutline,
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { visibility = option }
                            .testTag("post_visibility_${option.name}")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)
                        ) {
                            Icon(
                                imageVector = if (option == PostVisibility.PUBLIC) Icons.Filled.Public else Icons.Filled.Group,
                                contentDescription = null,
                                tint = if (selected) accent else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = option.labelLt,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) accent else TextPrimary,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }

            // Car Selector: Which car was photographed?
            Text("Kokį savo automobilį fotografavai?", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                myCars.forEach { car ->
                    val label = "${car.fullTitle} • ${car.powerKw} kW"
                    FilterChip(
                        selected = selectedCarMode == car.id,
                        onClick = { selectedCarMode = car.id },
                        label = { Text(label) },
                        leadingIcon = {
                            Icon(Icons.Filled.DirectionsCar, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AcidLime,
                            selectedLabelColor = OnAcidLime,
                            selectedLeadingIconColor = OnAcidLime
                        )
                    )
                }
                FilterChip(
                    selected = selectedCarMode == "CUSTOM",
                    onClick = { selectedCarMode = "CUSTOM" },
                    label = { Text("Kitas automobilis") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NitroCyan,
                        selectedLabelColor = AsphaltBlack
                    )
                )
                FilterChip(
                    selected = selectedCarMode == "NONE",
                    onClick = { selectedCarMode = "NONE" },
                    label = { Text("Be automobilio") }
                )
            }

            if (selectedCarMode == "CUSTOM") {
                OutlinedTextField(
                    value = customCarName,
                    onValueChange = { customCarName = it.take(80) },
                    label = { Text("Automobilio pavadinimas (pvz., Porsche 911 GT3)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("post_custom_car_input")
                )
            }

            // Tagging Other Drivers & Their Cars section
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
                        Icon(
                            imageVector = Icons.Filled.PersonAdd,
                            contentDescription = null,
                            tint = NitroCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Pažymėti kitus vairuotojus ir jų automobilius",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedTextField(
                        value = driverSearchQuery,
                        onValueChange = { driverSearchQuery = it.take(50) },
                        label = { Text("Ieškoti vairuotojo arba automobilio (@handle, vardas)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("post_tag_driver_search_input")
                    )

                    if (otherDrivers.isNotEmpty()) {
                        Text(
                            text = "Vairuotojai (pasirinkus automatiškai galima pažymėti ir jų auto):",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            otherDrivers.take(25).forEach { driver ->
                                val isTagged = driver.userId in taggedDriverUids
                                val driverCarMakeModel = driver.activeCarName.substringBefore("•").trim()
                                val carTagForDriver = if (driverCarMakeModel.isNotBlank()) {
                                    "$driverCarMakeModel (${driver.displayName})"
                                } else ""

                                FilterChip(
                                    selected = isTagged,
                                    onClick = {
                                        if (isTagged) {
                                            taggedDriverUids = taggedDriverUids - driver.userId
                                        } else if (taggedDriverUids.size < 10) {
                                            taggedDriverUids = taggedDriverUids + driver.userId
                                            if (carTagForDriver.isNotBlank() && taggedCarsSet.size < 10) {
                                                taggedCarsSet = taggedCarsSet + carTagForDriver
                                            }
                                        }
                                    },
                                    label = {
                                        val handlePart = driver.handle.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                                        Text("${driver.displayName}$handlePart")
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.PersonAdd,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = NitroCyan,
                                        selectedLabelColor = AsphaltBlack,
                                        selectedLeadingIconColor = AsphaltBlack
                                    ),
                                    modifier = Modifier.testTag("tag_driver_option_${driver.userId}")
                                )
                            }
                        }

                        // Quick chips for other drivers' cars
                        val driversWithCars = otherDrivers.filter { it.activeCarName.isNotBlank() }.take(25)
                        if (driversWithCars.isNotEmpty()) {
                            Text(
                                text = "Kitų vairuotojų automobiliai:",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                driversWithCars.forEach { driver ->
                                    val cleanCar = driver.activeCarName.substringBefore("•").trim()
                                    val tagLabel = "$cleanCar (${driver.displayName})"
                                    val isCarTagged = tagLabel in taggedCarsSet
                                    FilterChip(
                                        selected = isCarTagged,
                                        onClick = {
                                            if (isCarTagged) {
                                                taggedCarsSet = taggedCarsSet - tagLabel
                                            } else if (taggedCarsSet.size < 10) {
                                                taggedCarsSet = taggedCarsSet + tagLabel
                                            }
                                        },
                                        label = { Text(tagLabel) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.DirectionsCar,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AcidLime,
                                            selectedLabelColor = OnAcidLime,
                                            selectedLeadingIconColor = OnAcidLime
                                        ),
                                        modifier = Modifier.testTag("tag_driver_car_option_${driver.userId}")
                                    )
                                }
                            }
                        }
                    }

                    // Custom car tag input (e.g., if a friend has another car or a spotted car)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = customTaggedCarInput,
                            onValueChange = { customTaggedCarInput = it.take(70) },
                            label = { Text("Pridėti kitą pažymėtą auto (pvz., BMW M3 E92)") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("post_custom_tagged_car_input")
                        )
                        Surface(
                            color = if (customTaggedCarInput.isNotBlank()) AcidLime else CarbonElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(48.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val trimmed = customTaggedCarInput.trim()
                                    if (trimmed.isNotBlank() && taggedCarsSet.size < 10) {
                                        taggedCarsSet = taggedCarsSet + trimmed
                                        customTaggedCarInput = ""
                                    }
                                },
                                enabled = customTaggedCarInput.isNotBlank(),
                                modifier = Modifier.testTag("add_custom_tagged_car_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = "Pridėti pažymėtą automobilį",
                                    tint = if (customTaggedCarInput.isNotBlank()) OnAcidLime else TextSecondary
                                )
                            }
                        }
                    }

                    // Currently selected tags summary
                    if (taggedDriverUids.isNotEmpty() || taggedCarsSet.isNotEmpty()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                        ) {
                            taggedDriverUids.forEach { uid ->
                                val u = allUsers.firstOrNull { it.userId == uid }
                                val nameLabel = u?.displayName ?: uid
                                Surface(
                                    color = NitroCyan.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .border(1.dp, NitroCyan, RoundedCornerShape(10.dp))
                                        .clickable { taggedDriverUids = taggedDriverUids - uid }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "@$nameLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = NitroCyan,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Pašalinti",
                                            tint = NitroCyan,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                            taggedCarsSet.forEach { carTag ->
                                Surface(
                                    color = AcidLime.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .border(1.dp, AcidLime, RoundedCornerShape(10.dp))
                                        .clickable { taggedCarsSet = taggedCarsSet - carTag }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.DirectionsCar,
                                            contentDescription = null,
                                            tint = AcidLime,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = carTag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AcidLime,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Pašalinti",
                                            tint = AcidLime,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = caption,
                onValueChange = { caption = it.take(300) },
                label = { Text("Aprašymas (nebūtina)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("post_caption_input")
            )

            Spacer(Modifier.height(4.dp))

            Button(
                onClick = {
                    val chosenGarageCar = myCars.firstOrNull { it.id == selectedCarMode }
                    val carId = chosenGarageCar?.id ?: ""
                    val carLabel = when {
                        chosenGarageCar != null -> "${chosenGarageCar.fullTitle} • ${chosenGarageCar.powerKw} kW"
                        selectedCarMode == "CUSTOM" -> customCarName.trim()
                        else -> ""
                    }
                    val driverUidList = taggedDriverUids.toList().take(10)
                    val driverLabelsList = driverUidList.mapNotNull { uid ->
                        val u = allUsers.firstOrNull { it.userId == uid } ?: return@mapNotNull null
                        val handleSuffix = u.handle.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                        "${u.userId}|${u.displayName}$handleSuffix"
                    }
                    viewModel.createPost(
                        photoBase64 = readyPhoto,
                        caption = caption,
                        carId = carId,
                        carLabel = carLabel,
                        visibility = visibility,
                        taggedDriverUids = driverUidList,
                        taggedDriverLabels = driverLabelsList,
                        taggedCarLabels = taggedCarsSet.toList().take(10)
                    )
                    onBack()
                },
                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("publish_post_button")
            ) {
                Text("Skelbti postą", fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun DriverAvatarCircle(
    avatarBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    displayName: String,
    sizeDp: Int,
    borderColor: Color = NitroCyan,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(CarbonElevated)
            .border(2.dp, borderColor, CircleShape)
    ) {
        if (avatarBitmap != null) {
            Image(
                bitmap = avatarBitmap,
                contentDescription = displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val initial = displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "T"
            Text(
                text = initial,
                style = if (sizeDp >= 64) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                color = borderColor,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

/**
 * Reusable real-time Post Comments bottom sheet shared across PostsFeedScreen, DriverProfileScreen, and CarDetailScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostCommentsBottomSheet(
    post: CarPost,
    viewModel: TrasaViewModel,
    onOpenDriverProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val comments by remember(post.id, post.visibility) {
        viewModel.observePostComments(post)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val users by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val myProfile by viewModel.myProfile.collectAsStateWithLifecycle()

    var commentDraft by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CarbonSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "Komentarai (${comments.size})",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
            if (post.carLabel.isNotBlank()) {
                Text(
                    text = post.carLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = AcidLime
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = ChromeOutline)

            if (comments.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                ) {
                    Text(
                        text = "Dar nėra komentarų. Parašyk pirmą!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                ) {
                    items(comments, key = { it.id }) { comment ->
                        val authorProfile = if (comment.authorUid == viewModel.currentUserId) {
                            myProfile
                        } else {
                            users.firstOrNull { it.userId == comment.authorUid }
                        }
                        val avatarBmp = remember(authorProfile?.avatarBase64, comment.authorAvatarBase64) {
                            ImageCompression.decodeBase64ToImageBitmap(
                                authorProfile?.avatarBase64 ?: comment.authorAvatarBase64
                            )
                        }
                        val canDelete = comment.authorUid == viewModel.currentUserId ||
                            post.authorUid == viewModel.currentUserId

                        Row(
                            verticalAlignment = Alignment.Top,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DriverAvatarCircle(
                                avatarBitmap = avatarBmp,
                                displayName = comment.authorName,
                                sizeDp = 34,
                                modifier = Modifier.clickable { onOpenDriverProfile(comment.authorUid) }
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.clickable { onOpenDriverProfile(comment.authorUid) }
                                ) {
                                    Text(
                                        text = comment.authorName.ifBlank { "Vairuotojas" },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (comment.authorHandle.isNotBlank()) {
                                        Text(
                                            text = comment.authorHandle,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = comment.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }
                            if (canDelete) {
                                IconButton(
                                    onClick = { viewModel.deletePostComment(post, comment.id) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = "Ištrinti komentarą",
                                        tint = RadarCrimson,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = ChromeOutline)
            Spacer(Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it.take(300) },
                    placeholder = { Text("Parašyti komentarą…") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("post_comment_input")
                )
                Surface(
                    color = if (commentDraft.isNotBlank()) AcidLime else CarbonElevated,
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    IconButton(
                        onClick = {
                            if (commentDraft.isNotBlank()) {
                                viewModel.addPostComment(post, commentDraft)
                                commentDraft = ""
                            }
                        },
                        enabled = commentDraft.isNotBlank(),
                        modifier = Modifier.testTag("send_post_comment_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Siųsti komentarą",
                            tint = if (commentDraft.isNotBlank()) OnAcidLime else TextSecondary
                        )
                    }
                }
            }
        }
    }
}
