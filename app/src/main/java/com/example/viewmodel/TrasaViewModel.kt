package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ActiveSectorProgress
import com.example.data.AlertType
import com.example.data.CarBodyStyle
import com.example.data.CarMeet
import com.example.data.CarPost
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.CompletedSectorResult
import com.example.data.DriverLocation
import com.example.data.Friendship
import com.example.data.GarageCar
import com.example.data.KtvisRadarClient
import com.example.data.PostComment
import com.example.data.PostVisibility
import com.example.data.PresenceStatus
import com.example.data.RoadAlert
import com.example.data.SpeedSector
import com.example.data.TrasaRepository
import com.example.data.UserProfile
import com.example.telemetry.GpsSample
import com.example.telemetry.SectorSpeedEngine
import java.util.Locale
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class DriverTelemetryState(
    val latitude: Double = 54.6872,
    val longitude: Double = 25.2797,
    val speedKmh: Int = 0,
    val heading: Double = 0.0,
    val hasGpsFix: Boolean = false,
    val sharingActive: Boolean = true,
    val manualSpotName: String = "",
    val focusLat: Double? = null,
    val focusLng: Double? = null,
    val focusNonce: Long = 0L,
    val simTargetSpeedKmh: Int = 95
)

class TrasaViewModel(
    private val repository: TrasaRepository,
    val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    private val _telemetry = MutableStateFlow(DriverTelemetryState())
    val telemetry: StateFlow<DriverTelemetryState> = _telemetry.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _streamError = MutableStateFlow<String?>(null)
    val streamError: StateFlow<String?> = _streamError.asStateFlow()

    val activeSector: StateFlow<ActiveSectorProgress?> = SectorSpeedEngine.activeSector
    val completedSector: StateFlow<CompletedSectorResult?> = SectorSpeedEngine.completedResult

    private fun <T> Flow<T>.safeStateIn(initial: T, label: String): StateFlow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val root = firestoreError ?: error
            Log.w(TAG, "Stream error ($label)", root)
            _streamError.value = root.localizedMessage ?: "Nepavyko sinchronizuoti duomenų ($label)"
            emit(initial)
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = initial
        )

    val myProfile: StateFlow<UserProfile?> =
        repository.observeMyProfile(currentUserId).safeStateIn(null, "profile")

    val discoverableUsers: StateFlow<List<UserProfile>> =
        repository.observeDiscoverableUsers(currentUserId).safeStateIn(emptyList(), "users")

    val myCars: StateFlow<List<GarageCar>> =
        repository.observeMyCars(currentUserId).safeStateIn(emptyList(), "cars")

    val locations: StateFlow<List<DriverLocation>> =
        repository.observeAllowedLocations(currentUserId).safeStateIn(emptyList(), "locations")

    val friendships: StateFlow<List<Friendship>> =
        repository.observeFriendships(currentUserId).safeStateIn(emptyList(), "friendships")

    val roadAlerts: StateFlow<List<RoadAlert>> =
        repository.observeActiveAlerts(currentUserId).safeStateIn(emptyList(), "roadAlerts")

    val speedSectors: StateFlow<List<SpeedSector>> =
        repository.observeSpeedSectors(currentUserId).safeStateIn(emptyList(), "speedSectors")

    val meets: StateFlow<List<CarMeet>> =
        repository.observeMeets(currentUserId).safeStateIn(emptyList(), "meets")

    val chatRooms: StateFlow<List<ChatRoom>> =
        repository.observeChatRooms(currentUserId).safeStateIn(emptyList(), "chatRooms")

    val posts: StateFlow<List<CarPost>> =
        repository.observeVisiblePosts(currentUserId).safeStateIn(emptyList(), "posts")

    val acceptedFriendUids: StateFlow<List<String>> = friendships
        .combine(myProfile) { list, _ ->
            list.filter { it.accepted }.map { it.otherUid(currentUserId) }.distinct()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // --- Curved GPS Speed Sector Recording ---
    private val _sectorRecordingPoints = MutableStateFlow<List<Pair<Double, Double>>>(emptyList())
    val sectorRecordingPoints: StateFlow<List<Pair<Double, Double>>> = _sectorRecordingPoints.asStateFlow()

    // --- Official KTVIS (Via Lietuva) Radars & Speed Sectors ---
    private val _ktvisAlerts = MutableStateFlow<List<RoadAlert>>(emptyList())
    val ktvisAlerts: StateFlow<List<RoadAlert>> = _ktvisAlerts.asStateFlow()

    private val _ktvisSectors = MutableStateFlow<List<SpeedSector>>(emptyList())
    val ktvisSectors: StateFlow<List<SpeedSector>> = _ktvisSectors.asStateFlow()

    private val _ktvisEnabled = MutableStateFlow(true)
    val ktvisEnabled: StateFlow<Boolean> = _ktvisEnabled.asStateFlow()

    private val _ktvisLoading = MutableStateFlow(false)
    val ktvisLoading: StateFlow<Boolean> = _ktvisLoading.asStateFlow()

    val allMapAlerts: StateFlow<List<RoadAlert>> = combine(
        roadAlerts,
        _ktvisAlerts,
        _ktvisEnabled
    ) { community, official, enabled ->
        if (enabled) community + official else community
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allMapSectors: StateFlow<List<SpeedSector>> = combine(
        speedSectors,
        _ktvisSectors,
        _ktvisEnabled
    ) { community, official, enabled ->
        if (enabled) community + official else community
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private var lastPublishMs: Long = 0L
    private var simulationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(initialDisplayName)
        }
        refreshKtvisData(showToast = false)
        viewModelScope.launch {
            combine(acceptedFriendUids, myProfile, myCars) { friends, profile, cars ->
                Triple(friends, profile, cars.firstOrNull { it.activeCar } ?: cars.firstOrNull())
            }.collect { (friends, profile, car) ->
                if (profile != null) {
                    syncMyLocationToCloud(force = true, friendsOverride = friends, profileOverride = profile, carOverride = car)
                }
            }
        }
    }

    fun toggleKtvisLayer() {
        val next = !_ktvisEnabled.value
        _ktvisEnabled.value = next
        if (next && _ktvisAlerts.value.isEmpty() && _ktvisSectors.value.isEmpty()) {
            refreshKtvisData(showToast = true)
        } else {
            _snackbarMessage.value = if (next) {
                "KTVIS oficialūs matuokliai įjungti (${_ktvisAlerts.value.size} rad. / ${_ktvisSectors.value.size} sekt.)"
            } else {
                "KTVIS oficialūs matuokliai paslėpti"
            }
        }
    }

    fun refreshKtvisData(showToast: Boolean = true) {
        if (_ktvisLoading.value) return
        viewModelScope.launch {
            _ktvisLoading.value = true
            val result = KtvisRadarClient.fetchOfficialRadarsAndSectors()
            _ktvisLoading.value = false
            if (result.radars.isNotEmpty() || result.sectors.isNotEmpty()) {
                _ktvisAlerts.value = result.radars
                _ktvisSectors.value = result.sectors
                if (showToast) {
                    _snackbarMessage.value =
                        "KTVIS įkelta: ${result.radars.size} matuokliai ir ${result.sectors.size} sektoriai"
                }
            } else if (showToast && result.errorMessage != null) {
                _snackbarMessage.value = result.errorMessage
            }
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun clearStreamError() {
        _streamError.value = null
    }

    fun focusMapOn(lat: Double, lng: Double) {
        _telemetry.update {
            it.copy(focusLat = lat, focusLng = lng, focusNonce = System.currentTimeMillis())
        }
    }

    fun onGpsSample(sample: GpsSample) {
        val currentMeets = meets.value
        val nearbySpot = currentMeets.firstOrNull { meet ->
            SectorSpeedEngine.haversineMeters(sample.latitude, sample.longitude, meet.latitude, meet.longitude) <= 150.0
        }?.spotName ?: ""

        _telemetry.update { prev ->
            prev.copy(
                latitude = sample.latitude,
                longitude = sample.longitude,
                speedKmh = sample.speedKmh,
                heading = sample.heading,
                hasGpsFix = true,
                manualSpotName = if (prev.manualSpotName.isNotBlank()) prev.manualSpotName else nearbySpot
            )
        }

        // Append GPS breadcrumb along road curves while recording a Speed Sector
        val currentRecorded = _sectorRecordingPoints.value
        if (currentRecorded.isNotEmpty()) {
            val last = currentRecorded.last()
            val movedMeters = SectorSpeedEngine.haversineMeters(
                last.first,
                last.second,
                sample.latitude,
                sample.longitude
            )
            if (movedMeters in 12.0..2000.0) {
                val updated = currentRecorded + (sample.latitude to sample.longitude)
                _sectorRecordingPoints.value = if (updated.size > 220) {
                    SectorSpeedEngine.downsamplePolyline(updated, maxPoints = 200)
                } else {
                    updated
                }
            }
        }

        SectorSpeedEngine.onRealGpsSample(
            latitude = sample.latitude,
            longitude = sample.longitude,
            currentSpeedKmh = sample.speedKmh,
            sectors = allMapSectors.value,
            nowMs = sample.timestampMs
        )

        val now = System.currentTimeMillis()
        if (now - lastPublishMs >= 6000L) {
            viewModelScope.launch { syncMyLocationToCloud(force = false) }
        }
    }

    fun toggleLocationSharing() {
        _telemetry.update { it.copy(sharingActive = !it.sharingActive) }
        val active = _telemetry.value.sharingActive
        _snackbarMessage.value = if (active) {
            "Lokacija matoma tik tavo draugams"
        } else {
            "Nematomas režimas įjungtas — draugai nemato tavo vietos"
        }
        viewModelScope.launch { syncMyLocationToCloud(force = true) }
    }

    fun setManualSpotStatus(spotName: String) {
        _telemetry.update { it.copy(manualSpotName = spotName) }
        _snackbarMessage.value = if (spotName.isNotBlank()) {
            "Būsena pakeista: Spote • $spotName"
        } else {
            "Išvykai iš spoto"
        }
        viewModelScope.launch { syncMyLocationToCloud(force = true) }
    }

    private suspend fun syncMyLocationToCloud(
        force: Boolean,
        friendsOverride: List<String>? = null,
        profileOverride: UserProfile? = null,
        carOverride: GarageCar? = null
    ) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPublishMs < 5000L) return
        lastPublishMs = now
        val t = _telemetry.value
        val activeSpot = t.manualSpotName.trim()
        val status = when {
            activeSpot.isNotBlank() -> PresenceStatus.AT_SPOT
            t.speedKmh >= 5 -> PresenceStatus.DRIVING
            else -> PresenceStatus.GARAGE
        }
        val profile = profileOverride ?: myProfile.value
        val activeCar = carOverride ?: myCars.value.firstOrNull { it.activeCar } ?: myCars.value.firstOrNull()
        val friends = friendsOverride ?: acceptedFriendUids.value

        repository.publishLocation(
            profile = profile,
            activeCar = activeCar,
            latitude = t.latitude,
            longitude = t.longitude,
            speedKmh = t.speedKmh,
            heading = t.heading,
            presenceStatus = status,
            spotName = activeSpot,
            sharingActive = t.sharingActive,
            acceptedFriendUids = friends
        )
    }

    // --- Road Alerts ---

    fun reportRoadAlert(type: AlertType, note: String, lat: Double, lng: Double) {
        viewModelScope.launch {
            val profile = myProfile.value
            val car = myCars.value.firstOrNull { it.activeCar }?.fullTitle ?: profile?.activeCarName.orEmpty()
            val res = repository.createRoadAlert(
                type = type,
                note = note,
                latitude = lat,
                longitude = lng,
                reporterName = profile?.displayName ?: "Vairuotojas",
                reporterCar = car
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Pranešta: ${type.labelLt}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti pranešimo"
            }
        }
    }

    fun voteOnAlert(alert: RoadAlert, confirm: Boolean) {
        viewModelScope.launch {
            val res = repository.voteOnAlert(alert, confirm)
            _snackbarMessage.value = if (res.isSuccess) {
                if (confirm) "Patvirtinta: dar stovi" else "Pažymėta: nebėra"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Balsuoti nepavyko"
            }
        }
    }

    // --- Speed Sectors (Atstuminis greitis — curved GPS breadcrumb path recording) ---

    fun startSectorRecording() {
        val t = _telemetry.value
        _sectorRecordingPoints.value = listOf(t.latitude to t.longitude)
        _snackbarMessage.value = "Sektoriaus pradžia pažymėta dabartinėje GPS vietoje — važiuok ir paspausk „Baigti“"
    }

    fun cancelSectorRecording() {
        _sectorRecordingPoints.value = emptyList()
    }

    fun finishSectorRecording(speedLimitKmh: Int) {
        val recorded = _sectorRecordingPoints.value
        if (recorded.isEmpty()) return
        val t = _telemetry.value
        val currentPoint = t.latitude to t.longitude
        val last = recorded.last()
        val tailDist = SectorSpeedEngine.haversineMeters(last.first, last.second, currentPoint.first, currentPoint.second)
        val combined = if (recorded.size == 1 || tailDist >= 2.0) {
            recorded + currentPoint
        } else {
            recorded
        }
        val finalPoints = SectorSpeedEngine.downsamplePolyline(combined, maxPoints = 200)
        val start = finalPoints.first()
        val end = finalPoints.last()
        val curvedDistMeters = SectorSpeedEngine.polylineDistanceMeters(finalPoints)
            .roundToInt()
            .coerceIn(50, 100_000)

        val distLabel = if (curvedDistMeters >= 1000) {
            String.format(Locale.US, "%.1f km", curvedDistMeters / 1000.0)
        } else {
            "$curvedDistMeters m"
        }
        val encodedRoute = finalPoints.map { KtvisRadarClient.encodeLatLng(it.first, it.second) }

        _sectorRecordingPoints.value = emptyList()

        viewModelScope.launch {
            val res = repository.createSpeedSector(
                name = "Sektorius $speedLimitKmh km/h ($distLabel)",
                startLat = start.first,
                startLng = start.second,
                endLat = end.first,
                endLng = end.second,
                routePoints = encodedRoute,
                distanceMeters = curvedDistMeters,
                speedLimitKmh = speedLimitKmh,
                creatorName = myProfile.value?.displayName ?: "Vairuotojas"
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Sektorinis matuoklis išsaugotas ($speedLimitKmh km/h • ${finalPoints.size} taškų)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko sukurti sektoriaus"
            }
        }
    }

    fun startSectorTracking(sector: SpeedSector, simulationMode: Boolean) {
        simulationJob?.cancel()
        val initialSpeed = if (simulationMode) sector.speedLimitKmh else _telemetry.value.speedKmh
        _telemetry.update { it.copy(simTargetSpeedKmh = initialSpeed) }
        SectorSpeedEngine.startManualOrSimulatedSector(sector, initialSpeed, simulationMode)

        if (simulationMode) {
            simulationJob = viewModelScope.launch {
                while (isActive && SectorSpeedEngine.activeSector.value != null) {
                    delay(1000L)
                    val targetSpeed = _telemetry.value.simTargetSpeedKmh
                    val stepSec = maxOf(2.0, sector.distanceMeters / 450.0)
                    val pos = SectorSpeedEngine.advanceSimulationStep(targetSpeed, stepSeconds = stepSec)
                    if (pos != null) {
                        _telemetry.update {
                            it.copy(
                                latitude = pos.first,
                                longitude = pos.second,
                                speedKmh = targetSpeed
                            )
                        }
                    }
                }
            }
        }
    }

    fun updateSimulationSpeed(speedKmh: Int) {
        _telemetry.update { it.copy(simTargetSpeedKmh = speedKmh.coerceIn(30, 220)) }
    }

    fun stopActiveSector() {
        simulationJob?.cancel()
        SectorSpeedEngine.cancelActiveSector()
    }

    fun dismissCompletedSector() {
        SectorSpeedEngine.dismissCompletedResult()
    }

    // --- Garage & Profile ---

    fun updateProfile(displayName: String, handle: String, bio: String, avatarBase64: String?) {
        viewModelScope.launch {
            val res = repository.updateUserProfile(displayName, handle, bio, avatarBase64)
            _snackbarMessage.value = if (res.isSuccess) {
                "Profilis atnaujintas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko atnaujinti profilio"
            }
        }
    }

    fun saveCar(
        existingCarId: String?,
        make: String,
        model: String,
        year: Int,
        powerKw: Int,
        engineDisplacement: String,
        bodyStyle: CarBodyStyle,
        colorHex: String,
        plate: String,
        modItems: List<String>,
        modsSummary: String,
        photoBase64: String?,
        makeActive: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.saveCar(
                existingCarId = existingCarId,
                make = make,
                model = model,
                year = year,
                powerKw = powerKw,
                engineDisplacement = engineDisplacement,
                bodyStyle = bodyStyle,
                colorHex = colorHex,
                plate = plate,
                modItems = modItems,
                modsSummary = modsSummary,
                photoBase64 = photoBase64,
                makeActive = makeActive,
                otherCars = myCars.value
            )
            _snackbarMessage.value = if (res.isSuccess) {
                val engineSuffix = if (engineDisplacement.isNotBlank()) "$engineDisplacement • " else ""
                "Automobilis išsaugotas garaže ($engineSuffix$powerKw kW)"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsaugoti automobilio"
            }
        }
    }

    fun setActiveCar(car: GarageCar) {
        viewModelScope.launch {
            val res = repository.setActiveCar(car, myCars.value)
            if (res.isSuccess) {
                _snackbarMessage.value = "Aktyvus automobilis: ${car.fullTitle} (${car.powerKw} kW)"
            }
        }
    }

    fun deleteCar(carId: String) {
        viewModelScope.launch {
            val res = repository.deleteCar(carId)
            _snackbarMessage.value = if (res.isSuccess) "Automobilis pašalintas" else "Nepavyko pašalinti"
        }
    }

    fun observeFriendCars(friendUid: String): Flow<List<GarageCar>> =
        repository.observeFriendCars(currentUserId, friendUid)

    // --- Friendships ---

    fun sendFriendRequest(target: UserProfile) {
        viewModelScope.launch {
            val res = repository.sendFriendRequest(target, myProfile.value?.displayName ?: "Vairuotojas")
            _snackbarMessage.value = if (res.isSuccess) {
                "Kvietimas išsiųstas vairuotojui ${target.displayName}"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti kvietimo"
            }
        }
    }

    fun acceptFriendRequest(friendship: Friendship) {
        viewModelScope.launch {
            val res = repository.acceptFriendRequest(friendship.id)
            _snackbarMessage.value = if (res.isSuccess) {
                "Draugystė patvirtinta — dabar matote vienas kito lokacijas"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko patvirtinti"
            }
        }
    }

    fun removeFriendship(friendshipId: String) {
        viewModelScope.launch {
            val res = repository.removeFriendship(friendshipId)
            if (res.isSuccess) _snackbarMessage.value = "Draugas pašalintas"
        }
    }

    // --- Meets & Spots ---

    fun createMeet(
        title: String,
        spotName: String,
        description: String,
        scheduledTimeLabel: String,
        lat: Double,
        lng: Double
    ) {
        viewModelScope.launch {
            val profile = myProfile.value
            val car = myCars.value.firstOrNull { it.activeCar }?.fullTitle ?: profile?.activeCarName.orEmpty()
            val res = repository.createMeet(
                title = title,
                spotName = spotName,
                description = description,
                scheduledTimeLabel = scheduledTimeLabel,
                latitude = lat,
                longitude = lng,
                hostName = profile?.displayName ?: "Vairuotojas",
                hostCar = car
            )
            _snackbarMessage.value = if (res.isSuccess) {
                "Susitikimas „$title“ sukurtas spote „$spotName“"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko sukurti susitikimo"
            }
        }
    }

    fun toggleMeetRsvp(meet: CarMeet) {
        viewModelScope.launch {
            repository.toggleMeetRsvp(meet)
        }
    }

    fun toggleMeetCheckIn(meet: CarMeet) {
        viewModelScope.launch {
            val res = repository.toggleMeetCheckIn(meet)
            res.onSuccess { checkedIn ->
                setManualSpotStatus(if (checkedIn) meet.spotName else "")
            }
        }
    }

    fun deleteMeet(meet: CarMeet) {
        viewModelScope.launch {
            val res = repository.deleteMeet(meet.id)
            if (res.isSuccess) {
                if (_telemetry.value.manualSpotName == meet.spotName) {
                    setManualSpotStatus("")
                }
                _snackbarMessage.value = "Susitikimas „${meet.title}“ ištrintas"
            } else {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko ištrinti susitikimo"
            }
        }
    }

    // --- Direct Friend Chat ---

    fun roomIdFor(friendUid: String): String = repository.pairDocId(currentUserId, friendUid)

    fun observeMessages(friendUid: String): Flow<List<ChatMessage>> =
        repository.observeChatMessages(currentUserId, roomIdFor(friendUid))

    fun sendChatMessage(friendUid: String, text: String, photoBase64: String?) {
        viewModelScope.launch {
            val roomId = roomIdFor(friendUid)
            val existingRoom = chatRooms.value.firstOrNull { it.id == roomId }
            val res = repository.sendChatMessage(
                friendUid = friendUid,
                myName = myProfile.value?.displayName ?: "Vairuotojas",
                text = text,
                photoBase64 = photoBase64,
                existingRoom = existingRoom
            )
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko išsiųsti žinutės"
            }
        }
    }

    // --- Social Car Posts ---

    fun createPost(
        photoBase64: String,
        caption: String,
        carId: String,
        carLabel: String,
        visibility: PostVisibility
    ) {
        viewModelScope.launch {
            val res = repository.createPost(
                photoBase64 = photoBase64,
                caption = caption,
                carId = carId,
                carLabel = carLabel,
                visibility = visibility,
                acceptedFriendUids = acceptedFriendUids.value,
                profile = myProfile.value
            )
            _snackbarMessage.value = if (res.isSuccess) {
                if (visibility == PostVisibility.PUBLIC) "Postas paskelbtas viešai!" else "Postas paskelbtas draugams!"
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Nepavyko paskelbti posto"
            }
        }
    }

    fun togglePostLike(post: CarPost) {
        viewModelScope.launch {
            repository.togglePostLike(post)
        }
    }

    fun observePostComments(post: CarPost): Flow<List<PostComment>> =
        repository.observePostComments(currentUserId, post)

    fun addPostComment(post: CarPost, text: String) {
        viewModelScope.launch {
            val res = repository.addPostComment(post, text, myProfile.value)
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko pridėti komentaro"
            }
        }
    }

    fun deletePostComment(post: CarPost, commentId: String) {
        viewModelScope.launch {
            val res = repository.deletePostComment(post, commentId)
            if (res.isFailure) {
                _snackbarMessage.value = res.exceptionOrNull()?.localizedMessage ?: "Nepavyko ištrinti komentaro"
            }
        }
    }

    fun deletePost(postId: String) {
        viewModelScope.launch {
            val res = repository.deletePost(postId)
            _snackbarMessage.value = if (res.isSuccess) "Postas ištrintas" else "Nepavyko ištrinti posto"
        }
    }

    override fun onCleared() {
        super.onCleared()
        simulationJob?.cancel()
    }

    companion object {
        private const val TAG = "TrasaVM"
    }
}
