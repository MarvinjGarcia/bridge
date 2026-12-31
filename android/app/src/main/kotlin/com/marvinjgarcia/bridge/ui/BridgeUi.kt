package com.marvinjgarcia.bridge.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.BridgeState
import com.marvinjgarcia.bridge.CodesState
import com.marvinjgarcia.bridge.MusicState
import com.marvinjgarcia.bridge.PhoneApp
import com.marvinjgarcia.bridge.RelayState
import com.marvinjgarcia.bridge.Traffic
import com.marvinjgarcia.bridge.Transfer
import com.marvinjgarcia.bridge.core.Message
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Everything the screens show. */
@Immutable
data class UiState(
    val bridge: BridgeState = BridgeState(),
    val ringing: Boolean = false,
    val transfers: List<Transfer> = emptyList(),
    val codes: CodesState = CodesState(),
    val music: MusicState = MusicState(),
    /** The notifications for the Mac. */
    val relay: RelayState = RelayState(),
    /** What the Mac sees playing now. Null when it sees nothing. */
    val playing: Message.Music? = null,
    val canNotify: Boolean = true,
    /** Installed from a file: Android refuses to let it read notifications until the user lifts that. */
    val fromFile: Boolean = false,
    val tile: Tile = Tile.BY_HAND,
    val versionName: String = "",
    val versionCode: Long = 0,
) {
    /** The button of Quick Settings. Old versions of Android only let the user add it by hand. */
    enum class Tile { ADDED, CAN_ADD, BY_HAND }
}

/** Everything the screens can ask for. */
class Actions(
    val scan: () -> Unit,
    val unpair: () -> Unit,
    val sendFiles: () -> Unit,
    val sendCopied: () -> Unit,
    val addTile: () -> Unit,
    val setCodes: (Boolean) -> Unit,
    val setMusic: (Boolean) -> Unit,
    val setRelay: (Boolean) -> Unit,
    /** Whether the notifications of that app go to the Mac. */
    val chooseApp: (String, Boolean) -> Unit,
    /** The apps to choose from and the icon of one. Both take a while, so not in the main thread. */
    val installedApps: () -> List<PhoneApp>,
    val appPicture: (String) -> Bitmap?,
    /** Opens the question of Android about reading notifications. */
    val allowAccess: () -> Unit,
    val appInfo: () -> Unit,
    val allowNotifications: () -> Unit,
    val cancel: (Transfer) -> Unit,
    val dismiss: (Transfer) -> Unit,
    val open: (Transfer) -> Unit,
    val openDownloads: () -> Unit,
    val stopRinging: () -> Unit,
)

/** The screens. The depth says which ones are further in, to know which way to move. */
internal enum class Place(val depth: Int) {
    HOME(0), FILES(1), CLIPBOARD(1), CODES(1), MUSIC(1), NOTIFICATIONS(1), SETTINGS(1), ABOUT(2), APPS(2)
}

private val PlacesSaver = listSaver<SnapshotStateList<Place>, String>(
    save = { places -> places.map { it.name } },
    restore = { names -> names.map(Place::valueOf).toMutableStateList() },
)

@Composable
fun BridgeUi(state: UiState, actions: Actions, traffic: Flow<Traffic>) {
    val places = rememberSaveable(saver = PlacesSaver) { mutableStateListOf(Place.HOME) }
    val paired = state.bridge.mac != null
    // Without a Mac there is nothing to set up.
    LaunchedEffect(paired) {
        if (!paired) places.removeAll { it != Place.HOME && it != Place.ABOUT }
    }
    // A screen that is leaving still needs the name of the Mac that is no longer there.
    var macName by remember { mutableStateOf("") }
    state.bridge.mac?.name?.let { macName = it }

    val moves = rememberMoves()
    // The opening plays when the app starts, not each time Android rebuilds the screen.
    var opening by rememberSaveable { mutableStateOf(!state.ringing) }
    val entrance = remember { Entrance().apply { held = opening } }
    val landing = remember { Landing() }

    CompositionLocalProvider(LocalMoves provides moves) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Places(places, state, macName, actions, traffic, entrance, landing, opening)
            if (opening) {
                Opening(
                    landing = landing,
                    onLeave = { entrance.held = false },
                    onDone = { opening = false },
                )
            }
            AnimatedVisibility(
                state.ringing,
                enter = fadeIn(tween(Motion.QUICK)) + scaleIn(tween(Motion.CALM, easing = Motion.Arrive), initialScale = 1.08f),
                exit = fadeOut(tween(Motion.CALM)) + scaleOut(tween(Motion.CALM, easing = Motion.Leave), targetScale = 1.04f),
            ) {
                BackHandler(onBack = actions.stopRinging)
                Ringing(actions.stopRinging)
            }
        }
    }
}

@Composable
private fun Places(
    places: SnapshotStateList<Place>,
    state: UiState,
    macName: String,
    actions: Actions,
    traffic: Flow<Traffic>,
    entrance: Entrance,
    landing: Landing,
    opening: Boolean,
) {
    val top = places.last()
    val seek = remember { SeekableTransitionState(top) }
    val transition = rememberTransition(seek, label = "place")
    val scope = rememberCoroutineScope()
    val kept = rememberSaveableStateHolder()
    val shift = with(LocalDensity.current) { 56.dp.roundToPx() }

    LaunchedEffect(top) { seek.animateTo(top) }

    fun go(place: Place) {
        if (places.last() != place) places += place
    }

    fun back() {
        if (places.size > 1) kept.removeState(places.removeAt(places.lastIndex).name)
    }

    // The screen follows the finger while the user decides whether to go back.
    PredictiveBackHandler(enabled = places.size > 1) { progress ->
        val under = places[places.lastIndex - 1]
        try {
            progress.collect { seek.seekTo(it.progress * 0.5f, under) }
            back()
        } catch (cancelled: CancellationException) {
            scope.launch { seek.animateTo(places.last()) }
            throw cancelled
        }
    }

    transition.AnimatedContent(
        Modifier.fillMaxSize(),
        transitionSpec = { change(shift) },
        contentKey = { it },
    ) { place ->
        // The screen that leaves rounds its corners, as a sheet of paper that is put away.
        val corner by this.transition.animateDp(label = "corner") { if (it == EnterExitState.PostExit) 36.dp else 0.dp }
        val edge = MaterialTheme.colorScheme.outlineVariant
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    clip = corner > 0.dp
                    shape = RoundedCornerShape(corner)
                }
                // With no shadows in the brand, a thin line is what tells this sheet from the one below.
                .drawWithContent {
                    drawContent()
                    if (corner > 0.dp) {
                        drawRoundRect(
                            edge,
                            cornerRadius = CornerRadius(corner.toPx()),
                            style = Stroke(2.dp.toPx()),
                            alpha = (corner / 36.dp).coerceIn(0f, 1f),
                        )
                    }
                }
        ) {
            kept.SaveableStateProvider(place.name) {
                when (place) {
                    Place.HOME -> AnimatedContent(
                        state.bridge.mac != null,
                        transitionSpec = {
                            (fadeIn(tween(Motion.CALM, delayMillis = 90)) + scaleIn(tween(Motion.CALM, 90, Motion.Arrive), initialScale = 0.96f)) togetherWith
                                fadeOut(tween(90))
                        },
                        label = "paired",
                    ) { paired ->
                        if (paired) Home(state, macName, actions, traffic, entrance, landing, opening, ::go)
                        else Pairing(state.bridge, actions.scan, entrance, landing, opening) { go(Place.ABOUT) }
                    }
                    Place.FILES -> FilesPage(state, actions, ::back)
                    Place.CLIPBOARD -> ClipboardPage(state, actions, ::back)
                    Place.CODES -> CodesPage(state, actions, ::back)
                    Place.MUSIC -> MusicPage(state, actions, ::back)
                    Place.NOTIFICATIONS -> NotificationsPage(state, actions, ::back) { go(Place.APPS) }
                    Place.APPS -> AppsPage(state, actions, ::back)
                    Place.SETTINGS -> SettingsPage(state, macName, actions, ::back) { go(Place.ABOUT) }
                    Place.ABOUT -> AboutPage(state, ::back)
                }
            }
        }
    }
}

/** Going in, the new screen comes from the right. Going back, the old one shrinks away to the right. */
private fun AnimatedContentTransitionScope<Place>.change(shift: Int): ContentTransform {
    val time = 420
    return if (targetState.depth > initialState.depth) {
        (fadeIn(tween(240, delayMillis = 70, easing = LinearOutSlowInEasing)) +
            slideInHorizontally(tween(time, easing = Motion.Emphasized)) { shift }) togetherWith
            (fadeOut(tween(110)) + slideOutHorizontally(tween(time, easing = Motion.Emphasized)) { -shift / 3 })
    } else {
        // Even steps, because the finger may be leading.
        ((fadeIn(tween(200)) + slideInHorizontally(tween(time, easing = LinearOutSlowInEasing)) { -shift / 3 }) togetherWith
            (fadeOut(tween(280, delayMillis = 140, easing = LinearEasing)) +
                slideOutHorizontally(tween(time, easing = LinearOutSlowInEasing)) { shift } +
                scaleOut(tween(time, easing = LinearOutSlowInEasing), targetScale = 0.9f)))
            .apply { targetContentZIndex = -1f }
    }
}
