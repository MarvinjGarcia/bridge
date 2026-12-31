package com.marvinjgarcia.bridge.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.marvinjgarcia.bridge.R
import kotlinx.coroutines.delay

/** Where the symbol of the first screen is, so that the one of the opening lands exactly on it. */
@Stable
internal class Landing {
    var spot by mutableStateOf<Rect?>(null)
}

/**
 * As wide as Android draws the symbol on its own start screen, which is where this one begins.
 * Apart, the two devices take more room than the symbol, and Android only shows a circle of 192dp.
 */
private val OpeningSymbol = 132.dp

/** While the two come together the picture comes closer, and the symbol ends this much bigger. */
private const val CLOSER = 1.14f

/** The middle of what is drawn of the symbol, in its own units. The start screen centers that. */
private const val MIDDLE_X = 310f
private const val MIDDLE_Y = 198.5f

/**
 * What is seen when the app opens. It begins as the picture Android was showing, so nothing
 * jumps: a laptop and a phone, apart. They come together, the corners that face each other open
 * and the bridge rises between them, which leaves the symbol. Then the name appears and, small
 * at the foot, the signature of who made it. At the end the symbol travels to its place on the
 * first screen, which arrives around it.
 *
 * A touch hurries it. With the animations of Android off, the symbol is simply there for a moment.
 */
@Composable
internal fun Opening(landing: Landing, onLeave: () -> Unit, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = bridgeColors
    val moves = LocalMoves.current
    val haptics = LocalHapticFeedback.current
    val clock = remember { Animatable(if (moves) 0f else Beat.BUILT) }
    val leave = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val pieces = remember { Pieces() }

    LaunchedEffect(leaving) {
        if (!leaving) {
            if (moves) {
                settle()
                delay(Beat.STILL_MS)
                clock.animateTo(Beat.TOUCH, tween(Beat.TOUCH.toInt(), easing = LinearEasing))
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                clock.animateTo(Beat.BUILT, tween((Beat.BUILT - Beat.TOUCH).toInt(), easing = LinearEasing))
            }
            delay(Beat.SHOWN_MS)
            leaving = true
        } else {
            // A touch in the middle hurries what is left of the drawing, it does not cut it.
            if (clock.value < Beat.BUILT) clock.animateTo(Beat.BUILT, tween(Beat.HURRY_MS, easing = LinearEasing))
            onLeave()
            leave.animateTo(1f, tween(Beat.FLIGHT_MS, easing = Motion.Emphasized))
            onDone()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind { drawRect(scheme.background, alpha = 1f - (leave.value / 0.7f).coerceAtMost(1f)) }
            .pointerInput(Unit) { detectTapGestures { leaving = true } }
            // The screen under it is the one that speaks to whoever cannot see.
            .clearAndSetSemantics {}
    ) {
        // What is written leaves first, so that the symbol travels alone.
        val word = { ease(part(clock.value, Beat.WORD, Beat.BUILT)) }
        val written = { word() * (1f - (leave.value / 0.3f).coerceAtMost(1f)) }

        Canvas(
            Modifier
                .fillMaxSize()
                // With nowhere to land, it just goes out.
                .graphicsLayer { alpha = if (landing.spot == null) 1f - leave.value else 1f }
        ) {
            val time = clock.value
            val near = OpeningSymbol.toPx() / Mark.WIDTH * lerp(1f, CLOSER, ease(part(time, 0f, Beat.RISEN)))
            val to = landing.spot
            val flown = if (to == null) 0f else leave.value
            val unit = lerp(near, (to?.width ?: 0f) / Mark.WIDTH, flown)
            val left = lerp(size.width / 2 - MIDDLE_X * near, to?.left ?: 0f, flown)
            val top = lerp(size.height / 2 - MIDDLE_Y * near, to?.top ?: 0f, flown)
            val ink = lerp(colors.markInk, colors.heroInk, leave.value)
            val accent = lerp(colors.markAccent, colors.heroAccent, leave.value)
            translate(left, top) {
                scale(unit, unit, pivot = Offset.Zero) {
                    // Where the two sides meet, a wave goes out and fades.
                    val wave = part(time, Beat.TOUCH, Beat.BUILT).let { 1f - (1f - it) * (1f - it) }
                    if (time > Beat.TOUCH && wave < 1f) {
                        drawCircle(
                            accent,
                            radius = 30f + wave * 190f,
                            center = Offset(Mark.SPLIT, 299f),
                            alpha = (1f - wave) * 0.6f,
                            style = Stroke(width = 4f + (1f - wave) * 8f),
                        )
                    }
                    if (time < Beat.RISEN) drawJoining(time, ink, accent, pieces) else drawSymbol(ink, accent)
                }
            }
        }

        Wordmark(
            Modifier
                .align(Alignment.Center)
                .offset(y = 72.dp)
                .height(28.dp)
                .graphicsLayer {
                    alpha = written()
                    translationY = (1f - word()) * 10.dp.toPx()
                }
        )

        // In the same place where Android shows it on its start screen.
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp).size(200.dp, 80.dp)) {
            Text(
                stringResource(R.string.about_developed_by),
                Modifier.align(Alignment.TopCenter).padding(top = 6.dp).graphicsLayer { alpha = written() },
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
            Image(
                painterResource(R.drawable.splash_signature),
                null,
                Modifier.fillMaxSize().graphicsLayer { alpha = 1f - (leave.value / 0.3f).coerceAtMost(1f) },
            )
        }
    }
}

/**
 * Waits for the busiest moment of the start to pass. Meanwhile the picture is the one Android was
 * showing, so the wait is not seen, and the drawing does not begin in jumps.
 */
private suspend fun settle() {
    val start = withFrameNanos { it }
    var last = start
    var smooth = 0
    while (smooth < 3 && last - start < 600_000_000L) {
        val now = withFrameNanos { it }
        smooth = if (now - last < 24_000_000L) smooth + 1 else 0
        last = now
    }
}

/** When each thing happens, in thousandths of a second since the two devices start to move. */
private object Beat {
    /** The picture Android was showing stays a moment before anything moves. */
    const val STILL_MS = 60L

    /** The two devices are in their place. */
    const val TOGETHER = 460f

    /** The laptop lets go of its right side and of the end of its bottom. */
    const val LAPTOP_FROM = 170f
    const val LAPTOP_TO = 460f

    /** The phone lets go of the corner that faces the laptop. */
    const val PHONE_FROM = 250f
    const val PHONE_TO = 520f

    /** The phone's side of the bridge reaches along the ground for the middle. */
    const val REACH_FROM = 300f
    const val REACH_TO = 640f

    /** The bridge rises. */
    const val RISE = 480f
    const val RISEN = 940f

    /** The two sides have met at the top. It is felt in the hand. */
    const val TOUCH = 665f

    const val WORD = 880f
    const val BUILT = 1280f

    /** How long the name and the signature stay before the first screen comes. */
    const val SHOWN_MS = 600L
    const val HURRY_MS = 220
    const val FLIGHT_MS = 680
}

/** How far from its place each device starts, in the units of the symbol. */
private const val APART = 100f

/** They leave slowly and arrive more slowly still. */
private val Glide = CubicBezierEasing(0.35f, 0f, 0.1f, 1f)

/** Goes a little past and comes back, like something with weight. */
private val Spring = CubicBezierEasing(0.3f, 1.45f, 0.56f, 1f)

private fun part(time: Float, from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f)

private fun ease(x: Float) = FastOutSlowInEasing.transform(x)

/** What the drawing of the opening builds again in each picture, kept so that it is not made anew. */
private class Pieces {
    val corner = Path()
    val deck = Path()
    val stub = Path()

    /** The middle of the phone's wall from above its end, around its corner and into its bottom. */
    val wall = PathMeasure().apply { setPath(Drawing.parse("M 428 270 V 333 C 428 350.12 441.88 364 459 364 H 480"), false) }
}

/**
 * The symbol while it is being made, in its box of 640 by 400. It is drawn with whole pieces of
 * one thickness that shorten or grow, never by bending one outline into another, so every picture
 * in between is clean. The last one is exactly the symbol of the brand.
 */
private fun DrawScope.drawJoining(time: Float, ink: Color, accent: Color, pieces: Pieces) {
    val apart = APART * (1f - Glide.transform(part(time, 0f, Beat.TOGETHER)))
    val open = ease(part(time, Beat.LAPTOP_FROM, Beat.LAPTOP_TO))
    val let = ease(part(time, Beat.PHONE_FROM, Beat.PHONE_TO))
    val reach = 476f - (476f - Mark.SPLIT) * ease(part(time, Beat.REACH_FROM, Beat.REACH_TO))
    val rising = time > Beat.RISE
    if (rising) pieces.deck.arch(Spring.transform(part(time, Beat.RISE, Beat.RISEN)))

    translate(left = -apart) {
        // What stays of the laptop as it is: its left side, its top and the start of its bottom.
        clipRect(left = -APART, top = 0f, right = 360f, bottom = Mark.HEIGHT) { drawPath(Drawing.laptop, ink) }
        // Its right side goes up like a curtain, and the corner above it ends square.
        val wallEnd = 332f - 223f * open
        val square = part(open, 0.5f, 1f)
        val round = 17f * (1f - square)
        pieces.corner.run {
            rewind()
            moveTo(340f, 75f)
            lineTo(lerp(375f, 426f, square), 75f)
            cubicTo(lerp(403.17f, 426f, square), 75f, 426f, lerp(97.83f, 92f, square), 426f, 109f + round)
            lineTo(426f, wallEnd)
            lineTo(392f, wallEnd)
            lineTo(392f, 109f + round)
            cubicTo(392f, 109f + round * 0.4477f, 392f - round * 0.4477f, 109f, 392f - round, 109f)
            lineTo(340f, 109f)
            close()
        }
        drawPath(pieces.corner, ink)
        // And its bottom shortens to where the bridge will pass.
        val bottomEnd = 426f - 217f * open
        if (bottomEnd > 209f) drawRect(ink, Offset(150f, 298f), Size(bottomEnd - 150f, 34f))

        if (rising) {
            clipRect(left = -APART, top = 0f, right = reach, bottom = Mark.HEIGHT) { drawPath(pieces.deck, ink) }
        } else {
            drawRoundRect(ink, Offset(0f, 346f), Size(442f, 36f), CornerRadius(18f))
        }
    }

    translate(left = apart) {
        // The phone's side of the bridge goes over the base of the laptop, up to the middle.
        if (rising) {
            clipRect(left = reach, top = 0f, right = Mark.WIDTH, bottom = Mark.HEIGHT) { drawPath(pieces.deck, accent) }
        } else {
            drawRect(accent, Offset(reach, 346f), Size(480f - reach, 36f))
        }
        drawPath(Drawing.phone, accent)
        // The corner it lets go of: the wall parts from it, and what is left sinks into the bottom.
        if (let < 1f) {
            pieces.stub.rewind()
            pieces.wall.getSegment(pieces.wall.length * let, pieces.wall.length, pieces.stub, true)
            drawPath(pieces.stub, accent, style = Stroke(width = 36f))
        }
    }
}

/**
 * The deck of the bridge, flat with [rise] at zero and as in the symbol at one. Only the heights
 * change, so it rises in one piece.
 */
private fun Path.arch(rise: Float) {
    fun top(y: Float) = 346f - rise * (346f - y)
    fun under(y: Float) = 382f - rise * (382f - y)
    rewind()
    moveTo(18f, 346f)
    lineTo(210f, 346f)
    cubicTo(237f, top(346f), 253f, top(316f), 280f, top(300f))
    cubicTo(323f, top(274f), 373f, top(275f), 414f, top(300f))
    cubicTo(442f, top(317f), 454f, top(346f), 479f, 346f)
    lineTo(574f, 346f)
    lineTo(574f, 382f)
    lineTo(456f, 382f)
    cubicTo(436f, under(343f), 397f, under(318f), 352f, under(318f))
    cubicTo(307f, under(318f), 268f, under(343f), 248f, 382f)
    lineTo(18f, 382f)
    cubicTo(8.059f, 382f, 0f, 373.941f, 0f, 364f)
    cubicTo(0f, 354.059f, 8.059f, 346f, 18f, 346f)
    close()
}
