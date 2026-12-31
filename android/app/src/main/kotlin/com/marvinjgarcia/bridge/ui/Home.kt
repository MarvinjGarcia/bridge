package com.marvinjgarcia.bridge.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R
import com.marvinjgarcia.bridge.Traffic
import com.marvinjgarcia.bridge.Transfer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

@Composable
internal fun Home(
    state: UiState,
    macName: String,
    actions: Actions,
    traffic: Flow<Traffic>,
    entrance: Entrance,
    landing: Landing,
    opening: Boolean,
    go: (Place) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    // Once the pieces are in, coming back from another screen does not repeat the entrance.
    LaunchedEffect(entrance.held) {
        if (!entrance.held) {
            delay(1000)
            entrance.played = true
        }
    }
    Box(Modifier.fillMaxSize().background(scheme.background), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = Widest)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = Edge, end = Edge, top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).arrive(0, entrance),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(Modifier.padding(start = 2.dp).height(38.dp))
                Spacer(Modifier.weight(1f))
                IconButton({ go(Place.SETTINGS) }) {
                    Icon(painterResource(R.drawable.ic_tune), stringResource(R.string.settings))
                }
            }

            val moving = state.transfers.firstOrNull { it.state == Transfer.State.MOVING }
            // It does not rise like the rest: the symbol of the opening is on its way to it.
            HeroCard(Modifier.arrive(1, entrance, rise = 0.dp)) {
                LivingBridge(
                    connected = state.bridge.connected,
                    eager = false,
                    traffic = traffic,
                    stream = moving?.let { if (it.incoming) Traffic.TO_PHONE else Traffic.TO_MAC },
                    welcome = !entrance.played,
                    ink = bridgeColors.heroInk,
                    accent = bridgeColors.heroAccent,
                    ground = bridgeColors.hero,
                    modifier = Modifier.width(HeroSymbol).landingFor(landing, opening),
                    resting = opening,
                )
                Spacer(Modifier.height(24.dp))
                Text(
                    macName,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                LinkState(state.bridge.connected)
                // The advice is for when the Mac does not turn up, not for the second it takes to find it.
                var lost by remember { mutableStateOf(false) }
                LaunchedEffect(state.bridge.connected) {
                    lost = false
                    if (!state.bridge.connected) {
                        delay(SEARCH_PATIENCE_MS)
                        lost = true
                    }
                }
                AnimatedVisibility(
                    lost && !state.bridge.connected,
                    enter = expandVertically(tween(Motion.SLOW, easing = Motion.Emphasized)) + fadeIn(tween(Motion.CALM, delayMillis = 200)),
                    exit = shrinkVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeOut(tween(Motion.QUICK)),
                ) {
                    Text(
                        stringResource(R.string.searching_help),
                        Modifier.padding(top = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = bridgeColors.heroMuted,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            AnimatedVisibility(
                !state.canNotify,
                enter = expandVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeIn(),
                exit = shrinkVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeOut(),
            ) {
                Notice(
                    stringResource(R.string.notifications_off),
                    Tone.WARNING,
                    action = stringResource(R.string.notifications_allow),
                    onAction = actions.allowNotifications,
                )
            }

            // As tall as the taller of the two needs, so that big letters fit.
            Row(Modifier.arrive(2, entrance).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionTile(stringResource(R.string.send_files), R.drawable.ic_send, primary = true, actions.sendFiles)
                ActionTile(stringResource(R.string.send_copied), R.drawable.ic_copy_to_mac, primary = false, actions.sendCopied)
            }

            AnimatedVisibility(
                state.transfers.isNotEmpty(),
                enter = expandVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeIn(tween(Motion.CALM)),
                exit = shrinkVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeOut(tween(Motion.QUICK)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(stringResource(R.string.home_transfers))
                    Transfers(state.transfers, actions)
                }
            }

            Label(stringResource(R.string.home_features), Modifier.arrive(3, entrance))
            // Each feature has its picture, still. Its story is told on its own page.
            val active = state.transfers.count { it.active }
            val codes = switchState(state.codes.wanted, state.codes.allowed, state.codes.linking)
            val music = switchState(state.music.wanted, state.music.allowed)
            Row(
                Modifier.height(IntrinsicSize.Max).arrive(4, entrance),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FeatureTile(
                    Feature.FILES,
                    stringResource(R.string.feature_files),
                    if (active > 0) pluralStringResource(R.plurals.files_on_their_way, active, active)
                    else stringResource(R.string.files_summary),
                    if (active > 0) scheme.primary else scheme.onSurfaceVariant,
                ) { go(Place.FILES) }
                FeatureTile(
                    Feature.CLIPBOARD,
                    stringResource(R.string.feature_clipboard),
                    stringResource(R.string.clipboard_summary),
                    scheme.onSurfaceVariant,
                ) { go(Place.CLIPBOARD) }
            }
            Row(
                Modifier.height(IntrinsicSize.Max).arrive(5, entrance),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FeatureTile(Feature.CODES, stringResource(R.string.feature_codes), codes.first, codes.second) { go(Place.CODES) }
                FeatureTile(Feature.MUSIC, stringResource(R.string.feature_music), music.first, music.second) { go(Place.MUSIC) }
            }
            val chosen = state.relay.apps.size
            val relay = when {
                !state.relay.wanted || !state.relay.allowed -> switchState(state.relay.wanted, state.relay.allowed)
                // Turned on and with nothing chosen it does nothing.
                chosen == 0 -> stringResource(R.string.relay_choose_short) to scheme.error
                else -> pluralStringResource(R.plurals.relay_chosen, chosen, chosen) to scheme.primary
            }
            WideFeatureTile(
                Feature.NOTIFICATIONS,
                stringResource(R.string.feature_notifications),
                relay.first,
                relay.second,
                Modifier.arrive(6, entrance),
            ) { go(Place.NOTIFICATIONS) }
        }
    }
}

/** The files on their way, one under the other. */
@Composable
internal fun Transfers(transfers: List<Transfer>, actions: Actions, modifier: Modifier = Modifier) {
    Panel(modifier) {
        transfers.forEachIndexed { index, transfer ->
            key(transfer.id) {
                if (index > 0) Line()
                TransferItem(transfer, actions.cancel, actions.dismiss, actions.open)
            }
        }
    }
}

/** In a few words, how a feature with a switch is. */
@Composable
private fun switchState(wanted: Boolean, allowed: Boolean, busy: Boolean = false): Pair<String, Color> {
    val scheme = MaterialTheme.colorScheme
    return when {
        busy -> stringResource(R.string.feature_linking) to scheme.onSurfaceVariant
        wanted && !allowed -> stringResource(R.string.feature_needs_permission) to scheme.error
        wanted -> stringResource(R.string.feature_on) to scheme.primary
        else -> stringResource(R.string.feature_off) to scheme.onSurfaceVariant
    }
}

/**
 * Tells the opening where this symbol is, and keeps it unseen until the one of the opening has
 * landed on it.
 */
internal fun Modifier.landingFor(landing: Landing, opening: Boolean) = this
    .onGloballyPositioned { landing.spot = it.boundsInRoot() }
    .graphicsLayer { alpha = if (opening) 0f else 1f }

/** How long the Mac can take to appear before the screen explains what it needs. */
private const val SEARCH_PATIENCE_MS = 4000L

internal val HeroSymbol = 196.dp
private val HeroTop = 44.dp

/**
 * The big card, which looks like the icon of the app grown up. Behind the symbol, rings spread
 * from the top of the arch like the ones a stone leaves in the water under a bridge.
 */
@Composable
internal fun HeroCard(modifier: Modifier = Modifier, bottom: Dp = 28.dp, content: @Composable ColumnScope.() -> Unit) {
    val colors = bridgeColors
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = colors.hero,
        contentColor = colors.heroText,
        border = colors.heroEdge?.let { BorderStroke(1.dp, it) },
    ) {
        Column(
            Modifier
                .drawBehind {
                    val unit = HeroSymbol.toPx() / Mark.WIDTH
                    val apex = Offset(size.width / 2 + (Mark.SPLIT - Mark.WIDTH / 2) * unit, HeroTop.toPx() + 299f * unit)
                    for (ring in 1..6) {
                        drawCircle(colors.heroLine, radius = (58.dp * ring + 46.dp).toPx(), center = apex, style = Stroke(1.dp.toPx()))
                    }
                }
                .padding(start = 24.dp, end = 24.dp, top = HeroTop, bottom = bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
private fun LinkState(connected: Boolean) {
    val colors = bridgeColors
    AnimatedContent(
        connected,
        transitionSpec = {
            (fadeIn(tween(220, delayMillis = 90)) + slideInVertically(tween(Motion.CALM, easing = Motion.Arrive)) { it / 2 }) togetherWith
                (fadeOut(tween(90)) + slideOutVertically(tween(Motion.QUICK)) { -it / 2 })
        },
        label = "link",
    ) { on ->
        val color = if (on) colors.heroGood else colors.heroMuted
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Pulse(on, color)
            Text(
                stringResource(if (on) R.string.connected else R.string.searching),
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
        }
    }
}

/**
 * The pulse of the link: a full dot that breathes while the Mac is there, a hollow one that calls
 * faster while it is being looked for.
 */
@Composable
private fun Pulse(on: Boolean, color: Color) {
    val wave = if (LocalMoves.current) {
        rememberInfiniteTransition(label = "pulse").animateFloat(
            0f, 1f,
            infiniteRepeatable(tween(if (on) 2600 else 1300, easing = LinearOutSlowInEasing)),
            label = "wave",
        )
    } else null
    Canvas(Modifier.size(16.dp)) {
        val dot = 3.5.dp.toPx()
        wave?.value?.let { drawCircle(color, dot + (size.minDimension / 2 - dot) * it, alpha = (1f - it) * 0.5f) }
        if (on) drawCircle(color, dot) else drawCircle(color, dot - 0.75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
    }
}

/** One of the two things done every day. They are big because they are what the app is for. */
/** A feature as a card: its picture, its name and how it is right now. */
@Composable
private fun RowScope.FeatureTile(
    feature: Feature,
    title: String,
    text: String,
    textColor: Color,
    onClick: () -> Unit,
) {
    val colors = bridgeColors
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = Modifier.weight(1f).fillMaxHeight().pressScale(source, 0.96f),
        shape = MaterialTheme.shapes.large,
        color = colors.card,
        border = BorderStroke(1.dp, colors.cardLine),
        interactionSource = source,
    ) {
        Column(Modifier.padding(8.dp)) {
            // The corners of the picture follow the ones of the card.
            Box(
                Modifier.fillMaxWidth().background(colors.picture, RoundedCornerShape(16.dp)).padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Emblem(feature, Modifier.height(66.dp))
            }
            Text(title, Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                text,
                Modifier.padding(start = 8.dp, end = 8.dp, top = 1.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
            )
        }
    }
}

/**
 * A feature that is alone in its row. Its picture and its words stand under the ones of the two
 * cards above, so the three rows read as one grid.
 */
@Composable
private fun WideFeatureTile(
    feature: Feature,
    title: String,
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = bridgeColors
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().pressScale(source, 0.98f),
        shape = MaterialTheme.shapes.large,
        color = colors.card,
        border = BorderStroke(1.dp, colors.cardLine),
        interactionSource = source,
    ) {
        Row(
            Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            // The room between two cards, and the edges they leave around their pictures.
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Box(
                Modifier.weight(1f).background(colors.picture, RoundedCornerShape(16.dp)).padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                Emblem(feature, Modifier.height(66.dp))
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, Modifier.padding(top = 1.dp), style = MaterialTheme.typography.labelMedium, color = textColor)
            }
        }
    }
}

@Composable
private fun RowScope.ActionTile(text: String, @DrawableRes icon: Int, primary: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = bridgeColors
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 120.dp).pressScale(source, 0.96f),
        shape = MaterialTheme.shapes.large,
        color = if (primary) colors.solid else colors.card,
        contentColor = if (primary) colors.onSolid else scheme.onSurface,
        border = if (primary) null else BorderStroke(1.dp, colors.cardLine),
        interactionSource = source,
    ) {
        Column(Modifier.fillMaxHeight().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(if (primary) LocalContentColor.current.copy(alpha = 0.14f) else scheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    null,
                    Modifier.size(22.dp),
                    tint = if (primary) LocalContentColor.current else scheme.onPrimaryContainer,
                )
            }
            Text(text, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium)
        }
    }
}
