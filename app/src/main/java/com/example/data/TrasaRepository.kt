package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Locale

class TrasaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Norint naudoti TRASA reikia prisijungti su Google.")

    fun isCurrentUserAdmin(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified &&
            user.email.equals(ADMIN_EMAIL, ignoreCase = true)
    }

    companion object {
        const val ADMIN_EMAIL = "justinas2003@gmail.com"
        private val VALID_ID_REGEX = Regex("[^a-zA-Z0-9_\\-]")

        fun sanitizeFirestoreId(raw: String): String =
            raw.replace(VALID_ID_REGEX, "_").take(120).ifBlank { "item" }
    }

    private fun <T> Flow<T>.handleStreamError(uid: String, path: String, op: OperationType): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    // --- Real-time Observers ---

    fun observeMyProfile(uid: String): Flow<UserProfile?> = flow {
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .handleStreamError(uid, path, OperationType.GET)
        )
    }

    fun observeDiscoverableUsers(uid: String): Flow<List<UserProfile>> = flow {
        val path = "users"
        emitAll(
            db.collection("users")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeMyCars(uid: String): Flow<List<GarageCar>> = flow {
        val path = "cars"
        emitAll(
            db.collection("cars")
                .whereEqualTo("ownerUid", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GarageCar::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.activeCar }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeFriendCars(uid: String, friendUid: String): Flow<List<GarageCar>> = flow {
        val path = "cars"
        emitAll(
            db.collection("cars")
                .whereEqualTo("ownerUid", friendUid)
                .whereEqualTo("publicVisible", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(GarageCar::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.activeCar }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeAllowedLocations(uid: String): Flow<List<DriverLocation>> = flow {
        val path = "locations"
        emitAll(
            db.collection("locations")
                .whereArrayContains("allowedViewerUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DriverLocation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeFriendships(uid: String): Flow<List<Friendship>> = flow {
        val path = "friendships"
        emitAll(
            db.collection("friendships")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Friendship::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeActiveAlerts(uid: String): Flow<List<RoadAlert>> = flow {
        val path = "roadAlerts"
        emitAll(
            db.collection("roadAlerts")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoadAlert::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeSpeedSectors(uid: String): Flow<List<SpeedSector>> = flow {
        val path = "speedSectors"
        emitAll(
            db.collection("speedSectors")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(SpeedSector::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeMeets(uid: String): Flow<List<CarMeet>> = flow {
        val path = "meets"
        emitAll(
            db.collection("meets")
                .whereEqualTo("active", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CarMeet::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeChatRooms(uid: String): Flow<List<ChatRoom>> = flow {
        val path = "chatRooms"
        emitAll(
            db.collection("chatRooms")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeChatMessages(uid: String, roomId: String): Flow<List<ChatMessage>> = flow {
        val path = "chatRooms/$roomId/messages"
        emitAll(
            db.collection("chatRooms").document(roomId).collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    /**
     * Combines all PUBLIC posts and all FRIENDS/own posts where current user is in allowedViewerUids,
     * staying 100% aligned with Firestore security rules (rules are not filters).
     */
    fun observeVisiblePosts(uid: String): Flow<List<CarPost>> {
        val publicFlow = db.collection("posts")
            .whereEqualTo("visibility", PostVisibility.PUBLIC.name)
            .snapshots()
            .map { snap ->
                snap.toObjects(CarPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .handleStreamError(uid, "posts", OperationType.LIST)

        val scopedFlow = db.collection("posts")
            .whereArrayContains("allowedViewerUids", uid)
            .snapshots()
            .map { snap ->
                snap.toObjects(CarPost::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .handleStreamError(uid, "posts", OperationType.LIST)

        return combine(publicFlow, scopedFlow) { pubPosts, friendPosts ->
            (pubPosts + friendPosts)
                .associateBy { it.id }
                .values
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        }
    }

    fun observePostComments(uid: String, post: CarPost): Flow<List<PostComment>> = flow {
        val path = "posts/${post.id}/comments"
        val base = db.collection("posts").document(post.id).collection("comments")
        val query = if (post.visibilityEnum() == PostVisibility.PUBLIC) {
            base.whereEqualTo("postVisibility", PostVisibility.PUBLIC.name)
        } else {
            base.whereArrayContains("allowedViewerUids", uid)
        }
        emitAll(
            query.snapshots()
                .map { snap ->
                    snap.toObjects(PostComment::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    // --- Profile & Garage Mutations ---

    suspend fun ensureUserProfile(defaultName: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = defaultName.trim().ifBlank { "Vairuotojas" }.take(40)
                val cleanHandle = "@" + safeName.lowercase(Locale.getDefault())
                    .replace(Regex("[^a-z0-9]"), "")
                    .ifBlank { "trasa${uid.take(4).lowercase(Locale.getDefault())}" }
                    .take(18)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "handle" to cleanHandle,
                    "bio" to "",
                    "activeCarId" to "",
                    "activeCarName" to "",
                    "activeCarPowerKw" to 0,
                    "activeCarColorHex" to "#CCFF00",
                    "discoverable" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateUserProfile(
        displayName: String,
        handle: String,
        bio: String,
        avatarBase64: String?,
        homeLat: Double? = null,
        homeLng: Double? = null,
        homeAddress: String = "",
        garageLat: Double? = null,
        garageLng: Double? = null,
        garageAddress: String = ""
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "users/$uid"
        return try {
            val cleanName = displayName.trim().take(40)
            require(cleanName.isNotEmpty()) { "Vardas negali būti tuščias" }
            val rawHandle = handle.trim().removePrefix("@").take(22)
            val cleanHandle = "@${rawHandle.ifBlank { "vairuotojas" }}"
            val updates = mutableMapOf<String, Any?>(
                "displayName" to cleanName,
                "handle" to cleanHandle,
                "bio" to bio.trim().take(160),
                "homeLat" to homeLat?.coerceIn(-90.0, 90.0),
                "homeLng" to homeLng?.coerceIn(-180.0, 180.0),
                "homeAddress" to homeAddress.trim().take(100),
                "garageLat" to garageLat?.coerceIn(-90.0, 90.0),
                "garageLng" to garageLng?.coerceIn(-180.0, 180.0),
                "garageAddress" to garageAddress.trim().take(100),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val safeAvatar = avatarBase64?.takeIf { it.length <= 150_000 }
            if (safeAvatar != null) {
                updates["avatarBase64"] = safeAvatar
            }
            db.collection("users").document(uid).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureMeetCheckIn(
        meetId: String,
        existingCheckedInUids: List<String>,
        uid: String
    ): Result<Unit> {
        if (meetId.isBlank() || uid.isBlank() || uid in existingCheckedInUids) {
            return Result.success(Unit)
        }
        val path = "meets/$meetId"
        return try {
            val updated = (existingCheckedInUids + uid).distinct().take(300)
            db.collection("meets").document(meetId).update(
                mapOf(
                    "checkedInUids" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveCar(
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
        makeActive: Boolean,
        otherCars: List<GarageCar>
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanMake = make.trim().take(40)
        val cleanModel = model.trim().take(40)
        if (cleanMake.isBlank() || cleanModel.isBlank()) {
            return Result.failure(IllegalArgumentException("Įveskite markę ir modelį"))
        }
        val clampedYear = year.coerceIn(1900, 2035)
        val clampedPowerKw = powerKw.coerceIn(1, 2500)
        val cleanDisplacement = engineDisplacement.trim().take(24)
        val cleanColor = if (colorHex.startsWith("#") && colorHex.length in 4..9) colorHex else "#CCFF00"
        val cleanPlate = plate.trim().uppercase(Locale.getDefault()).take(16)
        val cleanModItems = modItems
            .map { it.trim().take(60) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
        val cleanModsSummary = modsSummary.trim().take(500)
        val safePhoto = photoBase64?.takeIf { it.length <= 150_000 }

        val docRef = if (existingCarId.isNullOrBlank()) {
            db.collection("cars").document()
        } else {
            db.collection("cars").document(existingCarId)
        }
        val path = docRef.path

        return try {
            val shouldBeActive = makeActive || otherCars.isEmpty()
            if (existingCarId.isNullOrBlank()) {
                val payload = mutableMapOf<String, Any>(
                    "ownerUid" to uid,
                    "make" to cleanMake,
                    "model" to cleanModel,
                    "year" to clampedYear,
                    "powerKw" to clampedPowerKw,
                    "engineDisplacement" to cleanDisplacement,
                    "bodyStyle" to bodyStyle.name,
                    "colorHex" to cleanColor,
                    "plate" to cleanPlate,
                    "modItems" to cleanModItems,
                    "modsSummary" to cleanModsSummary,
                    "activeCar" to shouldBeActive,
                    "publicVisible" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhoto != null) payload["photoBase64"] = safePhoto
                docRef.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "make" to cleanMake,
                    "model" to cleanModel,
                    "year" to clampedYear,
                    "powerKw" to clampedPowerKw,
                    "engineDisplacement" to cleanDisplacement,
                    "bodyStyle" to bodyStyle.name,
                    "colorHex" to cleanColor,
                    "plate" to cleanPlate,
                    "modItems" to cleanModItems,
                    "modsSummary" to cleanModsSummary,
                    "activeCar" to shouldBeActive,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (safePhoto != null) updates["photoBase64"] = safePhoto
                docRef.update(updates).await()
            }

            if (shouldBeActive) {
                otherCars.filter { it.id != docRef.id && it.activeCar }.forEach { other ->
                    db.collection("cars").document(other.id).update(
                        mapOf("activeCar" to false, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
                db.collection("users").document(uid).update(
                    mapOf(
                        "activeCarId" to docRef.id,
                        "activeCarName" to "$cleanMake $cleanModel".take(60),
                        "activeCarPowerKw" to clampedPowerKw,
                        "activeCarColorHex" to cleanColor,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (existingCarId == null) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setActiveCar(targetCar: GarageCar, allMyCars: List<GarageCar>): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "cars/${targetCar.id}"
        return try {
            allMyCars.forEach { car ->
                val active = car.id == targetCar.id
                if (car.activeCar != active) {
                    db.collection("cars").document(car.id).update(
                        mapOf("activeCar" to active, "updatedAt" to FieldValue.serverTimestamp())
                    ).await()
                }
            }
            db.collection("users").document(uid).update(
                mapOf(
                    "activeCarId" to targetCar.id,
                    "activeCarName" to targetCar.fullTitle.take(60),
                    "activeCarPowerKw" to targetCar.powerKw.coerceIn(0, 2500),
                    "activeCarColorHex" to targetCar.colorHex,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCar(carId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "cars/$carId"
        return try {
            require(carId.isNotBlank())
            db.collection("cars").document(carId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Friends-Only Location Sync ---

    suspend fun publishLocation(
        profile: UserProfile?,
        activeCar: GarageCar?,
        latitude: Double,
        longitude: Double,
        speedKmh: Int,
        heading: Double,
        presenceStatus: PresenceStatus,
        spotName: String,
        sharingActive: Boolean,
        acceptedFriendUids: List<String>
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "locations/$uid"
        return try {
            val viewers = if (sharingActive) {
                (listOf(uid) + acceptedFriendUids).distinct().take(200)
            } else {
                listOf(uid)
            }
            val payload = mapOf(
                "userId" to uid,
                "displayName" to (profile?.displayName?.ifBlank { "Vairuotojas" } ?: "Vairuotojas").take(40),
                "handle" to (profile?.handle?.ifBlank { "@trasa" } ?: "@trasa").take(24),
                "carName" to (activeCar?.fullTitle ?: profile?.activeCarName ?: "").take(60),
                "carPowerKw" to (activeCar?.powerKw ?: profile?.activeCarPowerKw ?: 0).coerceIn(0, 2500),
                "carColorHex" to (activeCar?.colorHex ?: profile?.activeCarColorHex ?: "#CCFF00"),
                "latitude" to latitude.coerceIn(-90.0, 90.0),
                "longitude" to longitude.coerceIn(-180.0, 180.0),
                "speedKmh" to speedKmh.coerceIn(0, 450),
                "heading" to ((heading % 360.0) + 360.0) % 360.0,
                "presenceStatus" to presenceStatus.name,
                "spotName" to spotName.trim().take(60),
                "sharingActive" to sharingActive,
                "allowedViewerUids" to viewers,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("locations").document(uid).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Friendships ---

    fun pairDocId(uidA: String, uidB: String): String =
        if (uidA <= uidB) "${uidA}_${uidB}" else "${uidB}_${uidA}"

    suspend fun sendFriendRequest(target: UserProfile, myName: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (target.userId == uid) return Result.failure(IllegalArgumentException("Negalite pridėti savęs"))
        val docId = pairDocId(uid, target.userId)
        val path = "friendships/$docId"
        return try {
            val payload = mapOf(
                "memberUids" to listOf(uid, target.userId).sorted(),
                "requesterUid" to uid,
                "recipientUid" to target.userId,
                "requesterName" to myName.trim().ifBlank { "Vairuotojas" }.take(40),
                "recipientName" to target.displayName.trim().ifBlank { "Draugas" }.take(40),
                "status" to "PENDING",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("friendships").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun acceptFriendRequest(friendshipId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "friendships/$friendshipId"
        return try {
            db.collection("friendships").document(friendshipId).update(
                mapOf(
                    "status" to "ACCEPTED",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeFriendship(friendshipId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "friendships/$friendshipId"
        return try {
            db.collection("friendships").document(friendshipId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Road Alerts ---

    suspend fun createRoadAlert(
        type: AlertType,
        note: String,
        latitude: Double,
        longitude: Double,
        reporterName: String,
        reporterCar: String
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val docRef = db.collection("roadAlerts").document()
        val path = docRef.path
        return try {
            val payload = mapOf(
                "reporterUid" to uid,
                "reporterName" to reporterName.trim().ifBlank { "Vairuotojas" }.take(40),
                "reporterCar" to reporterCar.trim().take(60),
                "type" to type.name,
                "note" to note.trim().take(160),
                "latitude" to latitude.coerceIn(-90.0, 90.0),
                "longitude" to longitude.coerceIn(-180.0, 180.0),
                "confirmCount" to 1,
                "dismissCount" to 0,
                "votedUids" to listOf(uid),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun voteOnAlert(alert: RoadAlert, confirm: Boolean): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (uid in alert.votedUids) {
            return Result.failure(IllegalStateException("Jau pažymėjote šį pranešimą"))
        }
        val path = "roadAlerts/${alert.id}"
        return try {
            val newConfirm = if (confirm) alert.confirmCount + 1 else alert.confirmCount
            val newDismiss = if (!confirm) alert.dismissCount + 1 else alert.dismissCount
            val stillActive = newDismiss < 3
            val updatedVoters = (alert.votedUids + uid).distinct().take(500)
            db.collection("roadAlerts").document(alert.id).update(
                mapOf(
                    "confirmCount" to newConfirm,
                    "dismissCount" to newDismiss,
                    "votedUids" to updatedVoters,
                    "active" to stillActive,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Average / Section Speed Camera Zones ---

    suspend fun createSpeedSector(
        name: String,
        startLat: Double,
        startLng: Double,
        endLat: Double,
        endLng: Double,
        routePoints: List<String>,
        distanceMeters: Int,
        speedLimitKmh: Int,
        creatorName: String
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanName = name.trim().take(80)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Įveskite sektoriaus pavadinimą"))
        }
        val cleanRoute = routePoints
            .map { it.trim().take(40) }
            .filter { it.isNotBlank() }
            .take(250)
        val docRef = db.collection("speedSectors").document()
        val path = docRef.path
        return try {
            val payload = mapOf(
                "creatorUid" to uid,
                "creatorName" to creatorName.trim().ifBlank { "Vairuotojas" }.take(40),
                "name" to cleanName,
                "startLat" to startLat.coerceIn(-90.0, 90.0),
                "startLng" to startLng.coerceIn(-180.0, 180.0),
                "endLat" to endLat.coerceIn(-90.0, 90.0),
                "endLng" to endLng.coerceIn(-180.0, 180.0),
                "routePoints" to cleanRoute,
                "distanceMeters" to distanceMeters.coerceIn(50, 100_000),
                "speedLimitKmh" to speedLimitKmh.coerceIn(20, 150),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- Car Meets & Spots ---

    suspend fun createMeet(
        title: String,
        spotName: String,
        description: String,
        scheduledTimeLabel: String,
        latitude: Double,
        longitude: Double,
        hostName: String,
        hostCar: String
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanTitle = title.trim().take(80)
        val cleanSpot = spotName.trim().take(60)
        if (cleanTitle.length < 2 || cleanSpot.length < 2) {
            return Result.failure(IllegalArgumentException("Įveskite susitikimo ir spoto pavadinimą"))
        }
        val docRef = db.collection("meets").document()
        val path = docRef.path
        return try {
            val payload = mapOf(
                "hostUid" to uid,
                "hostName" to hostName.trim().ifBlank { "Vairuotojas" }.take(40),
                "hostCar" to hostCar.trim().take(60),
                "spotName" to cleanSpot,
                "title" to cleanTitle,
                "description" to description.trim().take(240),
                "latitude" to latitude.coerceIn(-90.0, 90.0),
                "longitude" to longitude.coerceIn(-180.0, 180.0),
                "scheduledTimeLabel" to scheduledTimeLabel.trim().ifBlank { "Šiandien 21:00" }.take(40),
                "attendeeUids" to listOf(uid),
                "checkedInUids" to emptyList<String>(),
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMeetRsvp(meet: CarMeet): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "meets/${meet.id}"
        return try {
            val updated = if (uid in meet.attendeeUids) {
                meet.attendeeUids - uid
            } else {
                (meet.attendeeUids + uid).distinct().take(300)
            }
            db.collection("meets").document(meet.id).update(
                mapOf(
                    "attendeeUids" to updated,
                    "checkedInUids" to meet.checkedInUids,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleMeetCheckIn(meet: CarMeet): Result<Boolean> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "meets/${meet.id}"
        return try {
            val checkingIn = uid !in meet.checkedInUids
            val updatedCheckedIn = if (checkingIn) {
                (meet.checkedInUids + uid).distinct().take(300)
            } else {
                meet.checkedInUids - uid
            }
            val updatedAttendees = if (checkingIn) {
                (meet.attendeeUids + uid).distinct().take(300)
            } else {
                meet.attendeeUids
            }
            db.collection("meets").document(meet.id).update(
                mapOf(
                    "attendeeUids" to updatedAttendees,
                    "checkedInUids" to updatedCheckedIn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(checkingIn)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun ensureMeetCheckIn(meet: CarMeet, shouldBeCheckedIn: Boolean = true): Result<Boolean> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val alreadyCheckedIn = uid in meet.checkedInUids
        if (alreadyCheckedIn == shouldBeCheckedIn) {
            return Result.success(shouldBeCheckedIn)
        }
        val path = "meets/${meet.id}"
        return try {
            val updatedCheckedIn = if (shouldBeCheckedIn) {
                (meet.checkedInUids + uid).distinct().take(300)
            } else {
                meet.checkedInUids - uid
            }
            val updatedAttendees = if (shouldBeCheckedIn) {
                (meet.attendeeUids + uid).distinct().take(300)
            } else {
                meet.attendeeUids
            }
            db.collection("meets").document(meet.id).update(
                mapOf(
                    "attendeeUids" to updatedAttendees,
                    "checkedInUids" to updatedCheckedIn,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(shouldBeCheckedIn)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMeet(meetId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "meets/$meetId"
        return try {
            require(meetId.isNotBlank())
            db.collection("meets").document(meetId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Direct Friend Chat (Fixed first-message creation, no streaks) ---

    suspend fun sendChatMessage(
        friendUid: String,
        myName: String,
        text: String,
        photoBase64: String?,
        existingRoom: ChatRoom?
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanText = text.trim().take(400)
        val safePhoto = photoBase64?.takeIf { it.length <= 150_000 }
        if (cleanText.isBlank() && safePhoto == null) {
            return Result.failure(IllegalArgumentException("Žinutė tuščia"))
        }

        val roomId = pairDocId(uid, friendUid)
        val members = listOf(uid, friendUid).sorted()
        val roomRef = db.collection("chatRooms").document(roomId)
        val msgRef = roomRef.collection("messages").document()

        return try {
            val previewText = when {
                safePhoto != null && cleanText.isNotBlank() -> "📷 $cleanText"
                safePhoto != null -> "📷 Nuotrauka"
                else -> cleanText
            }.take(240)

            val roomExists = existingRoom != null || roomRef.get().await().exists()
            if (!roomExists) {
                roomRef.set(
                    mapOf(
                        "memberUids" to members,
                        "lastMessageText" to previewText,
                        "lastSenderUid" to uid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                roomRef.update(
                    mapOf(
                        "lastMessageText" to previewText,
                        "lastSenderUid" to uid,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val msgPayload = mutableMapOf<String, Any>(
                "memberUids" to members,
                "senderUid" to uid,
                "senderName" to myName.trim().ifBlank { "Vairuotojas" }.take(40),
                "text" to cleanText,
                "hasPhoto" to (safePhoto != null),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (safePhoto != null) msgPayload["photoBase64"] = safePhoto
            msgRef.set(msgPayload).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, msgRef.path)
            Result.failure(e)
        }
    }

    // --- Social Car Posts (PUBLIC or FRIENDS-ONLY) ---

    suspend fun createPost(
        photoBase64: String,
        caption: String,
        carId: String,
        carLabel: String,
        taggedDriverUids: List<String>,
        taggedDriverLabels: List<String>,
        taggedCarLabels: List<String>,
        visibility: PostVisibility,
        acceptedFriendUids: List<String>,
        profile: UserProfile?
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (photoBase64.length < 10 || photoBase64.length > 150_000) {
            return Result.failure(IllegalArgumentException("Netinkama nuotrauka"))
        }
        val docRef = db.collection("posts").document()
        val path = docRef.path
        return try {
            val cleanTaggedUids = taggedDriverUids
                .map { it.trim().take(128) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(20)
            val cleanTaggedDriverLabels = taggedDriverLabels
                .map { it.trim().take(120) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(20)
            val cleanTaggedCarLabels = taggedCarLabels
                .map { it.trim().take(80) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(20)

            val viewers = when (visibility) {
                PostVisibility.PUBLIC -> (listOf(uid) + cleanTaggedUids).distinct().take(200)
                PostVisibility.FRIENDS -> (listOf(uid) + acceptedFriendUids + cleanTaggedUids).distinct().take(200)
            }
            val payload = mutableMapOf<String, Any>(
                "authorUid" to uid,
                "authorName" to (profile?.displayName?.ifBlank { "Vairuotojas" } ?: "Vairuotojas").take(40),
                "authorHandle" to (profile?.handle?.ifBlank { "@trasa" } ?: "@trasa").take(24),
                "photoBase64" to photoBase64,
                "caption" to caption.trim().take(300),
                "carId" to carId.trim().take(128),
                "carLabel" to carLabel.trim().take(80),
                "taggedDriverUids" to cleanTaggedUids,
                "taggedDriverLabels" to cleanTaggedDriverLabels,
                "taggedCarLabels" to cleanTaggedCarLabels,
                "visibility" to visibility.name,
                "allowedViewerUids" to viewers,
                "likedUids" to emptyList<String>(),
                "commentCount" to 0,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val safeAvatar = profile?.avatarBase64?.takeIf { it.length <= 150_000 }
            if (safeAvatar != null) {
                payload["authorAvatarBase64"] = safeAvatar
            }
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePostLike(post: CarPost): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "posts/${post.id}"
        return try {
            val updatedLikes = if (uid in post.likedUids) {
                post.likedUids - uid
            } else {
                (post.likedUids + uid).distinct().take(500)
            }
            db.collection("posts").document(post.id).update(
                mapOf(
                    "likedUids" to updatedLikes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addPostComment(
        post: CarPost,
        text: String,
        profile: UserProfile?
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanText = text.trim().take(300)
        if (cleanText.isBlank()) {
            return Result.failure(IllegalArgumentException("Komentaras tuščias"))
        }
        val postRef = db.collection("posts").document(post.id)
        val commentRef = postRef.collection("comments").document()
        return try {
            val viewers = (post.allowedViewerUids + post.authorUid + uid).distinct().take(200)
            val payload = mutableMapOf<String, Any>(
                "postId" to post.id,
                "postVisibility" to post.visibility,
                "allowedViewerUids" to viewers,
                "authorUid" to uid,
                "authorName" to (profile?.displayName?.ifBlank { "Vairuotojas" } ?: "Vairuotojas").take(40),
                "authorHandle" to (profile?.handle?.ifBlank { "@trasa" } ?: "@trasa").take(24),
                "text" to cleanText,
                "createdAt" to FieldValue.serverTimestamp()
            )
            val safeAvatar = profile?.avatarBase64?.takeIf { it.length <= 150_000 }
            if (safeAvatar != null) {
                payload["authorAvatarBase64"] = safeAvatar
            }
            commentRef.set(payload).await()
            // Keep parent post commentCount in sync cleanly
            runCatching {
                postRef.update(
                    mapOf(
                        "commentCount" to (post.commentCount + 1).coerceIn(0, 100_000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(commentRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, commentRef.path)
            Result.failure(e)
        }
    }

    suspend fun deletePostComment(post: CarPost, commentId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val postRef = db.collection("posts").document(post.id)
        val commentRef = postRef.collection("comments").document(commentId)
        return try {
            require(commentId.isNotBlank())
            commentRef.delete().await()
            runCatching {
                postRef.update(
                    mapOf(
                        "commentCount" to (post.commentCount - 1).coerceIn(0, 100_000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, commentRef.path)
            Result.failure(e)
        }
    }

    suspend fun deletePost(postId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "posts/$postId"
        return try {
            require(postId.isNotBlank())
            db.collection("posts").document(postId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Admin Panel: KTVIS Speed Overrides, PIN Config, & Alert Moderation ---

    fun observeKtvisOverrides(uid: String): Flow<Map<String, KtvisSpeedOverride>> = flow {
        val path = "ktvisOverrides"
        emitAll(
            db.collection("ktvisOverrides")
                .snapshots()
                .map { snap ->
                    snap.toObjects(KtvisSpeedOverride::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .associateBy { it.sectorId.ifBlank { it.id } }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeAllAlertsForAdmin(uid: String): Flow<List<RoadAlert>> = flow {
        val path = "roadAlerts"
        emitAll(
            db.collection("roadAlerts")
                .snapshots()
                .map { snap ->
                    snap.toObjects(RoadAlert::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    fun observeAdminPinConfig(uid: String): Flow<AdminPinConfig?> = flow {
        val path = "adminSettings/config"
        emitAll(
            db.collection("adminSettings").document("config")
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(AdminPinConfig::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .handleStreamError(uid, path, OperationType.GET)
        )
    }

    suspend fun saveAdminPinConfig(pinSalt: String, pinHash: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali keisti PIN kodą."))
        }
        val path = "adminSettings/config"
        return try {
            require(pinSalt.length in 16..128) { "Netinkama PIN druska" }
            require(pinHash.length == 64) { "Netinkamas PIN maišos formatas" }
            val payload = mapOf(
                "pinSalt" to pinSalt,
                "pinHash" to pinHash,
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("adminSettings").document("config").set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setKtvisSpeedOverride(
        rawSectorId: String,
        sectorName: String,
        speedLimitKmh: Int,
        hidden: Boolean = false
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali keisti KTVIS greičius."))
        }
        val safeId = sanitizeFirestoreId(rawSectorId)
        val path = "ktvisOverrides/$safeId"
        return try {
            val payload = mapOf(
                "sectorId" to safeId,
                "sectorName" to sectorName.trim().ifBlank { safeId }.take(100),
                "speedLimitKmh" to speedLimitKmh.coerceIn(10, 150),
                "hidden" to hidden,
                "overrideType" to "SECTOR",
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("ktvisOverrides").document(safeId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setKtvisRadarHidden(
        rawRadarId: String,
        radarName: String,
        hidden: Boolean = true
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali trinti KTVIS radarus."))
        }
        val safeId = sanitizeFirestoreId(rawRadarId)
        val path = "ktvisOverrides/$safeId"
        return try {
            if (!hidden) {
                db.collection("ktvisOverrides").document(safeId).delete().await()
            } else {
                val payload = mapOf(
                    "sectorId" to safeId,
                    "sectorName" to radarName.trim().ifBlank { safeId }.take(100),
                    "speedLimitKmh" to 70,
                    "hidden" to true,
                    "overrideType" to "RADAR_HIDE",
                    "updatedByUid" to uid,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                db.collection("ktvisOverrides").document(safeId).set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAdminRoadSpeedLimit(
        rawRoadId: String?,
        roadName: String,
        latitude: Double,
        longitude: Double,
        radiusMeters: Int,
        speedLimitKmh: Int
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali keisti kelio greičio limitus."))
        }
        val safeId = sanitizeFirestoreId(
            rawRoadId?.takeIf { it.isNotBlank() } ?: "road_limit_${System.currentTimeMillis()}"
        )
        val path = "ktvisOverrides/$safeId"
        return try {
            val payload = mapOf(
                "sectorId" to safeId,
                "sectorName" to roadName.trim().ifBlank { "Kelio atkarpa" }.take(100),
                "speedLimitKmh" to speedLimitKmh.coerceIn(10, 150),
                "hidden" to false,
                "overrideType" to "ROAD_LIMIT",
                "latitude" to latitude.coerceIn(-90.0, 90.0),
                "longitude" to longitude.coerceIn(-180.0, 180.0),
                "radiusMeters" to radiusMeters.coerceIn(25, 3000),
                "updatedByUid" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("ktvisOverrides").document(safeId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun resetAllHiddenKtvisItems(currentOverrides: Collection<KtvisSpeedOverride>): Result<Int> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali atstatyti KTVIS sinchronizaciją."))
        }
        var restored = 0
        return try {
            for (item in currentOverrides) {
                if (item.hidden || item.overrideType == "RADAR_HIDE") {
                    val safeId = sanitizeFirestoreId(item.sectorId.ifBlank { item.id })
                    db.collection("ktvisOverrides").document(safeId).delete().await()
                    restored++
                }
            }
            Result.success(restored)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "ktvisOverrides")
            Result.failure(e)
        }
    }

    suspend fun deleteKtvisSpeedOverride(rawSectorId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali atstatyti KTVIS greitį."))
        }
        val safeId = sanitizeFirestoreId(rawSectorId)
        val path = "ktvisOverrides/$safeId"
        return try {
            db.collection("ktvisOverrides").document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun adminUpdateRoadAlert(
        alertId: String,
        type: AlertType,
        note: String,
        active: Boolean
    ): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali redaguoti pranešimus."))
        }
        val path = "roadAlerts/$alertId"
        return try {
            require(alertId.isNotBlank())
            db.collection("roadAlerts").document(alertId).update(
                mapOf(
                    "type" to type.name,
                    "note" to note.trim().take(160),
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun adminDeleteRoadAlert(alertId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        if (!isCurrentUserAdmin()) {
            return Result.failure(IllegalAccessException("Tik administratorius gali trinti pranešimus."))
        }
        val path = "roadAlerts/$alertId"
        return try {
            require(alertId.isNotBlank())
            db.collection("roadAlerts").document(alertId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeAllSpeedSectorsForAdmin(uid: String): Flow<List<SpeedSector>> = flow {
        val path = "speedSectors"
        emitAll(
            db.collection("speedSectors")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SpeedSector::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .handleStreamError(uid, path, OperationType.LIST)
        )
    }

    suspend fun updateSpeedSector(
        sectorId: String,
        name: String,
        speedLimitKmh: Int,
        active: Boolean = true
    ): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val cleanName = name.trim().take(80)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Įveskite sektoriaus pavadinimą (bent 2 simboliai)"))
        }
        val path = "speedSectors/$sectorId"
        return try {
            require(sectorId.isNotBlank())
            db.collection("speedSectors").document(sectorId).update(
                mapOf(
                    "name" to cleanName,
                    "speedLimitKmh" to speedLimitKmh.coerceIn(20, 150),
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSpeedSector(sectorId: String): Result<Unit> {
        try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val path = "speedSectors/$sectorId"
        return try {
            require(sectorId.isNotBlank())
            db.collection("speedSectors").document(sectorId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
