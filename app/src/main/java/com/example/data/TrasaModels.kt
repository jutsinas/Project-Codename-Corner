package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class SectorDirection(val labelLt: String, val badgeLt: String) {
    FORWARD("Didėjančio km kryptimi", "→ Viena kryptis"),
    REVERSE("Mažėjančio km kryptimi", "← Mažėjančio km"),
    BIDIRECTIONAL("Abiem kryptimis", "⇄ Abiem kryptimis")
}

enum class AutomotivePoiType(val labelLt: String, val shortLabelLt: String) {
    CAR_WASH_SELF("Savitarnos plovykla", "Savitarnos"),
    CAR_WASH_AUTO("Automatinė plovykla", "Automatinė"),
    FUEL("Degalinė", "Degalinė"),
    PARKING_REST("Aikštelė / poilsis", "Aikštelė")
}

enum class EismoinfoCategory(val labelLt: String, val shortLabelLt: String) {
    ROAD_WORKS("Kelio darbai ir ribojimai", "Darbai"),
    WEATHER_STATIONS("Oro stotelės (KOS)", "Orai KOS"),
    ROAD_CAMERAS("Kelio kameros", "Kameros"),
    DRIVING_CONDITIONS("Eismo sąlygos ir įvykiai", "Sąlygos"),
    TRAFFIC_INTENSITY("Eismo intensyvumas", "Srautas")
}

enum class WazeAlertCategory(val labelLt: String, val shortLabelLt: String) {
    POLICE("Waze - Policija", "Waze Policija"),
    HAZARD("Waze - Pavojus kelyje", "Waze Pavojus"),
    ACCIDENT("Waze - Avarija", "Waze Avarija"),
    JAM("Waze - Spūstis", "Waze Spūstis"),
    ROAD_WORKS("Waze - Kelių darbai", "Waze Darbai")
}

enum class DriveMode {
    IDLE,
    FREE_DRIVE,
    ROUTE_NAVIGATION
}

enum class AlertType(val labelLt: String, val shortLabelLt: String) {
    SPEED_CAMERA("Fotoaparatas", "Radaras"),
    POLICE("Policija", "Policija"),
    TRAFFIC_LIGHT("Šviesos ženklas", "Šviesoforas"),
    HAZARD("Pavojus kelyje", "Pavojus"),
    CHECKPOINT("Patikra / Reidas", "Patikra");

    companion object {
        fun fromRaw(raw: String?): AlertType =
            entries.firstOrNull { it.name == raw } ?: HAZARD
    }
}

enum class CarBodyStyle(val labelLt: String) {
    COUPE("Kupė"),
    SEDAN("Sedanas"),
    WAGON("Universalas"),
    HATCHBACK("Hečbekas"),
    SUV("Visureigis"),
    MOTO("Motociklas");

    companion object {
        fun fromRaw(raw: String?): CarBodyStyle =
            entries.firstOrNull { it.name == raw } ?: COUPE
    }
}

enum class PresenceStatus(val labelLt: String) {
    DRIVING("Kelyje"),
    AT_SPOT("Spote"),
    GARAGE("Garaže"),
    HOME("Namuose");

    companion object {
        fun fromRaw(raw: String?): PresenceStatus =
            entries.firstOrNull { it.name == raw } ?: GARAGE
    }
}

enum class PostVisibility(val labelLt: String, val badgeLt: String) {
    PUBLIC("Viešai (visiems)", "Viešas"),
    FRIENDS("Tik draugams", "Draugams");

    companion object {
        fun fromRaw(raw: String?): PostVisibility =
            entries.firstOrNull { it.name == raw } ?: PUBLIC
    }
}

enum class SectorAlertLevel {
    SAFE_GREEN,
    WARN_YELLOW,
    DANGER_RED_BLUE_FLASH
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val bio: String = "",
    val avatarBase64: String? = null,
    val activeCarId: String = "",
    val activeCarName: String = "",
    val activeCarPowerKw: Int = 0,
    val activeCarColorHex: String = "#CCFF00",
    val discoverable: Boolean = true,
    val homeLat: Double? = null,
    val homeLng: Double? = null,
    val homeAddress: String = "",
    val garageLat: Double? = null,
    val garageLng: Double? = null,
    val garageAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GarageCar(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val make: String = "",
    val model: String = "",
    val year: Int = 2020,
    val powerKw: Int = 150,
    val engineDisplacement: String = "",
    val bodyStyle: String = CarBodyStyle.COUPE.name,
    val colorHex: String = "#CCFF00",
    val plate: String = "",
    val modItems: List<String> = emptyList(),
    val modsSummary: String = "",
    val photoBase64: String? = null,
    val activeCar: Boolean = false,
    val publicVisible: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val fullTitle: String get() = "$make $model".trim()
}

@Keep
@IgnoreExtraProperties
data class DriverLocation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val handle: String = "",
    val carName: String = "",
    val carPowerKw: Int = 0,
    val carColorHex: String = "#00E5FF",
    val latitude: Double = 54.6872,
    val longitude: Double = 25.2797,
    val speedKmh: Int = 0,
    val heading: Double = 0.0,
    val presenceStatus: String = PresenceStatus.GARAGE.name,
    val spotName: String = "",
    val sharingActive: Boolean = true,
    val allowedViewerUids: List<String> = emptyList(),
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun statusEnum(): PresenceStatus = PresenceStatus.fromRaw(presenceStatus)

    fun formattedStatusLt(): String = when (statusEnum()) {
        PresenceStatus.DRIVING -> "Kelyje • $speedKmh km/h"
        PresenceStatus.AT_SPOT -> if (spotName.isNotBlank()) "Spote • $spotName" else "Spote"
        PresenceStatus.GARAGE -> if (spotName.isNotBlank()) "Garaže • $spotName" else "Garaže"
        PresenceStatus.HOME -> if (spotName.isNotBlank()) "Namuose • $spotName" else "Namuose"
    }
}

@Keep
@IgnoreExtraProperties
data class Friendship(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val requesterUid: String = "",
    val recipientUid: String = "",
    val requesterName: String = "",
    val recipientName: String = "",
    val status: String = "PENDING",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun otherUid(myUid: String): String = if (requesterUid == myUid) recipientUid else requesterUid
    fun otherName(myUid: String): String = if (requesterUid == myUid) recipientName else requesterName
    val accepted: Boolean get() = status == "ACCEPTED"
}

@Keep
@IgnoreExtraProperties
data class RoadAlert(
    @DocumentId val id: String = "",
    val reporterUid: String = "",
    val reporterName: String = "",
    val reporterCar: String = "",
    val type: String = AlertType.SPEED_CAMERA.name,
    val note: String = "",
    val latitude: Double = 54.6872,
    val longitude: Double = 25.2797,
    val confirmCount: Int = 1,
    val dismissCount: Int = 0,
    val votedUids: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val wazeCategory: WazeAlertCategory? = null
) {
    fun typeEnum(): AlertType = AlertType.fromRaw(type)
    val isOfficialKtvis: Boolean get() = reporterUid == KtvisRadarClient.KTVIS_OFFICIAL_UID || id.startsWith("ktvis_")
    val isWazeLive: Boolean get() = wazeCategory != null || reporterUid == WazeLiveClient.WAZE_REPORTER_UID || id.startsWith("waze_")
}

@Keep
@IgnoreExtraProperties
data class SpeedSector(
    @DocumentId val id: String = "",
    val creatorUid: String = "",
    val creatorName: String = "",
    val name: String = "",
    val startLat: Double = 54.6872,
    val startLng: Double = 25.2797,
    val endLat: Double = 54.6972,
    val endLng: Double = 25.2997,
    val routePoints: List<String> = emptyList(),
    val distanceMeters: Int = 2500,
    val speedLimitKmh: Int = 90,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @get:Exclude val direction: SectorDirection = SectorDirection.FORWARD,
    @get:Exclude val directionNote: String = "",
    @get:Exclude val originalKtvisLimitKmh: Int = speedLimitKmh,
    @get:Exclude val isOverriddenByAdmin: Boolean = false
) {
    val isOfficialKtvis: Boolean get() = creatorUid == KtvisRadarClient.KTVIS_OFFICIAL_UID || id.startsWith("ktvis_")

    fun decodedRoutePoints(): List<Pair<Double, Double>> {
        val parsed = routePoints.mapNotNull { encoded ->
            val parts = encoded.split(",")
            if (parts.size != 2) return@mapNotNull null
            val lat = parts[0].trim().toDoubleOrNull() ?: return@mapNotNull null
            val lng = parts[1].trim().toDoubleOrNull() ?: return@mapNotNull null
            lat to lng
        }
        return if (parsed.size >= 2) {
            parsed
        } else {
            listOf(startLat to startLng, endLat to endLng)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CarMeet(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val hostCar: String = "",
    val spotName: String = "",
    val title: String = "",
    val description: String = "",
    val latitude: Double = 54.6872,
    val longitude: Double = 25.2797,
    val scheduledTimeLabel: String = "",
    val attendeeUids: List<String> = emptyList(),
    val checkedInUids: List<String> = emptyList(),
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val lastMessageText: String = "",
    val lastSenderUid: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val memberUids: List<String> = emptyList(),
    val senderUid: String = "",
    val senderName: String = "",
    val text: String = "",
    val photoBase64: String? = null,
    val hasPhoto: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CarPost(
    @DocumentId val id: String = "",
    val authorUid: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarBase64: String? = null,
    val photoBase64: String = "",
    val caption: String = "",
    val carId: String = "",
    val carLabel: String = "",
    val taggedDriverUids: List<String> = emptyList(),
    val taggedDriverLabels: List<String> = emptyList(),
    val taggedCarLabels: List<String> = emptyList(),
    val visibility: String = PostVisibility.PUBLIC.name,
    val allowedViewerUids: List<String> = emptyList(),
    val likedUids: List<String> = emptyList(),
    val commentCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun visibilityEnum(): PostVisibility = PostVisibility.fromRaw(visibility)

    /**
     * Parses taggedDriverLabels entries formatted as "uid|DisplayLabel" or plain "DisplayLabel".
     */
    fun parsedTaggedDrivers(): List<Pair<String?, String>> = taggedDriverLabels.mapNotNull { raw ->
        val clean = raw.trim()
        if (clean.isBlank()) return@mapNotNull null
        if (clean.contains("|")) {
            val uid = clean.substringBefore("|").trim().takeIf { it.isNotBlank() }
            val label = clean.substringAfter("|").trim()
            if (label.isNotBlank()) uid to label else null
        } else {
            null to clean
        }
    }
}

@Keep
@IgnoreExtraProperties
data class PostComment(
    @DocumentId val id: String = "",
    val postId: String = "",
    val postVisibility: String = PostVisibility.PUBLIC.name,
    val allowedViewerUids: List<String> = emptyList(),
    val authorUid: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarBase64: String? = null,
    val text: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class ActiveSectorProgress(
    val sector: SpeedSector,
    val currentSpeedKmh: Int,
    val averageSpeedKmh: Double,
    val traveledMeters: Double,
    val remainingMeters: Double,
    val elapsedSeconds: Long,
    val progressFraction: Float,
    val alertLevel: SectorAlertLevel,
    val simulationMode: Boolean = false
)

data class CompletedSectorResult(
    val sector: SpeedSector,
    val finalAverageSpeedKmh: Double,
    val deltaFromLimitKmh: Double,
    val elapsedSeconds: Long,
    val alertLevel: SectorAlertLevel,
    val simulationMode: Boolean = false
)

data class AutomotivePoi(
    val id: String,
    val name: String,
    val type: AutomotivePoiType,
    val latitude: Double,
    val longitude: Double,
    val brand: String = "",
    val openingHours: String = "",
    val details: String = ""
)

data class EismoinfoItem(
    val id: String,
    val category: EismoinfoCategory,
    val title: String,
    val subtitle: String = "",
    val roadNumber: String = "",
    val roadKm: String = "",
    val details: String = "",
    val latitude: Double,
    val longitude: Double,
    val polylinePoints: List<Pair<Double, Double>> = emptyList(),
    val speedLimitKmh: Int? = null,
    val imageUrl: String = "",
    val fallbackImageUrl: String = "",
    val airTempC: Double? = null,
    val roadTempC: Double? = null,
    val windSpeedMs: Double? = null,
    val roadSurfaceState: String = "",
    val precipitation: String = "",
    val avgTrafficSpeedKmh: Int? = null,
    val trafficVolumePerHour: Int? = null,
    val validFromLabel: String = "",
    val validUntilLabel: String = "",
    val updatedAtLabel: String = ""
)

data class RoadSpeedInfo(
    val limitKmh: Int,
    val roadName: String = "",
    val isEstimated: Boolean = false,
    val sourceLabel: String = "OSM",
    val wayId: Long = 0L
)

data class RouteStep(
    val instructionLt: String,
    val roadName: String,
    val distanceMeters: Double,
    val maneuverType: String,
    val modifier: String,
    val locationLat: Double,
    val locationLng: Double
)

data class NavigationRoute(
    val destinationLabel: String,
    val destinationLat: Double,
    val destinationLng: Double,
    val points: List<Pair<Double, Double>>,
    val totalDistanceMeters: Double,
    val totalDurationSeconds: Double,
    val steps: List<RouteStep>,
    val summaryRoadLabel: String = "",
    val stopPin: DestinationPin? = null
)

data class DestinationPin(
    val lat: Double,
    val lng: Double,
    val label: String,
    val isLoadingLabel: Boolean = false
) {
    val latitude: Double get() = lat
    val longitude: Double get() = lng
}

data class AddressSearchResult(
    val displayName: String,
    val shortTitle: String,
    val subtitle: String,
    val lat: Double,
    val lng: Double
)

data class UpcomingRoadAlert(
    val alert: RoadAlert,
    val distanceMeters: Double,
    val progressFraction: Float,
    val passedAtMs: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class KtvisSpeedOverride(
    @DocumentId val id: String = "",
    val sectorId: String = "",
    val sectorName: String = "",
    val speedLimitKmh: Int = 90,
    val hidden: Boolean = false,
    val overrideType: String = "SECTOR",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val radiusMeters: Int = 200,
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val updatedAtMs: Long get() = updatedAt?.toDate()?.time ?: 0L
}

@Keep
@IgnoreExtraProperties
data class AdminPinConfig(
    @DocumentId val id: String = "",
    val pinSalt: String = "",
    val pinHash: String = "",
    val updatedByUid: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
