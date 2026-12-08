package com.example.telemetry

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CarMeet
import com.example.data.GarageCar
import com.example.data.PresenceStatus
import com.example.data.TrasaRepository
import com.example.data.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Foreground location service that keeps live GPS tracking and friend location sharing
 * running smoothly even when the phone screen is turned off or locked.
 */
class TrasaLocationForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var locationJob: Job? = null
    private var syncObserversJob: Job? = null

    @Volatile
    private var cachedProfile: UserProfile? = null

    @Volatile
    private var cachedActiveCar: GarageCar? = null

    @Volatile
    private var cachedFriendUids: List<String> = emptyList()

    @Volatile
    private var cachedMeets: List<CarMeet> = emptyList()

    private var lastCloudPublishMs: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val hasLocationPerm =
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        if (!hasLocationPerm) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start foreground location service: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }

        startBackgroundTracking()
        return START_STICKY
    }

    private fun startBackgroundTracking() {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: return
        val repo = runCatching { TrasaRepository(this) }.getOrNull() ?: return

        if (syncObserversJob?.isActive != true) {
            syncObserversJob = serviceScope.launch {
                launch {
                    repo.observeMyProfile(uid).catch {}.collect { cachedProfile = it }
                }
                launch {
                    repo.observeMyCars(uid).catch {}.collect { cars ->
                        cachedActiveCar = cars.firstOrNull { it.activeCar } ?: cars.firstOrNull()
                    }
                }
                launch {
                    repo.observeFriendships(uid).catch {}.collect { list ->
                        cachedFriendUids = list.filter { it.accepted }.map { it.otherUid(uid) }.distinct()
                    }
                }
                launch {
                    repo.observeMeets(uid).catch {}.collect { cachedMeets = it }
                }
            }
        }

        if (locationJob?.isActive == true) return
        val tracker = LocationTracker(applicationContext)
        locationJob = serviceScope.launch {
            tracker.observeLocationUpdates()
                .catch { e -> Log.w(TAG, "Background GPS flow error: ${e.message}") }
                .collect { sample ->
                    NavigationStateBridge.emitBackgroundGps(sample)
                    publishBackgroundLocationIfDue(repo, uid, sample)
                }
        }
    }

    private suspend fun publishBackgroundLocationIfDue(
        repo: TrasaRepository,
        uid: String,
        sample: GpsSample
    ) {
        val now = System.currentTimeMillis()
        val intervalMs = if (sample.speedKmh >= 5) 2200L else 6000L
        if (now - lastCloudPublishMs < intervalMs) return
        lastCloudPublishMs = now

        val profile = cachedProfile
        val car = cachedActiveCar
        val friends = cachedFriendUids

        // Check nearby Meet/Spot (<= 180m), Garage (<= 130m), or Home (<= 130m)
        val nearbyMeet = cachedMeets.firstOrNull { meet ->
            SectorSpeedEngine.haversineMeters(sample.latitude, sample.longitude, meet.latitude, meet.longitude) <= 180.0
        }
        if (nearbyMeet != null && uid !in nearbyMeet.checkedInUids) {
            runCatching { repo.ensureMeetCheckIn(nearbyMeet.id, nearbyMeet.checkedInUids, uid) }
        }

        val isAtGarage = profile?.garageLat != null && profile.garageLng != null &&
            sample.speedKmh < 12 &&
            SectorSpeedEngine.haversineMeters(sample.latitude, sample.longitude, profile.garageLat, profile.garageLng) <= 135.0

        val isAtHome = profile?.homeLat != null && profile.homeLng != null &&
            sample.speedKmh < 12 &&
            SectorSpeedEngine.haversineMeters(sample.latitude, sample.longitude, profile.homeLat, profile.homeLng) <= 135.0

        val (status, spotLabel) = when {
            nearbyMeet != null -> PresenceStatus.AT_SPOT to nearbyMeet.spotName
            isAtGarage -> PresenceStatus.GARAGE to (profile?.garageAddress.orEmpty())
            isAtHome -> PresenceStatus.HOME to (profile?.homeAddress.orEmpty())
            sample.speedKmh >= 5 -> PresenceStatus.DRIVING to ""
            else -> PresenceStatus.GARAGE to ""
        }

        runCatching {
            repo.publishLocation(
                profile = profile,
                activeCar = car,
                latitude = sample.latitude,
                longitude = sample.longitude,
                speedKmh = sample.speedKmh,
                heading = sample.heading,
                presenceStatus = status,
                spotName = spotLabel,
                sharingActive = true,
                acceptedFriendUids = friends
            )
        }
    }

    override fun onDestroy() {
        locationJob?.cancel()
        syncObserversJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TRASA Foninė Lokacija ir Navigacija",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Atnaujina jūsų vietą draugams ir greičio sektorius net užrakinus ekraną"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("TRASA • Gyva lokacija įjungta")
            .setContentText("Lokacija ir greičio sektoriai atnaujinami fone")
            .setContentIntent(pendingOpen)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .build()
    }

    companion object {
        private const val TAG = "TrasaFgLocation"
        private const val CHANNEL_ID = "trasa_live_location_channel"
        private const val NOTIFICATION_ID = 4041
        private const val ACTION_STOP = "com.example.telemetry.STOP_FG_LOCATION"

        fun startIfPermitted(context: Context) {
            val hasPerm =
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (!hasPerm) return
            runCatching {
                val intent = Intent(context.applicationContext, TrasaLocationForegroundService::class.java)
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                val intent = Intent(context.applicationContext, TrasaLocationForegroundService::class.java).apply {
                    action = ACTION_STOP
                }
                context.applicationContext.stopService(intent)
            }
        }
    }
}
