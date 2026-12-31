package com.marvinjgarcia.bridge.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.marvinjgarcia.bridge.R
import com.marvinjgarcia.bridge.Traffic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** The paths of the brand, read once. Nobody changes them afterwards. */
internal object Drawing {
    val laptop = parse(Mark.LAPTOP)
    val phone = parse(Mark.PHONE)
    val deck = parse(Mark.DECK)
    val road = parse(Mark.ROAD)
    val word = parse(Mark.WORD)

    fun parse(data: String): Path = PathParser().parsePathString(data).toPath()
}

/**
 * Draws the symbol in its box of 640 by 400. With a [gap] the bridge is open in the middle and
 * the Mac side fades, which is how the app says that the Mac is not there.
 */
internal fun DrawScope.drawSymbol(ink: Color, accent: Color, gap: Float = 0f, macAlpha: Float = 1f) {
    drawPath(Drawing.laptop, ink, alpha = macAlpha)
    // Both halves end at the same pixel, so no line of the background shows between them.
    clipRect(left = 0f, top = 0f, right = Mark.SPLIT - gap / 2, bottom = Mark.HEIGHT) {
        drawPath(Drawing.deck, ink, alpha = macAlpha)
    }
    clipRect(left = Mark.SPLIT + gap / 2, top = 0f, right = Mark.WIDTH, bottom = Mark.HEIGHT) {
        drawPath(Drawing.deck, accent)
    }
    drawPath(Drawing.phone, accent)
}

/** A halo that leaves a device and fades, in the units of the symbol. */
private fun DrawScope.glow(device: Path, color: Color, value: Float) {
    if (value >= 1f) return
    drawPath(device, color, alpha = (1f - value) * 0.42f, style = Stroke(width = 10f + value * 44f, join = StrokeJoin.Round))
}

/** The logo with the word, in the colors of the theme. Give it a height. */
@Composable
internal fun Logo(modifier: Modifier = Modifier) {
    val colors = bridgeColors
    val word = MaterialTheme.colorScheme.onSurface
    val name = stringResource(R.string.app_name)
    Canvas(
        modifier
            .aspectRatio(Mark.LOGO_WIDTH / Mark.LOGO_HEIGHT)
            .semantics {
                contentDescription = name
                heading()
            }
    ) {
        val unit = size.height / Mark.LOGO_HEIGHT
        scale(unit, unit, pivot = Offset.Zero) {
            translate(Mark.SYMBOL_X, Mark.SYMBOL_Y) { drawSymbol(colors.markInk, colors.markAccent) }
            translate(Mark.WORD_X, Mark.WORD_Y) {
                scale(Mark.WORD_SCALE, Mark.WORD_SCALE, pivot = Offset.Zero) { drawPath(Drawing.word, word) }
            }
        }
    }
}

/** Only the word "bridge". Give it a height. */
@Composable
internal fun Wordmark(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    Canvas(modifier.aspectRatio(WORD_BOX_WIDTH / WORD_BOX_HEIGHT)) {
        val unit = size.height / WORD_BOX_HEIGHT
        scale(unit, unit, pivot = Offset.Zero) { drawPath(Drawing.word, color) }
    }
}

/** The box of the word in its own drawing, with the tail of the "g". */
private const val WORD_BOX_WIDTH = 606.5f
private const val WORD_BOX_HEIGHT = 191.2f

/** The symbol alone, still. Give it a width. */
@Composable
internal fun Symbol(ink: Color, accent: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.aspectRatio(Mark.WIDTH / Mark.HEIGHT)) {
        val unit = size.width / Mark.WIDTH
        scale(unit, unit, pivot = Offset.Zero) { drawSymbol(ink, accent) }
    }
}

/** How far apart the two halves of the bridge are while the Mac is not there. */
private const val OPEN = 136f
private const val NEAR = 96f

/** The top of the arch, where the two halves meet. */
private val Apex = Offset(Mark.SPLIT, 299f)

private class Crossing(val toMac: Boolean) {
    val progress = Animatable(0f)
}

/**
 * The symbol, alive. While the phone looks for the Mac, the bridge is open and its halves reach
 * for each other. When they connect it closes. And each thing that travels between the two crosses
 * it, in its direction.
 *
 * [welcome] plays the closing once when the screen opens already connected. While it is [resting],
 * behind the opening of the app, it stays whole and still, as the opening leaves it.
 */
@Composable
internal fun LivingBridge(
    connected: Boolean,
    eager: Boolean,
    traffic: Flow<Traffic>?,
    stream: Traffic?,
    welcome: Boolean,
    ink: Color,
    accent: Color,
    ground: Color,
    modifier: Modifier = Modifier,
    resting: Boolean = false,
) {
    val moves = LocalMoves.current
    val haptics = LocalHapticFeedback.current
    val gap = remember { Animatable(if (resting || (connected && !(welcome && moves))) 0f else OPEN) }
    val ripple = remember { Animatable(1f) }
    val crossings = remember { mutableStateListOf<Crossing>() }
    val macGlow = remember { Animatable(1f) }
    val phoneGlow = remember { Animatable(1f) }
    val opening = remember { booleanArrayOf(true) }
    val macAlpha by animateFloatAsState(if (connected || resting) 1f else 0.36f, tween(Motion.CALM), label = "mac")

    LaunchedEffect(connected, eager, moves, resting) {
        if (resting) return@LaunchedEffect
        val first = opening[0]
        opening[0] = false
        if (connected) {
            if (gap.value > 0f) {
                if (first) delay(260)
                gap.animateTo(0f, tween(if (moves) 620 else 0, easing = Motion.Emphasized))
                if (moves) {
                    // Only a real connection is felt in the hand, not the welcome.
                    if (!first) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    ripple.snapTo(0f)
                    ripple.animateTo(1f, tween(900, easing = Motion.Arrive))
                }
            }
        } else {
            ripple.snapTo(1f)
            gap.animateTo(OPEN, tween(Motion.CALM, easing = Motion.Emphasized))
            val time = if (eager) 480 else 1250
            while (moves) {
                gap.animateTo(NEAR, tween(time, easing = FastOutSlowInEasing))
                gap.animateTo(OPEN, tween(time, easing = FastOutSlowInEasing))
            }
        }
    }

    suspend fun cross(direction: Traffic, lands: Boolean) {
        val crossing = Crossing(direction == Traffic.TO_MAC)
        crossings += crossing
        try {
            crossing.progress.animateTo(1f, tween(1150, easing = Motion.Emphasized))
        } finally {
            crossings -= crossing
        }
        // The one that receives lights up for a moment. A file is many pieces: those just flow.
        if (lands) {
            val glow = if (crossing.toMac) macGlow else phoneGlow
            glow.snapTo(0f)
            glow.animateTo(1f, tween(Motion.SLOW, easing = Motion.Arrive))
        }
    }
    LaunchedEffect(traffic, moves) {
        if (moves) traffic?.collect { launch { cross(it, lands = true) } }
    }
    LaunchedEffect(stream, connected, moves) {
        while (moves && connected && stream != null) {
            launch { cross(stream, lands = false) }
            delay(540)
        }
    }

    val road = remember { PathMeasure().apply { setPath(Drawing.road, false) } }
    val piece = remember { Path() }
    Canvas(modifier.aspectRatio(Mark.WIDTH / Mark.HEIGHT)) {
        val unit = size.width / Mark.WIDTH
        scale(unit, unit, pivot = Offset.Zero) {
            val wave = ripple.value
            if (wave < 1f) {
                drawCircle(
                    accent,
                    radius = 28f + wave * 250f,
                    center = Apex,
                    alpha = (1f - wave) * 0.6f,
                    style = Stroke(width = 3f + (1f - wave) * 7f),
                )
            }
            glow(Drawing.laptop, ink, macGlow.value)
            glow(Drawing.phone, accent, phoneGlow.value)
            drawSymbol(ink, accent, gap.value, macAlpha)
            if (gap.value == 0f) {
                for (crossing in crossings) {
                    val progress = crossing.progress.value
                    val at = (if (crossing.toMac) 1f - progress else progress) * road.length
                    piece.rewind()
                    road.getSegment((at - 17f).coerceAtLeast(0f), (at + 17f).coerceAtMost(road.length), piece, true)
                    val fade = minOf(1f, progress / 0.1f, (1f - progress) / 0.1f)
                    drawPath(piece, ground, alpha = fade, style = Stroke(width = 13f, cap = StrokeCap.Round))
                }
            }
        }
    }
}
