package com.marvinjgarcia.bridge.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R
import com.marvinjgarcia.bridge.Transfer
import com.marvinjgarcia.bridge.status
import com.marvinjgarcia.bridge.title

/** The room on each side of a screen, and how wide its content may get on a big one. */
internal val Edge = 20.dp
internal val Widest = 560.dp

/**
 * A screen under the home one: the way back, a big title that shrinks into the bar when it scrolls
 * away, and what the screen has to say.
 */
@Composable
internal fun Page(
    title: String,
    onBack: () -> Unit,
    lead: String? = null,
    above: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    var titleEnd by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val titleGone by remember { derivedStateOf { scroll.value > titleEnd } }
    val moved by remember { derivedStateOf { scroll.value > 0 } }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        PageBar(title, titleGone, moved, onBack)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Widest)
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                    .padding(start = Edge, end = Edge, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                above?.let {
                    Box(Modifier.arrive(0).padding(bottom = 6.dp)) { it() }
                }
                Column(
                    Modifier
                        .arrive(1)
                        .onGloballyPositioned { titleEnd = it.positionInParent().y.toInt() + it.size.height / 2 }
                ) {
                    Text(
                        title,
                        Modifier.semantics { heading() },
                        style = MaterialTheme.typography.displaySmall,
                    )
                    if (lead != null) {
                        Text(
                            lead,
                            Modifier.padding(top = 10.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
internal fun PageBar(title: String, showTitle: Boolean, lifted: Boolean, onBack: () -> Unit) {
    val titleShown by animateFloatAsState(if (showTitle) 1f else 0f, tween(Motion.QUICK), label = "title")
    val lineShown by animateFloatAsState(if (lifted) 1f else 0f, tween(Motion.QUICK), label = "line")
    val line = MaterialTheme.colorScheme.outlineVariant
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .drawBehind {
                drawLine(line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx(), alpha = lineShown)
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onBack) {
            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
        }
        Text(
            title,
            Modifier
                .padding(start = 6.dp)
                .graphicsLayer {
                    alpha = titleShown
                    translationY = (1f - titleShown) * 8.dp.toPx()
                }
                // The big title already says it.
                .clearAndSetSemantics {},
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The name of a group of rows. */
@Composable
internal fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .padding(start = 6.dp, top = 14.dp, bottom = 2.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A card: one step above the background, with a thin edge. */
@Composable
internal fun Panel(
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.large,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = bridgeColors
    Surface(modifier.fillMaxWidth(), shape = shape, color = colors.card, border = BorderStroke(1.dp, colors.cardLine)) {
        Column(content = content)
    }
}

/** The line between two rows of a card. It starts where the texts do. */
@Composable
internal fun Line(inset: Dp = 70.dp) {
    Box(
        Modifier
            .padding(start = inset)
            .fillMaxWidth()
            .height(1.dp)
            .background(bridgeColors.cardLine)
    )
}

/** An icon on its little tile. */
@Composable
internal fun Badge(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    size: Dp = 40.dp,
) {
    Box(modifier.size(size).background(container, RoundedCornerShape(size * 0.32f)), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 0.55f), tint = tint)
    }
}

/** A row of a card: an icon, a title, one line more and something at the end. */
@Composable
internal fun Item(
    title: String,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    text: String? = null,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        icon?.let { Badge(it) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = textColor)
        }
        end?.invoke()
    }
}

/** A row that leads to another screen. */
@Composable
internal fun Door(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    text: String? = null,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Item(title, modifier, icon, text, textColor, onClick) {
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

/** The whole row is the switch, which is easier to hit than the switch alone. */
@Composable
internal fun SwitchItem(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .toggleable(checked, enabled, Role.Switch) {
                haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                onChange(it)
            }
            .heightIn(min = 76.dp)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(
            checked,
            onCheckedChange = null,
            enabled = enabled,
            // The state is also a shape, not only a color.
            thumbContent = if (checked) {
                { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(SwitchDefaults.IconSize)) }
            } else null,
        )
    }
}

internal enum class Tone { CALM, WARNING, ERROR }

/** Something the user should know, and what to do about it. */
@Composable
internal fun Notice(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        Tone.CALM -> scheme.secondaryContainer to scheme.onSecondaryContainer
        Tone.WARNING -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        Tone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
    }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = container, contentColor = content) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                painterResource(if (tone == Tone.CALM) R.drawable.ic_info else R.drawable.ic_warning),
                null,
                Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
                if (action != null) Pill(action, onAction, container = content.copy(alpha = 0.12f), content = content)
            }
        }
    }
}

/**
 * The app may not read notifications yet. When it came from a file Android refuses with a message
 * that does not say what to do, so the way out is told here.
 */
@Composable
internal fun AccessNotice(text: String, state: UiState, actions: Actions) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Notice(text, Tone.WARNING, action = stringResource(R.string.allow), onAction = actions.allowAccess)
        if (state.fromFile) {
            Notice(
                stringResource(R.string.access_held_back),
                Tone.CALM,
                action = stringResource(R.string.app_info),
                onAction = actions.appInfo,
            )
        }
    }
}

/** A small button for the end of a row or the foot of a notice. */
@Composable
internal fun Pill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick,
        modifier.pressScale(source, 0.95f),
        shape = CircleShape,
        color = container,
        contentColor = content,
        interactionSource = source,
    ) {
        Text(text, Modifier.padding(horizontal = 16.dp, vertical = 9.dp), style = MaterialTheme.typography.labelLarge)
    }
}

/** The one thing a screen asks for. */
@Composable
internal fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    busy: Boolean = false,
) {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    Button(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        },
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp).pressScale(source),
        enabled = !busy,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = bridgeColors.solid,
            contentColor = bridgeColors.onSolid,
            disabledContainerColor = bridgeColors.solid.copy(alpha = 0.7f),
            disabledContentColor = bridgeColors.onSolid,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp),
        interactionSource = source,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = LocalContentColor.current, strokeWidth = 2.dp)
        } else if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** A state with its icon, because a color alone does not say it to everybody. */
@Composable
internal fun StateMark(text: String, good: Boolean, modifier: Modifier = Modifier) {
    val color = if (good) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Icon(painterResource(if (good) R.drawable.ic_check else R.drawable.ic_warning), null, Modifier.size(16.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** Where a transfer is, for the mark at its left. */
private enum class Stage { UP, DOWN, DONE, CANCELLED, FAILED }

/** A file on its way, or the last one that arrived. */
@Composable
internal fun TransferItem(
    transfer: Transfer,
    onCancel: (Transfer) -> Unit,
    onDismiss: (Transfer) -> Unit,
    onOpen: (Transfer) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val done = transfer.state == Transfer.State.DONE
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AnimatedContent(
            when {
                transfer.failed -> Stage.FAILED
                transfer.state == Transfer.State.CANCELLED -> Stage.CANCELLED
                done -> Stage.DONE
                transfer.incoming -> Stage.DOWN
                else -> Stage.UP
            },
            transitionSpec = {
                (fadeIn(tween(Motion.QUICK)) + scaleIn(spring(dampingRatio = 0.5f, stiffness = 500f), initialScale = 0.4f)) togetherWith
                    (fadeOut(tween(90)) + scaleOut(targetScale = 0.6f))
            },
            label = "transfer",
        ) { stage ->
            when (stage) {
                Stage.FAILED -> Badge(R.drawable.ic_warning, tint = scheme.onErrorContainer, container = scheme.errorContainer)
                Stage.CANCELLED -> Badge(R.drawable.ic_close, tint = scheme.onSurfaceVariant, container = scheme.surfaceContainer)
                Stage.DONE -> Badge(R.drawable.ic_check, tint = scheme.onPrimary, container = scheme.primary)
                Stage.DOWN -> Badge(R.drawable.ic_down)
                Stage.UP -> Badge(R.drawable.ic_up)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                transfer.title(context),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                transfer.status(context),
                style = MaterialTheme.typography.bodyMedium,
                color = if (transfer.failed) scheme.error else scheme.onSurfaceVariant,
            )
            if (transfer.active) {
                val bar = Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp)
                val progress = transfer.progress.takeIf { transfer.state == Transfer.State.MOVING }
                if (progress == null) {
                    LinearProgressIndicator(bar, trackColor = scheme.surfaceContainerHighest, strokeCap = StrokeCap.Round, gapSize = 0.dp)
                } else {
                    val shown by animateFloatAsState(progress, tween(Motion.CALM), label = "progress")
                    LinearProgressIndicator(
                        { shown }, bar, trackColor = scheme.surfaceContainerHighest, strokeCap = StrokeCap.Round,
                        gapSize = 0.dp, drawStopIndicator = {},
                    )
                }
            }
        }
        if (!transfer.active && transfer.saved.isNotEmpty()) Pill(stringResource(R.string.open), { onOpen(transfer) })
        IconButton({ if (transfer.active) onCancel(transfer) else onDismiss(transfer) }) {
            Icon(
                painterResource(R.drawable.ic_close),
                stringResource(if (transfer.active) R.string.cancel else R.string.dismiss),
                Modifier.size(20.dp),
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}

/** Four bars that dance while something plays and rest when it stops. */
@Composable
internal fun Equalizer(playing: Boolean, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val moves = LocalMoves.current
    val energy by animateFloatAsState(if (playing) 1f else 0f, tween(Motion.CALM), label = "energy")
    val levels = if (moves) {
        val forever = rememberInfiniteTransition(label = "equalizer")
        listOf(520 to 0.95f, 380 to 0.7f, 610 to 1f, 450 to 0.8f).map { (time, top) ->
            forever.animateFloat(0.25f, top, infiniteRepeatable(tween(time, easing = Motion.Emphasized), RepeatMode.Reverse), label = "bar")
        }
    } else null
    val rest = floatArrayOf(0.3f, 0.5f, 0.38f, 0.26f)
    val description = stringResource(if (playing) R.string.music_playing else R.string.music_paused)
    Canvas(modifier.size(22.dp).semantics { contentDescription = description }) {
        val bar = size.width / 7f
        for (i in 0 until 4) {
            val moving = levels?.get(i)?.value ?: 0.7f
            val level = rest[i] + (moving - rest[i]) * energy
            val height = size.height * level
            drawRoundRect(
                color,
                topLeft = Offset(i * bar * 2f, size.height - height),
                size = Size(bar, height),
                cornerRadius = CornerRadius(bar / 2f),
            )
        }
    }
}
