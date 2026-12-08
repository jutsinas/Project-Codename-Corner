package com.example.auto

import android.content.Intent
import android.util.Log
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.SectionedItemList
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.example.data.ActiveSectorProgress
import com.example.data.AlertType
import com.example.data.DriverLocation
import com.example.data.RoadAlert
import com.example.data.SectorAlertLevel
import com.example.data.SpeedSector
import com.example.data.TrasaRepository
import com.example.telemetry.SectorSpeedEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class TrasaCarAppService : CarAppService() {

    override fun createHostValidator(): HostValidator {
        return HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
    }

    override fun onCreateSession(): Session = TrasaCarSession()
}

class TrasaCarSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen {
        return TrasaCarDashboardScreen(carContext)
    }
}

class TrasaCarDashboardScreen(carContext: CarContext) : Screen(carContext), DefaultLifecycleObserver {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repository: TrasaRepository? = runCatching { TrasaRepository(carContext) }
        .onFailure { Log.e(TAG, "Failed to initialize TrasaRepository in Android Auto", it) }
        .getOrNull()

    private var collectJob: Job? = null
    private var alerts: List<RoadAlert> = emptyList()
    private var sectors: List<SpeedSector> = emptyList()
    private var friendLocations: List<DriverLocation> = emptyList()
    private var activeSector: ActiveSectorProgress? = SectorSpeedEngine.activeSector.value

    init {
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        collectJob?.cancel()
        val repo = repository ?: return
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return

        collectJob = scope.launch {
            launch {
                repo.observeActiveAlerts(uid)
                    .catch { emit(emptyList()) }
                    .collect {
                        alerts = it.take(4)
                        invalidate()
                    }
            }
            launch {
                repo.observeSpeedSectors(uid)
                    .catch { emit(emptyList()) }
                    .collect {
                        sectors = it.take(3)
                        invalidate()
                    }
            }
            launch {
                repo.observeAllowedLocations(uid)
                    .catch { emit(emptyList()) }
                    .collect {
                        friendLocations = it.filter { loc -> loc.userId != uid && loc.sharingActive }.take(3)
                        invalidate()
                    }
            }
            launch {
                SectorSpeedEngine.activeSector.collect {
                    activeSector = it
                    invalidate()
                }
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        collectJob?.cancel()
        collectJob = null
    }

    override fun onDestroy(owner: LifecycleOwner) {
        collectJob?.cancel()
        scope.cancel()
    }

    override fun onGetTemplate(): Template {
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val repo = repository
        if (currentUser == null || repo == null) {
            return MessageTemplate.Builder(
                "Prisijunkite prie „TRASA“ telefone su Google paskyra, kad matytumėte draugus ir radarus automobilio ekrane."
            )
                .setTitle("TRASA — Android Auto")
                .setHeaderAction(Action.APP_ICON)
                .build()
        }

        // Respect Car App Library strict ListTemplate item limit (typically 6 rows total across all sections)
        val maxTotalRows = runCatching {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        }.getOrDefault(6).coerceIn(1, 12)

        // IMPORTANT: ListTemplate ActionStrip forbids custom background colors!
        val actionStrip = ActionStrip.Builder()
            .addAction(
                Action.Builder()
                    .setTitle("Policija")
                    .setOnClickListener { quickReportFromCar(AlertType.POLICE) }
                    .build()
            )
            .addAction(
                Action.Builder()
                    .setTitle("Radaras")
                    .setOnClickListener { quickReportFromCar(AlertType.SPEED_CAMERA) }
                    .build()
            )
            .build()

        val builder = ListTemplate.Builder()
            .setTitle("TRASA • Radarai ir Draugai")
            .setHeaderAction(Action.APP_ICON)
            .setActionStrip(actionStrip)

        var remainingSlots = maxTotalRows
        var addedSections = 0

        // Section 1: Active Average Speed Sector or Available Sectors (NEVER add empty SectionedItemList!)
        val sectorRows = mutableListOf<Row>()
        val currentSec = activeSector
        if (currentSec != null && remainingSlots > 0) {
            val statusLabel = when (currentSec.alertLevel) {
                SectorAlertLevel.SAFE_GREEN -> "ŽALIA • Normos ribose"
                SectorAlertLevel.WARN_YELLOW -> "GELTONA • Viršyta iki +10 km/h"
                SectorAlertLevel.DANGER_RED_BLUE_FLASH -> "PAVOJUS • Viršyta >+10 km/h!"
            }
            sectorRows += Row.Builder()
                .setTitle("${currentSec.sector.name} (${currentSec.sector.speedLimitKmh} km/h)")
                .addText("Dabartinis: ${currentSec.currentSpeedKmh} km/h • Vidutinis: ${currentSec.averageSpeedKmh.roundToInt()} km/h")
                .addText("$statusLabel • Liko ${currentSec.remainingMeters.roundToInt()} m")
                .build()
            remainingSlots--
        } else if (sectors.isNotEmpty() && remainingSlots > 0) {
            val budget = minOf(sectors.size, if (alerts.isEmpty() && friendLocations.isEmpty()) remainingSlots else 2, remainingSlots)
            sectors.take(budget).forEach { sector ->
                sectorRows += Row.Builder()
                    .setTitle(sector.name.ifBlank { "Greičio sektorius" })
                    .addText("Riba ${sector.speedLimitKmh} km/h • Ilgis ${sector.distanceMeters} m")
                    .build()
                remainingSlots--
            }
        }
        if (sectorRows.isNotEmpty()) {
            val listBuilder = ItemList.Builder()
            sectorRows.forEach { listBuilder.addItem(it) }
            builder.addSectionedList(SectionedItemList.create(listBuilder.build(), "Sektorinis greitis"))
            addedSections++
        }

        // Section 2: Community Road Alerts
        if (alerts.isNotEmpty() && remainingSlots > 0) {
            val budget = minOf(alerts.size, if (friendLocations.isEmpty()) remainingSlots else 2, remainingSlots)
            val alertsBuilder = ItemList.Builder()
            alerts.take(budget).forEach { alert ->
                val notePart = if (alert.note.isNotBlank()) " — ${alert.note}" else ""
                alertsBuilder.addItem(
                    Row.Builder()
                        .setTitle("${alert.typeEnum().labelLt}$notePart")
                        .addText("Pranešė ${alert.reporterName} • Patvirtino: ${alert.confirmCount}")
                        .setOnClickListener {
                            scope.launch {
                                val res = repo.voteOnAlert(alert, confirm = true)
                                val msg = if (res.isSuccess) "Patvirtinta: dar stovi" else "Jau balsuota"
                                CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
                            }
                        }
                        .build()
                )
                remainingSlots--
            }
            builder.addSectionedList(SectionedItemList.create(alertsBuilder.build(), "Kelio pranešimai"))
            addedSections++
        }

        // Section 3: Active Friends (Kelyje / Spote)
        if (friendLocations.isNotEmpty() && remainingSlots > 0) {
            val friendsBuilder = ItemList.Builder()
            friendLocations.take(remainingSlots).forEach { friend ->
                val carPart = if (friend.carName.isNotBlank()) {
                    friend.carName + if (friend.carPowerKw > 0) " (${friend.carPowerKw} kW)" else ""
                } else {
                    "Vairuotojas"
                }
                friendsBuilder.addItem(
                    Row.Builder()
                        .setTitle("${friend.displayName} • ${friend.formattedStatusLt()}")
                        .addText(carPart)
                        .build()
                )
                remainingSlots--
            }
            builder.addSectionedList(SectionedItemList.create(friendsBuilder.build(), "Draugai gyvai"))
            addedSections++
        }

        // Fallback single list when there are 0 items across all sections
        if (addedSections == 0) {
            builder.setSingleList(
                ItemList.Builder()
                    .setNoItemsMessage("Aktyvių kelio pranešimų, sektorių ar draugų nėra")
                    .build()
            )
        }

        return builder.build()
    }

    private fun quickReportFromCar(type: AlertType) {
        val repo = repository ?: return
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return
        val (lat, lng) = SectorSpeedEngine.lastKnownLocation.value ?: (54.6872 to 25.2797)
        scope.launch {
            val res = repo.createRoadAlert(
                type = type,
                note = "Pranešta per Android Auto",
                latitude = lat,
                longitude = lng,
                reporterName = user.displayName ?: "Vairuotojas",
                reporterCar = ""
            )
            val msg = if (res.isSuccess) {
                "Pranešimas „${type.labelLt}“ išsiųstas!"
            } else {
                "Nepavyko išsiųsti pranešimo"
            }
            CarToast.makeText(carContext, msg, CarToast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val TAG = "TrasaCarAuto"
    }
}
