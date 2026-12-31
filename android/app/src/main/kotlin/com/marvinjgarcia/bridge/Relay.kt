package com.marvinjgarcia.bridge

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import com.marvinjgarcia.bridge.core.Message
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RelayState(
    /** The user wants it, although the permission may be missing. */
    val wanted: Boolean = false,
    /** Android lets the app read notifications. */
    val allowed: Boolean = false,
    /** The apps whose notifications go to the Mac, by the name of their package. */
    val apps: Set<String> = emptySet(),
)

/** An app of this phone, for the list where the user chooses. */
data class PhoneApp(val id: String, val name: String)

/**
 * Shows on the Mac what the apps the user chose say in their notifications, and gives those apps
 * what the user answers from there. It is off until the user turns it on, and with no app chosen
 * nothing leaves the phone.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Relay(private val context: Context, private val controller: BridgeController) {
    private val preferences = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)
    private val packages = context.packageManager

    private val _state = MutableStateFlow(RelayState())
    val state: StateFlow<RelayState> = _state.asStateFlow()

    /** One thing at a time and in order: an icon before its notification, a notification before it leaves. */
    private val line = Dispatchers.IO.limitedParallelism(1)

    /** What the Mac shows, by name, and a mark of what it says, to tell a change from a repetition. */
    private val shown = LinkedHashMap<String, Int>()

    /** The icons the Mac has in this session. Only [line] touches it, like the two that follow. */
    private val sent = HashSet<String>()
    private val icons = HashMap<String, AppIcon?>()
    private val names = HashMap<String, String>()

    /** The icons for the list of apps, which is drawn again and again as it scrolls. */
    private val pictures = LruCache<String, Bitmap>(96)

    /** The service of Android, while it is connected. Without it nobody knows what is on the phone. */
    @Volatile
    private var listener: NotificationListenerService? = null

    init {
        refresh()
    }

    fun refresh() = _state.update {
        it.copy(
            wanted = preferences.getBoolean(WANTED, false),
            allowed = controller.access.isGranted,
            apps = preferences.getStringSet(APPS, emptySet()).orEmpty().toSet(),
        )
    }

    fun turnOn() {
        want(true)
        if (_state.value.allowed) NotificationListenerService.requestRebind(controller.access.listener) else controller.access.ask()
    }

    fun turnOff() {
        want(false)
        // The codes use the same service.
        if (!controller.codes.state.value.wanted) listener?.requestUnbind()
        tellWhatIsLeft()
    }

    private fun want(wanted: Boolean) {
        preferences.edit { putBoolean(WANTED, wanted) }
        refresh()
    }

    fun choose(app: String, on: Boolean) {
        val apps = if (on) _state.value.apps + app else _state.value.apps - app
        preferences.edit { putStringSet(APPS, apps) }
        refresh()
        // What that app said has no reason to stay on the Mac.
        if (!on) tellWhatIsLeft()
    }

    /** The apps the user can open, which are the ones worth choosing from. It blocks. */
    fun installed(): List<PhoneApp> = packages
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .asSequence()
        .map { it.activityInfo.applicationInfo }
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .map { PhoneApp(it.packageName, it.loadLabel(packages).toString().trim().ifEmpty { it.packageName }) }
        .sortedBy { it.name.lowercase() }
        .toList()

    /** The icon of an app for the screen. It blocks the first time. */
    fun picture(app: String): Bitmap? =
        pictures[app] ?: AppIcon.picture(context, app, PICTURE_SIDE)?.also { pictures.put(app, it) }

    // The service of Android.

    fun attach(service: NotificationListenerService) {
        listener = service
        tellWhatIsLeft()
    }

    fun detach(service: NotificationListenerService) {
        if (listener === service) listener = null
    }

    /** A session begins: the Mac has no icon yet, and may show what is no longer here. */
    fun sessionStarted() {
        controller.scope.launch(line) { sent.clear() }
        tellWhatIsLeft()
        // What arrived while the Mac was away for a moment, such as in the seconds the wifi was gone.
        controller.scope.launch(line) {
            val ranking = try {
                listener?.currentRanking
            } catch (_: RuntimeException) {
                null
            }
            for (waiting in active()) posted(waiting, ranking)
        }
    }

    /** Android calls it for each notification that appears or changes. */
    fun posted(posted: StatusBarNotification, ranking: NotificationListenerService.RankingMap?) {
        val state = _state.value
        if (!state.wanted || posted.packageName !in state.apps || controller.route.value == null) return
        val notification = posted.notification
        if (!isForTheMac(notification) || !interrupts(posted.key, ranking)) return
        val said = read(notification) ?: return
        // By when it appeared here and not by when it was written: a message that took long to
        // arrive is news all the same. Only what waited for the Mac for a while is left behind.
        if (System.currentTimeMillis() - posted.postTime > FRESH.inWholeMilliseconds) return
        val id = Names.of(posted.key)
        val mark = said.mark
        synchronized(shown) {
            // Apps post the same thing again when anything around it changes.
            if (shown[id] == mark) return
            shown[id] = mark
            if (shown.size > SHOWN_LIMIT) shown.remove(shown.keys.first())
        }
        val answerable = replyAction(notification) != null
        val app = posted.packageName
        controller.scope.launch(line) {
            val icon = icons.getOrPut(app) { AppIcon.of(context, app) }
            // The Mac keeps only some, so past that number all of them are sent again.
            if (icon != null && sent.size >= ICONS_LIMIT) sent.clear()
            if (icon != null && sent.add(icon.id)) controller.tell(Message.Icon(icon.id, icon.png))
            val chat = Names.of(said.title.orEmpty()).takeIf { answerable }
            controller.tell(Message.Notification(id, nameOf(app), said.title, said.text, answerable, icon?.id, chat))
            controller.crossed(Traffic.TO_MAC)
        }
    }

    /** Android calls it when a notification leaves, whoever took it away. */
    fun removed(removed: StatusBarNotification) {
        val id = Names.of(removed.key)
        synchronized(shown) { shown.remove(id) } ?: return
        controller.scope.launch(line) { controller.tell(Message.NotificationGone(id)) }
    }

    /** Gives an app what the user answered on the Mac, and tells the Mac only if the app took it. */
    fun reply(message: Message.Reply) {
        val state = _state.value
        if (!state.wanted) return
        controller.scope.launch(line) {
            val posted = active().firstOrNull { Names.of(it.key) == message.id } ?: return@launch
            if (posted.packageName !in state.apps) return@launch
            // Apps reuse notifications. If this one is about someone else by now, the answer is
            // not for them: the Mac hears nothing, and tells its user that it did not leave.
            if (message.chat != null && message.chat != Names.of(about(posted.notification).orEmpty())) {
                Log.i(BridgeController.TAG, "That notification is about something else now")
                return@launch
            }
            val action = replyAction(posted.notification) ?: return@launch
            val inputs = action.remoteInputs ?: return@launch
            val answer = Bundle()
            for (input in inputs) {
                if (input.allowFreeFormInput) answer.putCharSequence(input.resultKey, message.text.take(REPLY_LIMIT))
            }
            val filled = Intent()
            RemoteInput.addResultsToIntent(inputs, filled, answer)
            try {
                action.actionIntent.send(context, 0, filled)
                controller.tell(Message.Replied(message.id))
                controller.crossed(Traffic.TO_PHONE)
            } catch (_: PendingIntent.CanceledException) {
                Log.i(BridgeController.TAG, "The app no longer takes an answer to that notification")
            }
        }
    }

    /** Tells the Mac which notifications are still here, so that it takes the others away. */
    private fun tellWhatIsLeft() {
        controller.scope.launch(line) {
            val state = _state.value
            val left = when {
                !state.wanted -> emptyList()
                // It will tell when it connects. Saying "none" now would take away what is still here.
                listener == null -> return@launch
                else -> active()
                    .filter { it.packageName in state.apps && isForTheMac(it.notification) }
                    .map { Names.of(it.key) }
                    .take(LEFT_LIMIT)
            }
            synchronized(shown) { shown.keys.retainAll(left.toSet()) }
            controller.tell(Message.Notifications(left))
        }
    }

    private fun active(): List<StatusBarNotification> = try {
        listener?.activeNotifications?.toList().orEmpty()
    } catch (e: RuntimeException) {
        // The user took the permission away, or Android is still connecting the service.
        Log.i(BridgeController.TAG, "Could not ask which notifications there are: ${e.message}")
        emptyList()
    }

    private fun nameOf(app: String): String = names.getOrPut(app) {
        try {
            packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            app
        }
    }

    // What a notification says.

    private class Said(val title: String?, val text: String?, val time: Long?) {
        val mark get() = 31 * (31 * title.hashCode() + text.hashCode()) + time.hashCode()
    }

    /** Not everything an app shows is news for another device. */
    private fun isForTheMac(notification: Notification): Boolean {
        val flags = notification.flags
        // The one that gathers others repeats them, and the app itself may say that it is only for this phone.
        if (flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_LOCAL_ONLY) != 0) return false
        val extras = notification.extras
        // What stays while something goes on, such as a download or a route. A call that comes in
        // is worth knowing about, but not the one that is already being talked on.
        val staying = flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0
        val ringing = notification.category == Notification.CATEGORY_CALL && extras.getInt(CALL_TYPE) != CALL_ONGOING
        if (staying && !ringing) return false
        if (extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 || extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)) return false
        // What plays has its own place on the Mac.
        return notification.category != Notification.CATEGORY_TRANSPORT && !extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
    }

    /**
     * Whether the phone itself calls the attention of the user with it. What the user silenced
     * here, an app, a conversation or everything with Do Not Disturb, stays silent on the Mac too.
     */
    private fun interrupts(key: String, map: NotificationListenerService.RankingMap?): Boolean {
        val ranking = NotificationListenerService.Ranking()
        if (map == null || !map.getRanking(key, ranking)) return true
        return ranking.importance >= NotificationManager.IMPORTANCE_DEFAULT && ranking.matchesInterruptionFilter() && !ranking.isSuspended
    }

    private fun read(notification: Notification): Said? {
        val extras = notification.extras
        val about = about(notification)
        val chat = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (chat != null && chat.messages.isNotEmpty()) {
            // After an answer the last message is the one of the user, and that is no news.
            val message = chat.messages.lastOrNull { !it.isFrom(chat.user) } ?: return null
            val text = message.text.clean(TEXT_LIMIT) ?: return null
            val sender = message.person?.name.clean(TITLE_LIMIT)
            val time = message.timestamp.takeIf { it > 0 }
            // In a group the title is the group, so the text says who writes.
            return Said(about, if (sender != null && sender != about) "$sender: $text" else text, time)
        }
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))
            .clean(TEXT_LIMIT)
        return if (about == null && text == null) null else Said(about, text, null)
    }

    /**
     * Who or what a notification is about, which is its title on the Mac: the group, whoever
     * writes, or what the app put as title. An answer is for them and for nobody else.
     */
    private fun about(notification: Notification): String? {
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE).clean(TITLE_LIMIT)
        val chat = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        if (chat == null || chat.messages.isEmpty()) return title
        val sender = chat.messages.lastOrNull { !it.isFrom(chat.user) }?.person?.name.clean(TITLE_LIMIT)
        return chat.conversationTitle.clean(TITLE_LIMIT) ?: sender ?: title
    }

    /** The one that takes a text, which some apps keep among the ones they have for a watch. */
    private fun replyAction(notification: Notification): Notification.Action? =
        (notification.actions.orEmpty().asSequence() + Notification.WearableExtender(notification).actions.asSequence())
            .firstOrNull { action -> action.remoteInputs.orEmpty().any { it.allowFreeFormInput } }

    private companion object {
        const val WANTED = "wanted"
        const val APPS = "apps"
        const val TITLE_LIMIT = 200
        const val TEXT_LIMIT = 2_000
        const val REPLY_LIMIT = 4_000
        const val SHOWN_LIMIT = 200
        const val LEFT_LIMIT = 500

        /** Fewer than the Mac keeps in a session. */
        const val ICONS_LIMIT = 40

        /** Notification.EXTRA_CALL_TYPE and CallStyle.CALL_TYPE_ONGOING, which Android names only since its version 14. */
        const val CALL_TYPE = "android.callType"
        const val CALL_ONGOING = 2

        /** In pixels, for the list of apps. */
        const val PICTURE_SIDE = 96
        val FRESH = 2.minutes

        fun CharSequence?.clean(limit: Int): String? = this?.toString()?.trim()?.take(limit)?.ifEmpty { null }

        fun NotificationCompat.MessagingStyle.Message.isFrom(user: androidx.core.app.Person): Boolean {
            val person = person ?: return true
            return (person.key != null && person.key == user.key) || (person.name != null && person.name == user.name)
        }
    }
}
