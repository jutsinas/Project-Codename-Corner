package com.example.ui.social

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.DriverLocation
import com.example.data.ImageCompression
import com.example.data.PresenceStatus
import com.example.telemetry.TrasaNotificationHelper
import com.example.ui.map.parseHexColor
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.NitroCyan
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.OnSoftNotificationYellow
import com.example.ui.theme.RadarCrimson
import com.example.ui.theme.SoftNotificationYellow
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.TrasaViewModel

@Composable
fun FriendsScreen(
    viewModel: TrasaViewModel,
    onShowFriendOnMap: (Double, Double) -> Unit,
    onOpenFriendChat: (String, String) -> Unit,
    onOpenDriverProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val friendships by viewModel.friendships.collectAsStateWithLifecycle()
    val discoverableUsers by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val locations by viewModel.locations.collectAsStateWithLifecycle()
    val chatRooms by viewModel.chatRooms.collectAsStateWithLifecycle()
    val unreadByFriendUid by TrasaNotificationHelper.unreadByFriendUid.collectAsStateWithLifecycle()
    val totalUnreadMessages by TrasaNotificationHelper.totalUnreadMessages.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }

    val myUid = viewModel.currentUserId
    val incomingRequests = friendships.filter { !it.accepted && it.recipientUid == myUid }
    val acceptedFriends = remember(friendships, unreadByFriendUid, myUid) {
        friendships
            .filter { it.accepted }
            .sortedByDescending { unreadByFriendUid[it.otherUid(myUid)] ?: 0 }
    }
    val allRelatedUids = friendships.map { it.otherUid(myUid) }.toSet() + myUid

    val searchResults = remember(searchQuery, discoverableUsers, allRelatedUids) {
        val q = searchQuery.trim().lowercase()
        discoverableUsers.filter { user ->
            user.userId !in allRelatedUids &&
                (q.isEmpty() || user.displayName.lowercase().contains(q) || user.handle.lowercase().contains(q))
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltBlack)
            .statusBarsPadding()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Draugai ir Ekipažas", style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
                if (totalUnreadMessages > 0) {
                    Surface(
                        color = SoftNotificationYellow,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Neperskaityta: $totalUnreadMessages",
                            style = MaterialTheme.typography.labelMedium,
                            color = OnSoftNotificationYellow,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            Text(
                "Peržiūrėk draugų profilius, automobilius, nuotraukas ir gyvą būseną kelyje.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextSecondary) },
                placeholder = { Text("Ieškoti vairuotojų pagal vardą ar @slapyvardį") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("friend_search_input")
            )
        }

        // Incoming friend requests
        if (incomingRequests.isNotEmpty()) {
            item {
                Text("Nauji kvietimai (${incomingRequests.size})", style = MaterialTheme.typography.titleMedium, color = AcidLime)
            }
            items(incomingRequests, key = { it.id }) { req ->
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AcidLime.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenDriverProfile(req.requesterUid) }
                        ) {
                            Text(req.requesterName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("Nori matyti vienas kito lokaciją", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            IconButton(onClick = { viewModel.removeFriendship(req.id) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Atmesti", tint = RadarCrimson)
                            }
                            Button(
                                onClick = { viewModel.acceptFriendRequest(req) },
                                colors = ButtonDefaults.buttonColors(containerColor = AcidLime, contentColor = OnAcidLime),
                                modifier = Modifier.testTag("accept_friend_${req.id}")
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Priimti", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Accepted friends list
        item {
            Text("Mano draugai (${acceptedFriends.size})", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        }

        if (acceptedFriends.isEmpty()) {
            item {
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(Icons.Filled.DirectionsCar, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(40.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Dar neturi pridėtų draugų", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Surask draugus apačioje ir išsiųsk kvietimą - tik patvirtinti draugai matys tavo lokaciją.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(acceptedFriends, key = { it.id }) { friendship ->
                val friendUid = friendship.otherUid(myUid)
                val friendName = friendship.otherName(myUid)
                val loc = locations.firstOrNull { it.userId == friendUid }
                val profile = discoverableUsers.firstOrNull { it.userId == friendUid }
                val unreadCount = unreadByFriendUid[friendUid] ?: 0
                val room = chatRooms.firstOrNull { friendUid in it.memberUids && myUid in it.memberUids }

                FriendStatusCard(
                    friendName = profile?.displayName ?: friendName,
                    handle = profile?.handle ?: loc?.handle.orEmpty(),
                    avatarBase64 = profile?.avatarBase64,
                    location = loc,
                    fallbackCarName = profile?.activeCarName.orEmpty(),
                    fallbackPowerKw = profile?.activeCarPowerKw ?: 0,
                    unreadCount = unreadCount,
                    lastMessagePreview = room?.lastMessageText.orEmpty(),
                    onLocate = {
                        if (loc != null && loc.sharingActive) {
                            onShowFriendOnMap(loc.latitude, loc.longitude)
                        }
                    },
                    onOpenProfile = { onOpenDriverProfile(friendUid) },
                    onOpenChat = { onOpenFriendChat(friendUid, profile?.displayName ?: friendName) }
                )
            }
        }

        // Discoverable drivers to add
        if (searchResults.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("Rasti vairuotojai (${searchResults.size})", style = MaterialTheme.typography.titleMedium, color = TextSecondary)
            }
            items(searchResults, key = { it.userId }) { user ->
                val userAvatar = remember(user.avatarBase64) { ImageCompression.decodeBase64ToImageBitmap(user.avatarBase64) }
                Surface(
                    color = CarbonSurface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, ChromeOutline, RoundedCornerShape(16.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onOpenDriverProfile(user.userId) }
                        ) {
                            DriverAvatarCircle(
                                avatarBitmap = userAvatar,
                                displayName = user.displayName,
                                sizeDp = 42,
                                borderColor = parseHexColor(user.activeCarColorHex, NitroCyan)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(user.displayName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    buildString {
                                        append(user.handle)
                                        if (user.activeCarName.isNotBlank()) {
                                            append(" • ${user.activeCarName}")
                                            if (user.activeCarPowerKw > 0) append(" (${user.activeCarPowerKw} kW)")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.sendFriendRequest(user) },
                            modifier = Modifier.testTag("add_friend_${user.userId}")
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pridėti")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendStatusCard(
    friendName: String,
    handle: String,
    avatarBase64: String?,
    location: DriverLocation?,
    fallbackCarName: String,
    fallbackPowerKw: Int,
    unreadCount: Int,
    lastMessagePreview: String,
    onLocate: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenChat: () -> Unit
) {
    val statusColor = when (location?.statusEnum()) {
        PresenceStatus.DRIVING -> AcidLime
        PresenceStatus.AT_SPOT -> NitroCyan
        else -> TextSecondary
    }
    val statusText = location?.formattedStatusLt() ?: "Garaže"
    val carTitle = location?.carName?.ifBlank { fallbackCarName } ?: fallbackCarName
    val powerKw = location?.carPowerKw?.takeIf { it > 0 } ?: fallbackPowerKw
    val avatarBmp = remember(avatarBase64) { ImageCompression.decodeBase64ToImageBitmap(avatarBase64) }
    val ringColor = parseHexColor(location?.carColorHex ?: "#00E5FF", NitroCyan)

    Surface(
        color = CarbonSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (unreadCount > 0) 1.5.dp else 1.dp,
                color = if (unreadCount > 0) SoftNotificationYellow.copy(alpha = 0.75f) else ChromeOutline,
                shape = RoundedCornerShape(20.dp)
            )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenProfile() }
            ) {
                DriverAvatarCircle(
                    avatarBitmap = avatarBmp,
                    displayName = friendName,
                    sizeDp = 48,
                    borderColor = if (unreadCount > 0) SoftNotificationYellow else ringColor
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(friendName, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        if (handle.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(handle, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                        if (unreadCount > 0) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SoftNotificationYellow)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "$unreadCount nauj.",
                                    color = OnSoftNotificationYellow,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )
                    if (carTitle.isNotBlank()) {
                        Text(
                            text = carTitle + if (powerKw > 0) " • $powerKw kW" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (unreadCount > 0 && lastMessagePreview.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Žinutė: $lastMessagePreview",
                            style = MaterialTheme.typography.bodySmall,
                            color = SoftNotificationYellow,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onOpenProfile,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Profilis", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onLocate,
                    enabled = location != null && location.sharingActive,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Žemėlapis", style = MaterialTheme.typography.labelMedium)
                }
                Button(
                    onClick = onOpenChat,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (unreadCount > 0) SoftNotificationYellow else AcidLime,
                        contentColor = if (unreadCount > 0) OnSoftNotificationYellow else OnAcidLime
                    ),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (unreadCount > 0) "Chat ($unreadCount)" else "Chat",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun FriendChatScreen(
    friendUid: String,
    friendName: String,
    viewModel: TrasaViewModel,
    onBack: () -> Unit,
    onOpenDriverProfile: (String) -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val messages by remember(friendUid) { viewModel.observeMessages(friendUid) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val discoverableUsers by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val friendProfile = discoverableUsers.firstOrNull { it.userId == friendUid }
    val friendAvatarBmp = remember(friendProfile?.avatarBase64) {
        ImageCompression.decodeBase64ToImageBitmap(friendProfile?.avatarBase64)
    }

    DisposableEffect(friendUid) {
        TrasaNotificationHelper.activeOpenChatFriendUid = friendUid
        TrasaNotificationHelper.markChatRoomRead(context, viewModel.currentUserId, friendUid)
        onDispose {
            if (TrasaNotificationHelper.activeOpenChatFriendUid == friendUid) {
                TrasaNotificationHelper.activeOpenChatFriendUid = null
            }
        }
    }

    var inputText by remember { mutableStateOf("") }
    var pendingPhotoBase64 by remember { mutableStateOf<String?>(null) }
    var showInAppCamera by remember { mutableStateOf(false) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingPhotoBase64 = ImageCompression.compressUriToBase64(context, uri)
        }
    }

    if (showInAppCamera) {
        InAppCameraCaptureScreen(
            title = "Foto • $friendName",
            subtitle = "Nufotografuok ir išsiųsk į pokalbį",
            onPhotoCaptured = { base64 ->
                pendingPhotoBase64 = base64
                showInAppCamera = false
            },
            onClose = { showInAppCamera = false }
        )
        return
    }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, friendUid) {
        TrasaNotificationHelper.markChatRoomRead(context, viewModel.currentUserId, friendUid)
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AsphaltBlack)
            .statusBarsPadding()
            .imePadding()
    ) {
        // Clean Chat Top Bar (no streaks)
        Surface(color = CarbonSurface, tonalElevation = 4.dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atgal", tint = TextPrimary)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onOpenDriverProfile(friendUid) }
                ) {
                    DriverAvatarCircle(
                        avatarBitmap = friendAvatarBmp,
                        displayName = friendName,
                        sizeDp = 38,
                        borderColor = AcidLime
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(friendName, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("Spustelėk norėdamas matyti profilį", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                }
            }
        }

        // Messages list
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp)
                    ) {
                        Icon(Icons.Filled.Chat, contentDescription = null, tint = NitroCyan, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("Pradėk pokalbį su $friendName", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "Rašyk žinutę arba pasidalink nuotrauka tiesiai iš kelio.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    val isMine = msg.senderUid == viewModel.currentUserId
                    val photoBmp = remember(msg.photoBase64) {
                        ImageCompression.decodeBase64ToImageBitmap(msg.photoBase64)
                    }
                    Row(
                        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Surface(
                            color = if (isMine) AcidLime.copy(alpha = 0.18f) else CarbonElevated,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .widthIn(max = 285.dp)
                                .border(
                                    1.dp,
                                    if (isMine) AcidLime.copy(alpha = 0.45f) else ChromeOutline,
                                    RoundedCornerShape(18.dp)
                                )
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                if (photoBmp != null) {
                                    Image(
                                        bitmap = photoBmp,
                                        contentDescription = "Pokalbio nuotrauka",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(190.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                if (msg.text.isNotBlank()) {
                                    Spacer(Modifier.height(if (photoBmp != null) 6.dp else 0.dp))
                                    Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick driver presets
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            listOf("Kur esi?", "Atsargiai, policija priekyje!", "Aš jau spote!", "Atvažiuoju!").forEach { quick ->
                Surface(
                    color = CarbonElevated,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .border(1.dp, ChromeOutline, RoundedCornerShape(14.dp))
                        .clickable {
                            viewModel.sendChatMessage(friendUid, quick, null)
                        }
                ) {
                    Text(
                        text = quick,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Pending Photo preview
        pendingPhotoBase64?.let { b64 ->
            val preview = remember(b64) { ImageCompression.decodeBase64ToImageBitmap(b64) }
            if (preview != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CarbonSurface)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Image(
                        bitmap = preview,
                        contentDescription = "Paruošta nuotrauka",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.5.dp, NitroCyan, RoundedCornerShape(10.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Nuotrauka paruošta siuntimui", style = MaterialTheme.typography.bodySmall, color = NitroCyan, modifier = Modifier.weight(1f))
                    IconButton(onClick = { pendingPhotoBase64 = null }) {
                        Icon(Icons.Filled.Close, contentDescription = "Pašalinti nuotrauką", tint = TextSecondary)
                    }
                }
            }
        }

        // Composer Row
        Surface(color = CarbonSurface) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                IconButton(
                    onClick = { showInAppCamera = true },
                    modifier = Modifier.testTag("chat_camera_button")
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = "Nufotografuoti", tint = AcidLime)
                }
                IconButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("chat_gallery_button")
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = "Pasirinkti nuotrauką", tint = NitroCyan)
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it.take(400) },
                    placeholder = { Text("Rašyti žinutę…") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                Spacer(Modifier.width(6.dp))
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank() || pendingPhotoBase64 != null) {
                            viewModel.sendChatMessage(friendUid, inputText, pendingPhotoBase64)
                            inputText = ""
                            pendingPhotoBase64 = null
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(AcidLime)
                        .testTag("chat_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Siųsti", tint = OnAcidLime)
                }
            }
        }
    }
}
