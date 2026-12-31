package com.marvinjgarcia.bridge.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** The things the app does. Each has a drawing that tells it without words. */
internal enum class Feature(val turnMs: Int) {
    FILES(6200),
    CLIPBOARD(7400),
    CODES(5800),
    MUSIC(6600),
    NOTIFICATIONS(7600),
}

/*
 * Every drawing has the same stage: the Mac at the left, the phone at the right and the bridge
 * of the logo between them, in a box of 268 by 116. What changes is what crosses it.
 *
 * Each story is written against a clock that goes from 0 to 1 and starts where it ends: with
 * everything already done. So a drawing that is not moving shows the whole idea, and one that
 * moves begins by clearing what it is about to do again.
 */
private const val WIDE = 268f
private const val TALL = 116f

/** Where the bridge is seen, and the longer way that what crosses it follows from one screen to the other. */
private val Road: Path by lazy { path("M138 99 H140 C154 99 160 72 176 72 C192 72 198 99 212 99 H214") }
private val Track: PathMeasure by lazy {
    PathMeasure().apply { setPath(path("M110 99 H140 C154 99 160 72 176 72 C192 72 198 99 212 99 H230"), false) }
}

/** What crosses comes out from behind one device and goes in behind the other. */
private const val MAC_EDGE = 123.6f
private const val PHONE_EDGE = 212.4f
private const val APEX = 176f

/**
 * What is inside the phone is written as if the phone began at 254, and drawn where it really is.
 * It keeps the numbers of each story readable: the Mac is the left hundred and the phone 254 to 302.
 */
private const val PHONE_LEFT = 214f

private inline fun DrawScope.onPhone(block: DrawScope.() -> Unit) = translate(left = PHONE_LEFT - 254f, block = block)

private fun path(data: String): Path = PathParser().parsePathString(data).toPath()

/**
 * The drawing of a feature, which tells its story again and again. When the user turned
 * animations off it stays still on its last picture.
 */
@Composable
internal fun Scene(feature: Feature, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val paper = bridgeColors.card
    val moves = LocalMoves.current
    val clock = remember { Animatable(0f) }
    LaunchedEffect(feature, moves) {
        clock.snapTo(0f)
        while (moves) {
            clock.animateTo(1f, tween(feature.turnMs, easing = LinearEasing))
            clock.snapTo(0f)
        }
    }
    Canvas(modifier.aspectRatio(WIDE / TALL).clearAndSetSemantics {}) {
        val unit = size.width / WIDE
        val pens = Pens(scheme.onSurface, scheme.outline, scheme.primary, paper, 2.dp.toPx() / unit)
        val time = clock.value
        scale(unit, unit, pivot = Offset.Zero) {
            stage(pens)
            when (feature) {
                Feature.FILES -> files(pens, time)
                Feature.CLIPBOARD -> clipboard(pens, time)
                Feature.CODES -> codes(pens, time)
                Feature.MUSIC -> music(pens, time)
                Feature.NOTIFICATIONS -> notifications(pens, time)
            }
        }
    }
}

/** The drawing as the first thing of the page of a feature, with a line that says which way things go. */
@Composable
internal fun SceneCard(feature: Feature, caption: String, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Scene(feature, Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 24.dp))
        Text(
            caption,
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/*
 * The still pictures of the first screen: what each feature carries, alone, in a box of 68 by 40.
 * They are made of the same pieces as the stories, so a card and its page look like one thing.
 */
private const val EMBLEM_WIDE = 68f
private const val EMBLEM_TALL = 40f

/** What a feature carries, drawn alone and still: the picture of its card on the first screen. */
@Composable
internal fun Emblem(feature: Feature, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val paper = bridgeColors.card
    Canvas(modifier.aspectRatio(EMBLEM_WIDE / EMBLEM_TALL).clearAndSetSemantics {}) {
        val unit = size.width / EMBLEM_WIDE
        val pens = Pens(scheme.onSurface, scheme.outline, scheme.primary, paper, 2.dp.toPx() / unit)
        scale(unit, unit, pivot = Offset.Zero) {
            when (feature) {
                Feature.FILES -> filesEmblem(pens)
                Feature.CLIPBOARD -> clipboardEmblem(pens)
                Feature.CODES -> codesEmblem(pens)
                Feature.MUSIC -> musicEmblem(pens)
                Feature.NOTIFICATIONS -> notificationsEmblem(pens)
            }
        }
    }
}

/** A photo and a document, one over the other as they fall on a table. */
private fun DrawScope.filesEmblem(pens: Pens) {
    rotate(-9f, Offset(25f, 21f)) { photo(pens, Offset(25f, 21f)) }
    rotate(8f, Offset(45f, 20f)) { sheet(pens, Offset(45f, 20f)) }
}

/** A clipboard with one of its lines marked, as when a text is selected. */
private fun DrawScope.clipboardEmblem(pens: Pens) {
    box(pens, 22f, 7f, 46f, 36f, 4.5f, pens.paper, filled = true)
    box(pens, 22f, 7f, 46f, 36f, 4.5f, pens.ink)
    pill(pens, Offset(34f, 7f), 13f, 6.4f, pens.paper)
    pill(pens, Offset(34f, 7f), 10f, 4.2f, pens.accent)
    bar(27f, 41f, 15.5f, pens.soft, pens.thin)
    box(pens, 24.8f, 18.6f, 42.2f, 25.4f, 2.4f, pens.accent, 0.26f, filled = true)
    bar(27f, 39.5f, 22f, pens.accent, pens.thin)
    drawCircle(pens.accent, 1.5f, Offset(24.8f, 26.4f))
    drawCircle(pens.accent, 1.5f, Offset(42.2f, 26.4f))
    bar(27f, 36f, 30f, pens.soft, pens.thin)
}

/** A message with a code in it, and the code is what stands out. */
private fun DrawScope.codesEmblem(pens: Pens) {
    val bubble = Path().apply {
        moveTo(21f, 5f)
        lineTo(47f, 5f)
        quadraticTo(54f, 5f, 54f, 12f)
        lineTo(54f, 22f)
        quadraticTo(54f, 29f, 47f, 29f)
        lineTo(29.5f, 29f)
        lineTo(20.5f, 36f)
        lineTo(21.5f, 29f)
        lineTo(21f, 29f)
        quadraticTo(14f, 29f, 14f, 22f)
        lineTo(14f, 12f)
        quadraticTo(14f, 5f, 21f, 5f)
        close()
    }
    drawPath(bubble, pens.paper)
    drawPath(bubble, pens.ink, style = pens.stroke)
    bar(20.5f, 38f, 12f, pens.soft, pens.thin)
    val code = Offset(34f, 20.5f)
    pill(pens, code, 29f, 9.6f, pens.accent)
    for (i in 0..3) drawCircle(pens.paper, 1.25f, Offset(code.x + (i - 1.5f) * 5.6f, code.y))
}

/** A record coming out of its sleeve, with the music drawn on it. */
private fun DrawScope.musicEmblem(pens: Pens) {
    val disc = Offset(44f, 20f)
    drawCircle(pens.paper, 12.5f, disc)
    drawCircle(pens.ink, 12.5f, disc, style = pens.stroke)
    drawCircle(pens.soft, 8f, disc, style = Stroke(pens.line * 0.6f))
    drawCircle(pens.accent, 3.4f, disc)
    box(pens, 13f, 7f, 39f, 33f, 4.5f, pens.paper, filled = true)
    box(pens, 13f, 7f, 39f, 33f, 4.5f, pens.ink)
    val tall = floatArrayOf(7f, 12.5f, 5f, 9.5f)
    for (i in tall.indices) {
        val x = 19.4f + i * 4.4f
        drawLine(pens.accent, Offset(x, 26.5f), Offset(x, 26.5f - tall[i]), 2.5f, StrokeCap.Round)
    }
}

/** A notification as it lands on a screen, with the dot of what is new. */
private fun DrawScope.notificationsEmblem(pens: Pens) {
    box(pens, 10f, 9f, 56f, 33f, 7f, pens.paper, filled = true)
    box(pens, 10f, 9f, 56f, 33f, 7f, pens.ink)
    box(pens, 16f, 15f, 28f, 27f, 3.6f, pens.accent, filled = true)
    bar(33.5f, 50f, 17.5f, pens.soft, pens.thin)
    bar(33.5f, 44f, 24.5f, pens.soft, pens.thin)
    drawCircle(pens.paper, 6.2f, Offset(55f, 10f))
    drawCircle(pens.accent, 4f, Offset(55f, 10f))
}

private class Pens(val ink: Color, val soft: Color, val accent: Color, val paper: Color, val line: Float) {
    val stroke = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round)

    /** A line of text. */
    val thick = line * 1.9f

    /** A line inside something small. */
    val thin = line * 1.2f
}

// The clock.

private const val CLEAR = 0.06f

private fun part(time: Float, from: Float, to: Float) = ((time - from) / (to - from)).coerceIn(0f, 1f)

private fun ease(x: Float) = FastOutSlowInEasing.transform(x)

/** Up and down again. */
private fun bump(x: Float) = sin(PI.toFloat() * x)

/** Arrives a little too far and comes back. */
private fun pop(x: Float): Float {
    val back = x - 1f
    return 1f + 2.70158f * back * back * back + 1.70158f * back * back
}

/** How much is seen of what the story leaves done at [from]: it clears as the clock starts and returns then. */
private fun shown(time: Float, from: Float) = if (time < from) 1f - part(time, 0f, CLEAR) else part(time, from, from + 0.03f)

/** Its size as it returns. */
private fun grown(time: Float, from: Float, to: Float) = if (time < from) 1f else pop(part(time, from, to))

/** Its length as it returns, for what is written and not dropped. */
private fun written(time: Float, from: Float, to: Float) = if (time < from) 1f else ease(part(time, from, to))

private class Ride(val at: Offset, val alpha: Float)

/** Where something that crosses the bridge is, between [from] and [to]. Null while it is not crossing. */
private fun ride(time: Float, from: Float, to: Float, toPhone: Boolean): Ride? {
    if (time <= from || time >= to) return null
    val done = ease(part(time, from, to))
    val along = if (toPhone) done else 1f - done
    return Ride(Track.getPosition(along * Track.length), minOf(1f, done / 0.08f, (1f - done) / 0.08f))
}

// The pieces.

private fun DrawScope.box(
    pens: Pens, left: Float, top: Float, right: Float, bottom: Float, radius: Float,
    color: Color, alpha: Float = 1f, filled: Boolean = false,
) {
    if (alpha <= 0f) return
    drawRoundRect(
        color, Offset(left, top), Size(right - left, bottom - top), CornerRadius(radius),
        alpha = alpha, style = if (filled) Fill else pens.stroke,
    )
}

private fun DrawScope.bar(from: Float, to: Float, y: Float, color: Color, thick: Float, alpha: Float = 1f) {
    if (alpha <= 0f) return
    drawLine(color, Offset(from, y), Offset(to, y), thick, StrokeCap.Round, alpha = alpha)
}

private fun DrawScope.pill(pens: Pens, center: Offset, wide: Float, tall: Float, color: Color, alpha: Float = 1f, filled: Boolean = true) =
    box(pens, center.x - wide / 2, center.y - tall / 2, center.x + wide / 2, center.y + tall / 2, tall / 2, color, alpha, filled)

/** The three dots that stand for a code. */
private fun DrawScope.dots(center: Offset, color: Color, alpha: Float) {
    if (alpha <= 0f) return
    for (i in -1..1) drawCircle(color, 1.6f, Offset(center.x + i * 6.5f, center.y), alpha = alpha)
}

private fun DrawScope.check(pens: Pens, center: Offset, color: Color, alpha: Float) {
    val mark = Path().apply {
        moveTo(center.x - 3.8f, center.y + 0.3f)
        lineTo(center.x - 1.2f, center.y + 2.9f)
        lineTo(center.x + 3.9f, center.y - 2.7f)
    }
    drawPath(mark, color, alpha = alpha, style = pens.stroke)
}

/** A document: a sheet with a folded corner. */
private fun DrawScope.sheet(pens: Pens, center: Offset, alpha: Float = 1f, size: Float = 1f) {
    if (alpha <= 0f) return
    scale(size, center) {
        val left = center.x - 9.5f
        val top = center.y - 12.5f
        val right = center.x + 9.5f
        val bottom = center.y + 12.5f
        val fold = 6.5f
        val outline = Path().apply {
            moveTo(left + 3f, top)
            lineTo(right - fold, top)
            lineTo(right, top + fold)
            lineTo(right, bottom - 3f)
            quadraticTo(right, bottom, right - 3f, bottom)
            lineTo(left + 3f, bottom)
            quadraticTo(left, bottom, left, bottom - 3f)
            lineTo(left, top + 3f)
            quadraticTo(left, top, left + 3f, top)
            close()
        }
        drawPath(outline, pens.paper, alpha = alpha)
        drawPath(outline, pens.ink, alpha = alpha, style = pens.stroke)
        bar(left + 5f, right - 5f, center.y + 1.5f, pens.soft, pens.thin, alpha)
        bar(left + 5f, right - 8f, center.y + 7f, pens.soft, pens.thin, alpha)
    }
}

/** A photo: a sun and two hills. */
private fun DrawScope.photo(pens: Pens, center: Offset, alpha: Float = 1f, size: Float = 1f) {
    if (alpha <= 0f) return
    scale(size, center) {
        box(pens, center.x - 14f, center.y - 11f, center.x + 14f, center.y + 11f, 4.5f, pens.paper, alpha, filled = true)
        box(pens, center.x - 14f, center.y - 11f, center.x + 14f, center.y + 11f, 4.5f, pens.ink, alpha)
        drawCircle(pens.accent, 3.1f, Offset(center.x - 6.5f, center.y - 3.8f), alpha = alpha)
        val hills = Path().apply {
            moveTo(center.x - 10f, center.y + 6.5f)
            lineTo(center.x - 1.5f, center.y - 1f)
            lineTo(center.x + 3f, center.y + 3.5f)
            lineTo(center.x + 6f, center.y + 1f)
            lineTo(center.x + 10f, center.y + 6.5f)
        }
        drawPath(hills, pens.accent, alpha = alpha, style = pens.stroke)
    }
}

/** Skip to the next song, or to the previous one with [way] at -1. */
private fun DrawScope.skip(pens: Pens, center: Offset, way: Float, alpha: Float) {
    val arrow = Path().apply {
        moveTo(center.x - 3.5f * way, center.y - 4.5f)
        lineTo(center.x + 3.5f * way, center.y)
        lineTo(center.x - 3.5f * way, center.y + 4.5f)
        close()
    }
    drawPath(arrow, pens.ink, alpha = alpha, style = pens.stroke)
    val stop = center.x + 6.8f * way
    drawLine(pens.ink, Offset(stop, center.y - 4.5f), Offset(stop, center.y + 4.5f), pens.line, StrokeCap.Round, alpha = alpha)
}

/** The Mac in the ink of the screen, the phone in green and the bridge half and half, as in the logo. */
private fun DrawScope.stage(pens: Pens) {
    box(pens, 22f, 28f, 122f, 94f, 8f, pens.ink)
    box(pens, 6f, 94f, 138f, 103f, 4f, pens.ink)
    onPhone {
        box(pens, 254f, 12f, 302f, 103f, 11f, pens.accent)
        drawLine(pens.accent, Offset(273f, 20.5f), Offset(283f, 20.5f), pens.line, StrokeCap.Round)
    }
    clipRect(0f, 0f, APEX, TALL) { drawPath(Road, pens.ink, style = pens.stroke) }
    clipRect(APEX, 0f, WIDE, TALL) { drawPath(Road, pens.accent, style = pens.stroke) }
}

/** What crosses is drawn only between the two devices. */
private inline fun DrawScope.crossing(block: DrawScope.() -> Unit) = clipRect(MAC_EDGE, 0f, PHONE_EDGE, TALL, block = block)

// The stories.

/** A document goes from the phone to the Mac, and a photo comes back. */
private fun DrawScope.files(pens: Pens, time: Float) {
    photo(pens, Offset(55f, 61f), size = 1f + 0.12f * bump(part(time, 0.47f, 0.55f)))
    sheet(pens, Offset(98f, 61f), shown(time, 0.38f), grown(time, 0.38f, 0.48f))
    onPhone {
        sheet(pens, Offset(278f, 43f), size = 1f + 0.12f * bump(part(time, 0.05f, 0.13f)))
        photo(pens, Offset(278f, 78f), shown(time, 0.80f), grown(time, 0.80f, 0.90f))
    }
    crossing {
        ride(time, 0.10f, 0.40f, toPhone = false)?.let { sheet(pens, Offset(it.at.x, it.at.y - 17f), it.alpha) }
        ride(time, 0.52f, 0.82f, toPhone = true)?.let { photo(pens, Offset(it.at.x, it.at.y - 15.5f), it.alpha) }
    }
}

/** A line is marked on the Mac and appears written on the phone. Then one of the phone, on the Mac. */
private fun DrawScope.clipboard(pens: Pens, time: Float) {
    if (time > 0.08f) {
        val marked = ease(part(time, 0.08f, 0.15f))
        box(pens, 31f, 49.5f, 31f + 62f * marked, 62.5f, 4.5f, pens.accent, 0.24f * (1f - part(time, 0.26f, 0.34f)), filled = true)
    }
    bar(36f, 104f, 44f, pens.soft, pens.thick)
    bar(36f, 88f, 56f, pens.soft, pens.thick)
    bar(36f, 98f, 68f, pens.soft, pens.thick)
    bar(36f, 36f + 42f * written(time, 0.85f, 0.93f), 80f, pens.accent, pens.thick, shown(time, 0.85f))

    onPhone {
        if (time > 0.53f) {
            val marked = ease(part(time, 0.53f, 0.60f))
            box(pens, 260f, 27.5f, 260f + 36f * marked, 40.5f, 4.5f, pens.accent, 0.24f * (1f - part(time, 0.70f, 0.78f)), filled = true)
        }
        bar(265f, 291f, 34f, pens.soft, pens.thick)
        bar(265f, 283f, 45f, pens.soft, pens.thick)
        // The field where it is pasted.
        box(pens, 261f, 65f, 295f, 85f, 6f, pens.soft)
        bar(267.5f, 267.5f + 21f * written(time, 0.41f, 0.49f), 75f, pens.accent, pens.thick, shown(time, 0.41f))
    }

    crossing {
        ride(time, 0.17f, 0.42f, toPhone = true)?.let { copied(pens, Offset(it.at.x, it.at.y - 11.5f), it.alpha) }
        ride(time, 0.62f, 0.86f, toPhone = false)?.let { copied(pens, Offset(it.at.x, it.at.y - 11.5f), it.alpha) }
    }
}

private fun DrawScope.copied(pens: Pens, center: Offset, alpha: Float) {
    pill(pens, center, 27f, 13f, pens.accent, alpha)
    bar(center.x - 6.5f, center.x + 6.5f, center.y, pens.paper, pens.thin, alpha)
}

/** A message arrives at the phone. Only its code crosses, and the Mac offers to copy it. */
private fun DrawScope.codes(pens: Pens, time: Float) {
    val message = shown(time, 0.10f)
    if (message > 0f) onPhone {
        scale(grown(time, 0.10f, 0.20f), Offset(278f, 54f)) {
            box(pens, 261f, 30f, 295f, 78f, 8f, pens.ink, message)
            bar(267f, 289f, 40f, pens.soft, pens.thick, message)
            bar(267f, 281f, 50f, pens.soft, pens.thick, message)
            val code = Offset(278f, 65f)
            // It lights up when the app finds it.
            pill(pens, code, 26f, 12f, pens.accent, message * 0.4f * bump(part(time, 0.19f, 0.31f)))
            pill(pens, code, 26f, 12f, pens.accent, message, filled = false)
            dots(code, pens.accent, message)
        }
    }

    val card = shown(time, 0.52f)
    if (card > 0f) {
        val pressed = time < 0.52f || time >= 0.70f
        translate(top = if (time < 0.52f) 0f else -12f * (1f - ease(part(time, 0.52f, 0.61f)))) {
            box(pens, 34f, 44f, 110f, 74f, 8f, pens.paper, card, filled = true)
            box(pens, 34f, 44f, 110f, 74f, 8f, pens.ink, card)
            pill(pens, Offset(57f, 59f), 28f, 12f, pens.accent, card)
            dots(Offset(57f, 59f), pens.paper, card)
            val button = Offset(92f, 59f)
            if (pressed) {
                scale(grown(time, 0.70f, 0.79f), button) {
                    drawCircle(pens.accent, 8.5f, button, alpha = card)
                    check(pens, button, pens.paper, card)
                }
            } else {
                pill(pens, button, 22f, 12f, pens.soft, card, filled = false)
                bar(88f, 96f, 59f, pens.soft, pens.thin, card)
            }
            val touch = part(time, 0.65f, 0.76f)
            if (touch > 0f && touch < 1f) {
                drawCircle(pens.accent, 7f + 11f * touch, button, alpha = (1f - touch) * 0.55f, style = pens.stroke)
            }
        }
    }

    crossing {
        ride(time, 0.26f, 0.54f, toPhone = false)?.let {
            val center = Offset(it.at.x, it.at.y - 11.5f)
            pill(pens, center, 26f, 12f, pens.accent, it.alpha)
            dots(center, pens.paper, it.alpha)
        }
    }
}

/** A notification arrives at the phone and shows on the Mac. What is answered there goes back. */
private fun DrawScope.notifications(pens: Pens, time: Float) {
    onPhone {
        val note = shown(time, 0.08f)
        if (note > 0f) scale(grown(time, 0.08f, 0.18f), Offset(278f, 42f)) {
            box(pens, 260f, 28f, 296f, 56f, 7f, pens.ink, note)
            box(pens, 264.5f, 37.5f, 273.5f, 46.5f, 2.8f, pens.accent, note, filled = true)
            bar(279f, 290f, 37.5f, pens.soft, pens.thick, note)
            bar(279f, 286f, 46.5f, pens.soft, pens.thick, note)
        }
        // The answer, on the side of whoever writes it.
        val answer = shown(time, 0.88f)
        if (answer > 0f) scale(grown(time, 0.88f, 0.96f), Offset(284f, 72f)) {
            pill(pens, Offset(284f, 72f), 24f, 13f, pens.accent, answer)
            bar(278f, 290f, 72f, pens.paper, pens.thin, answer)
        }
    }

    val card = shown(time, 0.44f)
    if (card > 0f) {
        // It comes down from the edge of the screen, as they do on a Mac.
        translate(top = if (time < 0.44f) 0f else -10f * (1f - ease(part(time, 0.44f, 0.53f)))) {
            box(pens, 58f, 36f, 114f, 60f, 7f, pens.paper, card, filled = true)
            box(pens, 58f, 36f, 114f, 60f, 7f, pens.ink, card)
            box(pens, 63.5f, 42.5f, 74.5f, 53.5f, 3.2f, pens.accent, card, filled = true)
            bar(81f, 106f, 44f, pens.soft, pens.thick, card)
            bar(81f, 97f, 53f, pens.soft, pens.thick, card)
        }
        // Where the answer is written, and the mark of having sent it.
        val field = if (time < 0.44f) card else part(time, 0.53f, 0.58f)
        pill(pens, Offset(86f, 75f), 56f, 15f, pens.soft, field, filled = false)
        if (time >= 0.58f && time < 0.76f) {
            bar(66f, 66f + 28f * written(time, 0.58f, 0.68f), 75f, pens.accent, pens.thick, 1f - part(time, 0.72f, 0.76f))
        }
        if (time < 0.44f || time >= 0.74f) {
            val mark = Offset(104.5f, 75f)
            scale(grown(time, 0.74f, 0.82f), mark) {
                drawCircle(pens.accent, 5.4f, mark, alpha = card)
                scale(0.72f, mark) { check(pens, mark, pens.paper, card) }
            }
        }
    }

    crossing {
        ride(time, 0.20f, 0.46f, toPhone = false)?.let {
            val center = Offset(it.at.x, it.at.y - 12f)
            pill(pens, center, 30f, 14f, pens.paper, it.alpha)
            pill(pens, center, 30f, 14f, pens.ink, it.alpha, filled = false)
            box(pens, center.x - 10.5f, center.y - 3.2f, center.x - 4.1f, center.y + 3.2f, 2f, pens.accent, it.alpha, filled = true)
            bar(center.x, center.x + 9f, center.y, pens.soft, pens.thin, it.alpha)
        }
        ride(time, 0.72f, 0.90f, toPhone = true)?.let { copied(pens, Offset(it.at.x, it.at.y - 11.5f), it.alpha) }
    }
}

/** How often each bar of the phone goes up and down in one turn. Whole numbers, so the turn closes. */
private val Beats = intArrayOf(7, 9, 6, 8)

/** The title goes to the Mac. From there, a press pauses the phone and another one plays it again. */
private fun DrawScope.music(pens: Pens, time: Float) {
    val quiet = part(time, 0.64f, 0.69f) * (1f - part(time, 0.91f, 0.96f))
    onPhone {
        for (i in Beats.indices) {
            val beat = abs(sin(2f * PI.toFloat() * (Beats[i] * time + i * 0.23f)))
            val tall = (5f + 14f * beat) * (1f - quiet) + 2.5f * quiet
            val x = 266f + i * 8f
            drawLine(pens.accent, Offset(x, 58f), Offset(x, 58f - tall), 4.4f, StrokeCap.Round)
        }
        bar(265f, 291f, 72f, pens.soft, pens.thick)
        bar(269f, 287f, 82f, pens.soft, pens.thick)
    }

    val player = shown(time, 0.34f)
    if (player > 0f) {
        scale(grown(time, 0.34f, 0.44f), Offset(72f, 61f)) {
            bar(42f, 100f, 42f, pens.ink, pens.thick, player)
            bar(42f, 82f, 53f, pens.soft, pens.thick, player)
            skip(pens, Offset(47f, 76f), -1f, player)
            skip(pens, Offset(97f, 76f), 1f, player)
            val key = Offset(72f, 76f)
            val press = 1f - 0.18f * (bump(part(time, 0.50f, 0.57f)) + bump(part(time, 0.76f, 0.83f)))
            scale(press, key) {
                drawCircle(pens.accent, 10.5f, key, alpha = player)
                if (time >= 0.53f && time < 0.79f) {
                    // Paused: the key offers to play.
                    val play = Path().apply {
                        moveTo(key.x - 3f, key.y - 4.6f)
                        lineTo(key.x + 4.6f, key.y)
                        lineTo(key.x - 3f, key.y + 4.6f)
                        close()
                    }
                    drawPath(play, pens.paper, alpha = player)
                } else {
                    drawLine(pens.paper, Offset(key.x - 3f, key.y - 4f), Offset(key.x - 3f, key.y + 4f), 2.8f, StrokeCap.Round, alpha = player)
                    drawLine(pens.paper, Offset(key.x + 3f, key.y - 4f), Offset(key.x + 3f, key.y + 4f), 2.8f, StrokeCap.Round, alpha = player)
                }
            }
        }
    }

    crossing {
        ride(time, 0.10f, 0.36f, toPhone = false)?.let {
            val center = Offset(it.at.x, it.at.y - 12f)
            pill(pens, center, 30f, 14f, pens.paper, it.alpha)
            pill(pens, center, 30f, 14f, pens.ink, it.alpha, filled = false)
            drawCircle(pens.accent, 2.2f, Offset(center.x - 8f, center.y + 2f), alpha = it.alpha)
            drawLine(pens.accent, Offset(center.x - 6f, center.y + 2f), Offset(center.x - 6f, center.y - 3.6f), pens.thin, StrokeCap.Round, alpha = it.alpha)
            bar(center.x - 1f, center.x + 9f, center.y, pens.soft, pens.thin, it.alpha)
        }
        // What is pressed on the Mac travels back as an order.
        for (order in arrayOf(0.55f to 0.66f, 0.81f to 0.92f)) {
            ride(time, order.first, order.second, toPhone = true)?.let {
                drawCircle(pens.accent, 4.4f, Offset(it.at.x, it.at.y - 9.5f), alpha = it.alpha)
            }
        }
    }
}
