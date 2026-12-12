package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Garage
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.authStateFlow
import com.example.auth.signOut
import com.example.data.DriveMode
import com.example.data.GarageCar
import com.example.data.TrasaRepository
import com.example.telemetry.LocationTracker
import com.example.telemetry.TrasaNotificationHelper
import com.example.ui.admin.AdminPanelScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.garage.CarDetailScreen
import com.example.ui.garage.CarEditorScreen
import com.example.ui.garage.GarageScreen
import com.example.ui.garage.ProfileEditorScreen
import com.example.ui.map.MapRadarScreen
import com.example.ui.meets.CreateMeetScreen
import com.example.ui.meets.MeetsScreen
import com.example.ui.social.CreatePostScreen
import com.example.ui.social.DriverProfileScreen
import com.example.ui.social.FriendChatScreen
import com.example.ui.social.FriendsScreen
import com.example.ui.social.PostsFeedScreen
import com.example.ui.theme.AcidLime
import com.example.ui.theme.AsphaltBlack
import com.example.ui.theme.CarbonElevated
import com.example.ui.theme.CarbonSurface
import com.example.ui.theme.ChromeOutline
import com.example.ui.theme.OnAcidLime
import com.example.ui.theme.OnSoftNotificationYellow
import com.example.ui.theme.SoftNotificationYellow
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TrasaTheme
import com.example.viewmodel.TrasaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class TrasaTab(val labelLt: String, val icon: ImageVector, val testTag: String) {
    MAP("Žemėlapis", Icons.Filled.Map, "nav_tab_map"),
    FRIENDS("Draugai", Icons.Filled.People, "nav_tab_friends"),
    POSTS("Postai", Icons.Filled.PhotoLibrary, "nav_tab_posts"),
    MEETS("Meets", Icons.Filled.Flag, "nav_tab_meets"),
    GARAGE("Garažas", Icons.Filled.Garage, "nav_tab_garage")
}

private sealed interface TrasaSubScreen {
    data object None : TrasaSubScreen
    data class FriendChat(val friendUid: String, val friendName: String) : TrasaSubScreen
    data class DriverProfile(val targetUid: String) : TrasaSubScreen
    data class CarDetail(val car: GarageCar, val ownerName: String, val returnToProfileUid: String? = null) : TrasaSubScreen
    data object CreatePost : TrasaSubScreen
    data object CreateMeet : TrasaSubScreen
    data class EditCar(val car: GarageCar?) : TrasaSubScreen
    data object EditProfile : TrasaSubScreen
    data object AdminPanel : TrasaSubScreen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.data.SelfHostedServerConfig.init(this)
        com.example.data.OsrmRoutingClient.init(this)
        com.example.data.WazeLiveClient.init(this)
        TrasaNotificationHelper.ensureChannels(this)
        Firebase.auth.currentUser?.uid?.let { uid ->
            TrasaNotificationHelper.ensureBackgroundWatchers(applicationContext, uid)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            TrasaTheme {
                TrasaRootApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        TrasaNotificationHelper.isAppInForeground = true
    }

    override fun onStop() {
        TrasaNotificationHelper.isAppInForeground = false
        super.onStop()
    }
}

@Composable
private fun TrasaRootApp() {
    val auth = Firebase.auth
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            AuthenticatedTrasaShell(
                currentUserId = user.uid,
                initialDisplayName = user.displayName ?: "Vairuotojas"
            )
        }
    }
}

@Composable
private fun AuthenticatedTrasaShell(
    currentUserId: String,
    initialDisplayName: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: TrasaViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                TrasaViewModel(
                    repository = TrasaRepository(db),
                    currentUserId = currentUserId,
                    initialDisplayName = initialDisplayName
                )
            }
        }
    )

    var selectedTab by rememberSaveable { mutableStateOf(TrasaTab.MAP) }
    var activeSubScreen by remember { mutableStateOf<TrasaSubScreen>(TrasaSubScreen.None) }

    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val streamError by viewModel.streamError.collectAsStateWithLifecycle()
    val driveMode by viewModel.driveMode.collectAsStateWithLifecycle()

    val chatRooms by viewModel.chatRooms.collectAsStateWithLifecycle()
    val friendships by viewModel.friendships.collectAsStateWithLifecycle()
    val meets by viewModel.meets.collectAsStateWithLifecycle()
    val discoverableUsers by viewModel.discoverableUsers.collectAsStateWithLifecycle()
    val totalUnreadMessages by TrasaNotificationHelper.totalUnreadMessages.collectAsStateWithLifecycle()

    val usersByUid = remember(discoverableUsers) {
        discoverableUsers.associateBy { it.userId.ifBlank { it.id } }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* system handles grant state */ }

    DisposableEffect(currentUserId) {
        TrasaNotificationHelper.inAppBannerCallback = { bannerText ->
            viewModel.showNotificationBanner(bannerText)
        }
        TrasaNotificationHelper.ensureBackgroundWatchers(context.applicationContext, currentUserId)
        onDispose {
            TrasaNotificationHelper.inAppBannerCallback = null
        }
    }

    LaunchedEffect(activeSubScreen, currentUserId) {
        val openFriendUid = (activeSubScreen as? TrasaSubScreen.FriendChat)?.friendUid
        TrasaNotificationHelper.activeOpenChatFriendUid = openFriendUid
        if (!openFriendUid.isNullOrBlank()) {
            TrasaNotificationHelper.markChatRoomRead(context, currentUserId, openFriendUid)
        }
    }

    LaunchedEffect(Unit) {
        TrasaNotificationHelper.ensureChannels(context)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // 1. Notifications & unread tracking for chat messages
    LaunchedEffect(chatRooms, currentUserId, usersByUid, friendships) {
        TrasaNotificationHelper.onChatRoomsUpdated(
            context = context,
            currentUserId = currentUserId,
            rooms = chatRooms,
            usersByUid = usersByUid,
            friendships = friendships,
            onInAppNotify = { bannerText ->
                viewModel.showNotificationBanner(bannerText)
            }
        )
    }

    // 2. Notifications for incoming friend requests
    LaunchedEffect(friendships, currentUserId, usersByUid) {
        TrasaNotificationHelper.onFriendshipsUpdated(
            context = context,
            currentUserId = currentUserId,
            friendships = friendships,
            usersByUid = usersByUid,
            onInAppNotify = { bannerText ->
                viewModel.showNotificationBanner(bannerText)
            }
        )
    }

    // 3. Notifications for Spot/Meet organizer when someone joins or arrives
    LaunchedEffect(meets, currentUserId, usersByUid, friendships) {
        TrasaNotificationHelper.onMeetsUpdated(
            context = context,
            currentUserId = currentUserId,
            meets = meets,
            usersByUid = usersByUid,
            friendships = friendships,
            onInAppNotify = { bannerText ->
                viewModel.showNotificationBanner(bannerText)
            }
        )
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    LaunchedEffect(streamError) {
        val err = streamError
        if (!err.isNullOrBlank()) {
            snackbarHostState.showSnackbar(err)
            viewModel.clearStreamError()
        }
    }

    // Runtime Location Permission & Live GPS Stream
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasLocationPermission =
            grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
    }

    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()

    // Always keep foreground service active so notifications arrive even when app is closed / in background
    LaunchedEffect(hasLocationPermission, telemetry.sharingActive, currentUserId, context) {
        com.example.telemetry.TrasaLocationForegroundService.startServiceAlways(
            context = context,
            sharingActive = hasLocationPermission && telemetry.sharingActive
        )
    }

    val tracker = remember(context) { LocationTracker(context) }

    LaunchedEffect(tracker) {
        tracker.observeCompassAzimuth().collect { azimuthDeg ->
            viewModel.onCompassHeading(azimuthDeg)
        }
    }

    LaunchedEffect(hasLocationPermission, tracker) {
        if (hasLocationPermission) {
            tracker.observeLocationUpdates().collect { sample ->
                viewModel.onGpsSample(sample)
            }
        }
    }

    // Dedicated full-screen routes
    when (val sub = activeSubScreen) {
        is TrasaSubScreen.FriendChat -> {
            FriendChatScreen(
                friendUid = sub.friendUid,
                friendName = sub.friendName,
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None },
                onOpenDriverProfile = { uid ->
                    activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                }
            )
            return
        }

        is TrasaSubScreen.DriverProfile -> {
            DriverProfileScreen(
                targetUid = sub.targetUid,
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None },
                onOpenFriendChat = { uid, name ->
                    activeSubScreen = TrasaSubScreen.FriendChat(uid, name)
                },
                onOpenCarDetail = { car, ownerName ->
                    activeSubScreen = TrasaSubScreen.CarDetail(
                        car = car,
                        ownerName = ownerName,
                        returnToProfileUid = sub.targetUid
                    )
                },
                onOpenDriverProfile = { uid ->
                    activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                },
                onShowOnMap = { lat, lng ->
                    activeSubScreen = TrasaSubScreen.None
                    viewModel.focusMapOn(lat, lng)
                    selectedTab = TrasaTab.MAP
                }
            )
            return
        }

        is TrasaSubScreen.CarDetail -> {
            CarDetailScreen(
                car = sub.car,
                ownerName = sub.ownerName,
                viewModel = viewModel,
                onBack = {
                    activeSubScreen = if (sub.returnToProfileUid != null) {
                        TrasaSubScreen.DriverProfile(sub.returnToProfileUid)
                    } else {
                        TrasaSubScreen.None
                    }
                },
                onEditCar = { editable ->
                    activeSubScreen = TrasaSubScreen.EditCar(editable)
                },
                onOpenDriverProfile = { uid ->
                    activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                }
            )
            return
        }

        is TrasaSubScreen.CreatePost -> {
            CreatePostScreen(
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None }
            )
            return
        }

        is TrasaSubScreen.CreateMeet -> {
            CreateMeetScreen(
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None }
            )
            return
        }

        is TrasaSubScreen.EditCar -> {
            CarEditorScreen(
                existingCar = sub.car,
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None }
            )
            return
        }

        is TrasaSubScreen.EditProfile -> {
            ProfileEditorScreen(
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None }
            )
            return
        }

        is TrasaSubScreen.AdminPanel -> {
            AdminPanelScreen(
                viewModel = viewModel,
                onBack = { activeSubScreen = TrasaSubScreen.None }
            )
            return
        }

        TrasaSubScreen.None -> Unit
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // Use side NavigationRail on landscape phones and tablets so map never overlaps navigation chrome
        val useNavRail = maxWidth >= 600.dp || maxWidth > maxHeight
        val isDrivingFullscreen = selectedTab == TrasaTab.MAP && driveMode != DriveMode.IDLE

        Scaffold(
            containerColor = AsphaltBlack,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = CarbonElevated,
                        contentColor = SoftNotificationYellow,
                        actionColor = SoftNotificationYellow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .border(1.dp, SoftNotificationYellow.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    )
                }
            },
            bottomBar = {
                if (!useNavRail && !isDrivingFullscreen) {
                    NavigationBar(
                        containerColor = CarbonSurface,
                        contentColor = AcidLime,
                        modifier = Modifier.zIndex(2f)
                    ) {
                        TrasaTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            val showFriendsBadge = tab == TrasaTab.FRIENDS && totalUnreadMessages > 0
                            NavigationBarItem(
                                selected = selected,
                                onClick = { selectedTab = tab },
                                icon = {
                                    if (showFriendsBadge) {
                                        BadgedBox(
                                            badge = {
                                                Badge(
                                                    containerColor = SoftNotificationYellow,
                                                    contentColor = OnSoftNotificationYellow,
                                                    modifier = Modifier.testTag("friends_unread_badge")
                                                ) {
                                                    Text(
                                                        text = if (totalUnreadMessages > 99) "99+" else totalUnreadMessages.toString(),
                                                        fontWeight = FontWeight.ExtraBold,
                                                        fontSize = 10.sp
                                                    )
                                                }
                                            }
                                        ) {
                                            Icon(tab.icon, contentDescription = tab.labelLt)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = tab.labelLt)
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (showFriendsBadge) "${tab.labelLt} ($totalUnreadMessages)" else tab.labelLt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (showFriendsBadge) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = OnAcidLime,
                                    selectedTextColor = AcidLime,
                                    indicatorColor = AcidLime,
                                    unselectedIconColor = if (showFriendsBadge) SoftNotificationYellow else TextSecondary,
                                    unselectedTextColor = if (showFriendsBadge) SoftNotificationYellow else TextSecondary
                                ),
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = CarbonSurface,
                        contentColor = AcidLime,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        modifier = Modifier
                            .fillMaxHeight()
                            .zIndex(2f)
                            .background(CarbonSurface)
                            .displayCutoutPadding()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 8.dp)
                        ) {
                            TrasaTab.entries.forEach { tab ->
                                val showFriendsBadge = tab == TrasaTab.FRIENDS && totalUnreadMessages > 0
                                NavigationRailItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    icon = {
                                        if (showFriendsBadge) {
                                            BadgedBox(
                                                badge = {
                                                    Badge(
                                                        containerColor = SoftNotificationYellow,
                                                        contentColor = OnSoftNotificationYellow,
                                                        modifier = Modifier.testTag("friends_unread_badge")
                                                    ) {
                                                        Text(
                                                            text = if (totalUnreadMessages > 99) "99+" else totalUnreadMessages.toString(),
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 10.sp
                                                        )
                                                    }
                                                }
                                            ) {
                                                Icon(tab.icon, contentDescription = tab.labelLt)
                                            }
                                        } else {
                                            Icon(tab.icon, contentDescription = tab.labelLt)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = if (showFriendsBadge) "${tab.labelLt} ($totalUnreadMessages)" else tab.labelLt,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (showFriendsBadge) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = OnAcidLime,
                                        selectedTextColor = AcidLime,
                                        indicatorColor = AcidLime,
                                        unselectedIconColor = if (showFriendsBadge) SoftNotificationYellow else TextSecondary,
                                        unselectedTextColor = if (showFriendsBadge) SoftNotificationYellow else TextSecondary
                                    ),
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp)
                            .background(ChromeOutline)
                            .zIndex(2f)
                    )
                }

                // Strictly clipped content pane so OpenStreetMap never overlaps NavigationBar / NavigationRail
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clipToBounds()
                        .zIndex(0f)
                ) {
                    when (selectedTab) {
                        TrasaTab.MAP -> MapRadarScreen(
                            viewModel = viewModel,
                            hasLocationPermission = hasLocationPermission,
                            onRequestLocationPermission = {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onOpenFriendChat = { uid, name ->
                                activeSubScreen = TrasaSubScreen.FriendChat(uid, name)
                            },
                            onOpenDriverProfile = { uid ->
                                activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                            }
                        )

                        TrasaTab.FRIENDS -> FriendsScreen(
                            viewModel = viewModel,
                            onShowFriendOnMap = { lat, lng ->
                                viewModel.focusMapOn(lat, lng)
                                selectedTab = TrasaTab.MAP
                            },
                            onOpenFriendChat = { uid, name ->
                                activeSubScreen = TrasaSubScreen.FriendChat(uid, name)
                            },
                            onOpenDriverProfile = { uid ->
                                activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                            }
                        )

                        TrasaTab.POSTS -> PostsFeedScreen(
                            viewModel = viewModel,
                            onOpenCreatePost = {
                                activeSubScreen = TrasaSubScreen.CreatePost
                            },
                            onOpenDriverProfile = { uid ->
                                activeSubScreen = TrasaSubScreen.DriverProfile(uid)
                            }
                        )

                        TrasaTab.MEETS -> MeetsScreen(
                            viewModel = viewModel,
                            onShowMeetOnMap = { lat, lng ->
                                viewModel.focusMapOn(lat, lng)
                                selectedTab = TrasaTab.MAP
                            },
                            onOpenCreateMeet = {
                                activeSubScreen = TrasaSubScreen.CreateMeet
                            }
                        )

                        TrasaTab.GARAGE -> GarageScreen(
                            viewModel = viewModel,
                            onSignOutClick = {
                                signOut(credentialManager = credentialManager, scope = scope)
                            },
                            onOpenCarEditor = { car ->
                                activeSubScreen = TrasaSubScreen.EditCar(car)
                            },
                            onOpenCarDetail = { car, ownerName ->
                                activeSubScreen = TrasaSubScreen.CarDetail(
                                    car = car,
                                    ownerName = ownerName,
                                    returnToProfileUid = null
                                )
                            },
                            onOpenProfileEditor = {
                                activeSubScreen = TrasaSubScreen.EditProfile
                            },
                            onOpenMyProfile = {
                                activeSubScreen = TrasaSubScreen.DriverProfile(currentUserId)
                            },
                            onOpenAdminPanel = {
                                activeSubScreen = TrasaSubScreen.AdminPanel
                            }
                        )
                    }
                }
            }
        }
    }
}
