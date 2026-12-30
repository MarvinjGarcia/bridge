package com.marvinjgarcia.bridge

import android.app.Notification
import android.app.NotificationManager
import android.bluetooth.le.ScanFilter
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Build
import android.os.ParcelUuid
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import com.marvinjgarcia.bridge.core.CodeFinder
import com.marvinjgarcia.bridge.core.Message
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class CodesState(
    /** The user wants it, although something may be missing. */
    val wanted: Boolean = false,
    /** Android lets the app read notifications. */
    val allowed: Boolean = false,
    val linking: Boolean = false,
    @param:StringRes val problem: Int? = null,
)

/**
 * Shows on the Mac the one-time codes that arrive in notifications. It is off until the user turns it on.
 *
 * Since Android 15 only an app linked with a companion device can read them, so first it links the
 * phone with the Mac. The link is of Android and has nothing to do with the pairing of Bridge.
 */
class Codes(private val context: Context, private val controller: BridgeController) {
    private val preferences = context.getSharedPreferences("codes", Context.MODE_PRIVATE)
    private val listener = ComponentName(context, CodeListener::class.java)
    private val companions: CompanionDeviceManager? = context.getSystemService(CompanionDeviceManager::class.java)

    private val _state = MutableStateFlow(CodesState())
    val state: StateFlow<CodesState> = _state.asStateFlow()

    @Volatile
    private var answer = CompletableDeferred<Message.Announcing>()

    /** The last ones, because an app can post the same notification several times. */
    private val seen = ArrayDeque<String>()

    init {
        refresh()
    }

    private val isLinked get() = Build.VERSION.SDK_INT < 35 || !companions?.myAssociations.isNullOrEmpty()

    /** The user can change the permission in the settings of Android at any time. */
    fun refresh() = _state.update {
        it.copy(
            wanted = preferences.getBoolean(WANTED, false),
            allowed = context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(listener),
        )
    }

    private fun want(wanted: Boolean) {
        preferences.edit { putBoolean(WANTED, wanted) }
        refresh()
    }

    /** `show` opens the question of Android about linking the two devices. */
    fun turnOn(show: (IntentSender) -> Unit) {
        if (_state.value.linking) return
        _state.update { it.copy(linking = true, problem = null) }
        controller.scope.launch {
            val outcome = if (Build.VERSION.SDK_INT < 35 || isLinked) Outcome.Linked else link(show)
            _state.update { it.copy(linking = false, problem = (outcome as? Outcome.Failed)?.reason) }
            if (outcome != Outcome.Linked) return@launch
            want(true)
            if (_state.value.allowed) restartListener() else withContext(Dispatchers.Main) { askForAccess() }
        }
    }

    fun turnOff() {
        want(false)
        _state.update { it.copy(problem = null) }
        if (Build.VERSION.SDK_INT >= 35) companions?.myAssociations?.forEach { companions.disassociate(it.id) }
        if (Build.VERSION.SDK_INT >= 34 && _state.value.allowed) NotificationListenerService.requestUnbind(listener)
    }

    /** Android asks the user. Older versions, and those where it fails, do it in their settings. */
    fun askForAccess() {
        try {
            if (Build.VERSION.SDK_INT >= 35) return companions!!.requestNotificationAccess(listener)
        } catch (e: RuntimeException) {
            Log.w(BridgeController.TAG, "Android did not ask about the notifications", e)
        }
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /** Android decides what the listener can read when it starts, so it has to start after linking. */
    private fun restartListener() {
        if (Build.VERSION.SDK_INT >= 34) NotificationListenerService.requestUnbind(listener)
        NotificationListenerService.requestRebind(listener)
    }

    private sealed interface Outcome {
        data object Linked : Outcome
        data object Rejected : Outcome
        data class Failed(@param:StringRes val reason: Int) : Outcome
    }

    fun announcedByMac(message: Message.Announcing) {
        answer.complete(message)
    }

    @RequiresApi(35)
    private suspend fun link(show: (IntentSender) -> Unit): Outcome {
        val companions = companions ?: return Outcome.Failed(R.string.codes_cannot_link)
        val route = controller.reachMac() ?: return Outcome.Failed(R.string.failed_unreachable)
        // A new identifier each time, so it can only be this Mac.
        val id = UUID.randomUUID()
        answer = CompletableDeferred()
        tell(Message.Announce(id.toString()))
        val reply = withTimeoutOrNull(MAC_LIMIT) { answer.await() } ?: return Outcome.Failed(R.string.codes_no_answer)
        when (reply.problem) {
            null -> Unit
            "bluetooth_denied" -> return Outcome.Failed(R.string.codes_mac_denied)
            "bluetooth_off" -> return Outcome.Failed(R.string.codes_mac_off)
            else -> return Outcome.Failed(R.string.codes_cannot_link)
        }
        return try {
            associate(companions, id, route.mac.name, show)
        } catch (e: RuntimeException) {
            Log.w(BridgeController.TAG, "Android did not link the devices", e)
            Outcome.Failed(R.string.codes_cannot_link)
        } finally {
            tell(Message.Announce())
        }
    }

    @RequiresApi(35)
    private suspend fun associate(
        companions: CompanionDeviceManager, id: UUID, name: String, show: (IntentSender) -> Unit,
    ): Outcome = suspendCancellableCoroutine { done ->
        val service = ScanFilter.Builder().setServiceUuid(ParcelUuid(id)).build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(BluetoothLeDeviceFilter.Builder().setScanFilter(service).build())
            .setSingleDevice(true)
            .setDisplayName(name)
            .build()
        fun finish(outcome: Outcome) {
            if (done.isActive) done.resume(outcome)
        }
        companions.associate(request, context.mainExecutor, object : CompanionDeviceManager.Callback() {
            override fun onAssociationPending(intentSender: IntentSender) = show(intentSender)
            override fun onAssociationCreated(associationInfo: AssociationInfo) = finish(Outcome.Linked)
            override fun onFailure(error: CharSequence?) {
                Log.i(BridgeController.TAG, "Not linked: $error")
                val userSaidNo = error == "user_rejected" || error == "canceled"
                finish(if (userSaidNo) Outcome.Rejected else Outcome.Failed(R.string.codes_not_found))
            }
        })
    }

    private suspend fun tell(message: Message) = withContext(Dispatchers.IO) { controller.tell(message) }

    /** Looks for a code in a notification and sends only the code. */
    fun look(notification: Notification, postedAt: Long) {
        if (!_state.value.wanted || controller.state.value.mac == null) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val message = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
            ?.messages?.lastOrNull()
        val extras = notification.extras
        val text = message?.text ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT) ?: return
        val time = message?.timestamp ?: notification.`when`.takeIf { it > 0 } ?: postedAt
        // When the phone restarts, or the listener does, the old notifications come again.
        if (System.currentTimeMillis() - time > FRESH.inWholeMilliseconds) return
        val code = findCode(text.take(TEXT_LIMIT).toString(), extras.getCharSequence(Notification.EXTRA_TITLE)) ?: return
        if (!isNew("$time $code")) return
        controller.scope.launch {
            if (controller.reachMac() != null) tell(Message.Code(code))
        }
    }

    /** Some apps say "Verification code" in the title. A title with digits is probably a telephone. */
    private fun findCode(text: String, title: CharSequence?): String? =
        CodeFinder.find(text) ?: title?.takeIf { it.none(Char::isDigit) }?.let { CodeFinder.find("$it: $text") }

    private fun isNew(entry: String): Boolean = synchronized(seen) {
        if (entry in seen) return false
        seen.addLast(entry)
        if (seen.size > 20) seen.removeFirst()
        true
    }

    private companion object {
        const val WANTED = "wanted"
        const val TEXT_LIMIT = 2_000
        val FRESH = 2.minutes
        /** The user may have to answer a question on the Mac. */
        val MAC_LIMIT = 60.seconds
    }
}

/** What Android calls for each notification. */
class CodeListener : NotificationListenerService() {
    override fun onListenerConnected() {
        if (!bridge.codes.state.value.wanted) requestUnbind()
    }

    override fun onNotificationPosted(posted: StatusBarNotification) {
        if (posted.packageName != packageName) bridge.codes.look(posted.notification, posted.postTime)
    }
}
