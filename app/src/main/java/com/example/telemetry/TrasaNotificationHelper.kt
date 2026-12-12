package com.example.telemetry

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.CarMeet
import com.example.data.ChatRoom
import com.example.data.Friendship
import com.example.data.TrasaRepository
import com.example.data.UserProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Process-wide real-time notification & unread-message engine that stays active
 * both in the foreground UI and inside TrasaLocationForegroundService when the app
 * is minimized or swiped closed.
 *
 * Handles:
 * 1. Incoming chat messages (žinutėms) + unread count badge per friend & total
 * 2. Incoming friend requests (friend requestams)
 * 3. Spot / Meet participation notifications for the organizer (spotams/meetams jei kažkas dalyvauja)
 */
object TrasaNotificationHelper {

    private const val CHANNEL_MESSAGES = "trasa_messages_channel"
    private const val CHANNEL_FRIENDS = "trasa_friends_channel"
    private const val CHANNEL_MEETS = "trasa_meets_channel"

    private val notificationIdCounter = AtomicInteger(4000)

    private val watcherScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeWatcherUid: String? = null
    private var activeWatcherJob: Job? = null

    @Volatile
    private var cachedUsersByUid: Map<String, UserProfile> = emptyMap()

    @Volatile
    private var cachedFriendships: List<Friendship> = emptyList()

    @Volatile
    private var cachedChatRooms: List<ChatRoom> = emptyList()

    @Volatile
    var activeOpenChatFriendUid: String? = null

    @Volatile
    var isAppInForeground: Boolean = false

    @Volatile
    var inAppBannerCallback: ((String) -> Unit)? = null

    private val _unreadByFriendUid = MutableStateFlow<Map<String, Int>>(emptyMap())
    val unreadByFriendUid: StateFlow<Map<String, Int>> = _unreadByFriendUid.asStateFlow()

    private val _totalUnreadMessages = MutableStateFlow(0)
    val totalUnreadMessages: StateFlow<Int> = _totalUnreadMessages.asStateFlow()

    private val sessionSeededMessages = ConcurrentHashMap.newKeySet<String>()
    private val sessionSeededFriends = ConcurrentHashMap.newKeySet<String>()
    private val sessionSeededMeets = ConcurrentHashMap.newKeySet<String>()

    private val knownRoomSignatures = ConcurrentHashMap<String, String>()
    private val knownPendingFriendIds = ConcurrentHashMap<String, MutableSet<String>>()
    private val knownHostMeetAttendees = ConcurrentHashMap<String, MutableSet<String>>()
    private val knownHostMeetCheckedIn = ConcurrentHashMap<String, MutableSet<String>>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val softYellowArgb = 0xFFE6C85C.toInt()

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "TRASA Žinutės",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pranešimai apie naujas žinutes iš draugų"
            enableVibration(true)
            enableLights(true)
            lightColor = softYellowArgb
            setShowBadge(true)
        }

        val friendsChannel = NotificationChannel(
            CHANNEL_FRIENDS,
            "TRASA Draugų kvietimai",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pranešimai apie naujus draugų kvietimus"
            enableVibration(true)
            enableLights(true)
            lightColor = softYellowArgb
            setShowBadge(true)
        }

        val meetsChannel = NotificationChannel(
            CHANNEL_MEETS,
            "TRASA Spotai ir Meetai",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Pranešimai organizatoriui, kai kažkas prisijungia prie spoto ar meeto"
            enableVibration(true)
            enableLights(true)
            lightColor = softYellowArgb
            setShowBadge(true)
        }

        manager.createNotificationChannel(msgChannel)
        manager.createNotificationChannel(friendsChannel)
        manager.createNotificationChannel(meetsChannel)
    }

    /**
     * Starts or maintains persistent Firestore snapshot listeners tied to applicationContext
     * so notifications continue to fire even when MainActivity is minimized or closed.
     */
    @Synchronized
    fun ensureBackgroundWatchers(context: Context, currentUserId: String) {
        if (currentUserId.isBlank()) return
        val appContext = context.applicationContext
        ensureChannels(appContext)
        refreshUnreadStateFromPrefs(appContext, currentUserId, cachedChatRooms)

        if (activeWatcherUid == currentUserId && activeWatcherJob?.isActive == true) {
            return
        }

        activeWatcherJob?.cancel()
        activeWatcherUid = currentUserId

        val repo = runCatching { TrasaRepository(appContext) }.getOrNull() ?: return
        activeWatcherJob = watcherScope.launch {
            launch {
                repo.observeDiscoverableUsers(currentUserId)
                    .catch {}
                    .collect { users ->
                        cachedUsersByUid = users.associateBy { it.userId.ifBlank { it.id } }
                    }
            }
            launch {
                repo.observeFriendships(currentUserId)
                    .catch {}
                    .collect { list ->
                        cachedFriendships = list
                        onFriendshipsUpdated(
                            context = appContext,
                            currentUserId = currentUserId,
                            friendships = list,
                            usersByUid = cachedUsersByUid,
                            onInAppNotify = inAppBannerCallback
                        )
                    }
            }
            launch {
                repo.observeChatRooms(currentUserId)
                    .catch {}
                    .collect { rooms ->
                        cachedChatRooms = rooms
                        onChatRoomsUpdated(
                            context = appContext,
                            currentUserId = currentUserId,
                            rooms = rooms,
                            usersByUid = cachedUsersByUid,
                            friendships = cachedFriendships,
                            onInAppNotify = inAppBannerCallback
                        )
                    }
            }
            launch {
                repo.observeMeets(currentUserId)
                    .catch {}
                    .collect { meets ->
                        onMeetsUpdated(
                            context = appContext,
                            currentUserId = currentUserId,
                            meets = meets,
                            usersByUid = cachedUsersByUid,
                            friendships = cachedFriendships,
                            onInAppNotify = inAppBannerCallback
                        )
                    }
            }
        }
    }

    @Synchronized
    fun onChatRoomsUpdated(
        context: Context,
        currentUserId: String,
        rooms: List<ChatRoom>,
        usersByUid: Map<String, UserProfile>,
        friendships: List<Friendship>,
        onInAppNotify: ((String) -> Unit)? = null
    ) {
        if (currentUserId.isBlank()) return
        val appContext = context.applicationContext
        ensureChannels(appContext)
        cachedChatRooms = rooms
        if (usersByUid.isNotEmpty()) cachedUsersByUid = usersByUid
        if (friendships.isNotEmpty()) cachedFriendships = friendships

        val prefs = appContext.getSharedPreferences("trasa_notif_$currentUserId", Context.MODE_PRIVATE)
        val isFirstSeed = sessionSeededMessages.add(currentUserId)
        val hadAnySavedRooms = prefs.getBoolean("has_seeded_rooms", false)

        val editor = prefs.edit()
        val nowMs = System.currentTimeMillis()

        for (room in rooms) {
            if (room.id.isBlank()) continue
            val otherUid = room.memberUids.firstOrNull { it != currentUserId }.orEmpty()
            val updatedEpoch = room.updatedAt?.toDate()?.time ?: 0L
            val sig = "${room.lastSenderUid}|${room.lastMessageText}|$updatedEpoch"
            val key = "${currentUserId}_room_${room.id}"
            val prefRoomKey = "room_${room.id}"
            val prevSig = knownRoomSignatures[key] ?: prefs.getString(prefRoomKey, null)

            knownRoomSignatures[key] = sig
            editor.putString(prefRoomKey, sig)

            val isIncoming = room.lastSenderUid.isNotBlank() && room.lastSenderUid != currentUserId
            val isActivelyReadingThisChat =
                isAppInForeground && otherUid.isNotBlank() && activeOpenChatFriendUid == otherUid

            if (isActivelyReadingThisChat) {
                editor.putInt("unread_${room.id}", 0)
                if (updatedEpoch > 0L) {
                    editor.putLong("last_read_${room.id}", updatedEpoch)
                }
                continue
            }

            if (!isIncoming) {
                // Current user sent the last message -> room is read by current user
                editor.putInt("unread_${room.id}", 0)
                if (updatedEpoch > 0L) {
                    editor.putLong("last_read_${room.id}", updatedEpoch)
                }
                continue
            }

            // Determine whether this is a newly arrived incoming message
            val isNewMessageEvent = if (prevSig == null) {
                // Brand new chat room that wasn't seen before
                val recentEnough = updatedEpoch > 0L && (nowMs - updatedEpoch) in -60_000L..180_000L
                !isFirstSeed || hadAnySavedRooms || recentEnough
            } else if (prevSig != sig) {
                val parts = prevSig.split("|")
                val prevSender = parts.getOrNull(0).orEmpty()
                val prevText = parts.getOrNull(1).orEmpty()
                val prevEpoch = parts.getOrNull(2)?.toLongOrNull() ?: 0L
                val isServerTimestampAckJitter =
                    prevSender == room.lastSenderUid &&
                        prevText == room.lastMessageText &&
                        prevEpoch > 0L &&
                        updatedEpoch > 0L &&
                        abs(updatedEpoch - prevEpoch) < 2000L
                !isServerTimestampAckJitter
            } else {
                false
            }

            val lastReadEpoch = prefs.getLong("last_read_${room.id}", 0L)
            val currentUnread = prefs.getInt("unread_${room.id}", 0)

            if (isNewMessageEvent) {
                val nextUnread = (currentUnread + 1).coerceAtLeast(1)
                editor.putInt("unread_${room.id}", nextUnread)

                val senderName = resolveUserName(room.lastSenderUid, currentUserId, cachedUsersByUid, cachedFriendships)
                val msgPreview = room.lastMessageText.ifBlank { "Atsiuntė nuotrauką" }
                val title = "Nauja žinutė - $senderName"
                postSystemNotification(
                    context = appContext,
                    channelId = CHANNEL_MESSAGES,
                    title = title,
                    body = msgPreview,
                    tag = "msg_${room.id}"
                )
                if (isAppInForeground) {
                    (onInAppNotify ?: inAppBannerCallback)?.invoke("$title: $msgPreview")
                }
            } else if (currentUnread == 0 && updatedEpoch > lastReadEpoch && lastReadEpoch > 0L) {
                editor.putInt("unread_${room.id}", 1)
            } else if (currentUnread == 0 && ! prefs.contains("last_read_${room.id}") && isFirstSeed) {
                // Seed initial last_read so historical read messages don't falsely show as unread,
                // unless the message arrived within the last 5 minutes while app was closed.
                if (updatedEpoch > 0L && (nowMs - updatedEpoch) in 0..300_000L) {
                    editor.putInt("unread_${room.id}", 1)
                } else if (updatedEpoch > 0L) {
                    editor.putLong("last_read_${room.id}", updatedEpoch)
                }
            }
        }

        editor.putBoolean("has_seeded_rooms", true).apply()
        refreshUnreadStateFromPrefs(appContext, currentUserId, rooms)
    }

    @Synchronized
    fun markChatRoomRead(context: Context, currentUserId: String, friendUid: String) {
        if (currentUserId.isBlank() || friendUid.isBlank()) return
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("trasa_notif_$currentUserId", Context.MODE_PRIVATE)
        val roomId = if (currentUserId <= friendUid) {
            "${currentUserId}_$friendUid"
        } else {
            "${friendUid}_$currentUserId"
        }
        val room = cachedChatRooms.firstOrNull {
            it.id == roomId || (currentUserId in it.memberUids && friendUid in it.memberUids)
        }
        val targetRoomId = room?.id ?: roomId
        val updatedEpoch = maxOf(System.currentTimeMillis(), room?.updatedAt?.toDate()?.time ?: 0L)

        prefs.edit()
            .putInt("unread_$targetRoomId", 0)
            .putLong("last_read_$targetRoomId", updatedEpoch)
            .apply()

        // Also dismiss any active system notification for this room
        runCatching {
            NotificationManagerCompat.from(appContext).cancel("msg_$targetRoomId", 0)
        }

        refreshUnreadStateFromPrefs(appContext, currentUserId, cachedChatRooms)
    }

    private fun refreshUnreadStateFromPrefs(
        context: Context,
        currentUserId: String,
        rooms: List<ChatRoom>
    ) {
        val prefs = context.getSharedPreferences("trasa_notif_$currentUserId", Context.MODE_PRIVATE)
        val map = LinkedHashMap<String, Int>()
        var total = 0
        for (room in rooms) {
            if (room.id.isBlank()) continue
            val otherUid = room.memberUids.firstOrNull { it != currentUserId } ?: continue
            val count = if (room.lastSenderUid.isNotBlank() && room.lastSenderUid != currentUserId) {
                prefs.getInt("unread_${room.id}", 0).coerceAtLeast(0)
            } else {
                0
            }
            if (count > 0) {
                map[otherUid] = count
                total += count
            }
        }
        _unreadByFriendUid.value = map
        _totalUnreadMessages.value = total
    }

    @Synchronized
    fun onFriendshipsUpdated(
        context: Context,
        currentUserId: String,
        friendships: List<Friendship>,
        usersByUid: Map<String, UserProfile>,
        onInAppNotify: ((String) -> Unit)? = null
    ) {
        if (currentUserId.isBlank()) return
        val appContext = context.applicationContext
        ensureChannels(appContext)
        cachedFriendships = friendships
        if (usersByUid.isNotEmpty()) cachedUsersByUid = usersByUid

        val prefs = appContext.getSharedPreferences("trasa_notif_$currentUserId", Context.MODE_PRIVATE)
        val isFirstSeed = sessionSeededFriends.add(currentUserId)

        val incomingPending = friendships.filter {
            it.recipientUid == currentUserId && it.status == "PENDING"
        }

        val knownSet = knownPendingFriendIds.getOrPut(currentUserId) {
            val saved = prefs.getStringSet("pending_friend_ids", null)
            saved?.toMutableSet() ?: mutableSetOf()
        }

        val hadSavedPrefs = prefs.contains("pending_friend_ids")

        for (req in incomingPending) {
            val reqId = req.id.ifBlank { "${req.requesterUid}_${req.recipientUid}" }
            val isNew = knownSet.add(reqId)
            if (isNew && (!isFirstSeed || hadSavedPrefs)) {
                val senderName = req.requesterName.ifBlank {
                    resolveUserName(req.requesterUid, currentUserId, cachedUsersByUid, cachedFriendships)
                }
                val title = "Naujas draugo kvietimas"
                val body = "$senderName nori pridėti tave prie draugų TRASA"
                postSystemNotification(
                    context = appContext,
                    channelId = CHANNEL_FRIENDS,
                    title = title,
                    body = body,
                    tag = "friend_$reqId"
                )
                if (isAppInForeground) {
                    (onInAppNotify ?: inAppBannerCallback)?.invoke("$title: $senderName")
                }
            }
        }

        val currentIds = incomingPending.map { it.id.ifBlank { "${it.requesterUid}_${it.recipientUid}" } }.toSet()
        knownSet.retainAll(currentIds)
        prefs.edit().putStringSet("pending_friend_ids", knownSet.toSet()).apply()
    }

    @Synchronized
    fun onMeetsUpdated(
        context: Context,
        currentUserId: String,
        meets: List<CarMeet>,
        usersByUid: Map<String, UserProfile>,
        friendships: List<Friendship>,
        onInAppNotify: ((String) -> Unit)? = null
    ) {
        if (currentUserId.isBlank()) return
        val appContext = context.applicationContext
        ensureChannels(appContext)
        if (usersByUid.isNotEmpty()) cachedUsersByUid = usersByUid
        if (friendships.isNotEmpty()) cachedFriendships = friendships

        val prefs = appContext.getSharedPreferences("trasa_notif_$currentUserId", Context.MODE_PRIVATE)
        val isFirstSeed = sessionSeededMeets.add(currentUserId)

        val myHostedMeets = meets.filter { it.hostUid == currentUserId && it.active }
        for (meet in myHostedMeets) {
            if (meet.id.isBlank()) continue
            val attendeeKey = "${currentUserId}_meet_att_${meet.id}"
            val checkinKey = "${currentUserId}_meet_chk_${meet.id}"

            val prefAttKey = "meet_att_${meet.id}"
            val prefChkKey = "meet_chk_${meet.id}"
            val hadSavedAtt = prefs.contains(prefAttKey)
            val hadSavedChk = prefs.contains(prefChkKey)

            val knownAttendees = knownHostMeetAttendees.getOrPut(attendeeKey) {
                prefs.getStringSet(prefAttKey, null)?.toMutableSet() ?: mutableSetOf()
            }
            val knownCheckedIn = knownHostMeetCheckedIn.getOrPut(checkinKey) {
                prefs.getStringSet(prefChkKey, null)?.toMutableSet() ?: mutableSetOf()
            }

            val currentAttendees = meet.attendeeUids.filter { it.isNotBlank() && it != currentUserId }.toSet()
            val currentCheckedIn = meet.checkedInUids.filter { it.isNotBlank() && it != currentUserId }.toSet()

            if (!isFirstSeed || hadSavedAtt) {
                val newlyJoined = currentAttendees - knownAttendees
                for (uid in newlyJoined) {
                    val userName = resolveUserName(uid, currentUserId, cachedUsersByUid, cachedFriendships)
                    val meetLabel = meet.title.ifBlank { meet.spotName.ifBlank { "Tavo meetas" } }
                    val title = "Naujas dalyvis: $meetLabel"
                    val body = "$userName pažymėjo, kad dalyvaus tavo spote / meete (${meet.attendeeUids.size} dalyv.)"
                    postSystemNotification(
                        context = appContext,
                        channelId = CHANNEL_MEETS,
                        title = title,
                        body = body,
                        tag = "meet_join_${meet.id}_$uid"
                    )
                    if (isAppInForeground) {
                        (onInAppNotify ?: inAppBannerCallback)?.invoke("$userName dalyvaus: $meetLabel")
                    }
                }
            }

            if (!isFirstSeed || hadSavedChk) {
                val newlyCheckedIn = currentCheckedIn - knownCheckedIn
                for (uid in newlyCheckedIn) {
                    val userName = resolveUserName(uid, currentUserId, cachedUsersByUid, cachedFriendships)
                    val meetLabel = meet.title.ifBlank { meet.spotName.ifBlank { "Tavo spotas" } }
                    val title = "Atvyko į spotą: $meetLabel"
                    val body = "$userName pažymėjo 'Aš spote!' tavo organizuojamame susitikime"
                    postSystemNotification(
                        context = appContext,
                        channelId = CHANNEL_MEETS,
                        title = title,
                        body = body,
                        tag = "meet_chk_${meet.id}_$uid"
                    )
                    if (isAppInForeground) {
                        (onInAppNotify ?: inAppBannerCallback)?.invoke("$userName jau spote: $meetLabel")
                    }
                }
            }

            knownAttendees.clear()
            knownAttendees.addAll(currentAttendees)
            knownCheckedIn.clear()
            knownCheckedIn.addAll(currentCheckedIn)

            prefs.edit()
                .putStringSet(prefAttKey, currentAttendees)
                .putStringSet(prefChkKey, currentCheckedIn)
                .apply()
        }
    }

    private fun resolveUserName(
        uid: String,
        currentUserId: String,
        usersByUid: Map<String, UserProfile>,
        friendships: List<Friendship>
    ): String {
        val profile = usersByUid[uid]
        if (profile != null && profile.displayName.isNotBlank()) {
            return profile.displayName
        }
        val friend = friendships.firstOrNull { it.otherUid(currentUserId) == uid }
        if (friend != null) {
            val name = friend.otherName(currentUserId)
            if (name.isNotBlank()) return name
        }
        return "Vairuotojas"
    }

    private fun postSystemNotification(
        context: Context,
        channelId: String,
        title: String,
        body: String,
        tag: String
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                tag.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setColor(0xFFE6C85C.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context).notify(
                tag,
                abs(tag.hashCode() % 100_000) + notificationIdCounter.incrementAndGet() % 10,
                notification
            )
        } catch (_: SecurityException) {
            // Permission not granted
        } catch (_: Exception) {
            // Ignore notification manager errors
        }
    }
}
