package com.marvinjgarcia.bridge.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** The same curves everywhere, so the whole app moves in one way. */
internal object Motion {
    /** Starts with decision and lands softly. For what moves across the screen. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** For what arrives. */
    val Arrive = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** For what leaves. */
    val Leave = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    const val QUICK = 180
    const val CALM = 360
    const val SLOW = 560
}

/** False when the user asked Android to remove the animations. Then nothing moves by itself. */
internal val LocalMoves = compositionLocalOf { true }

@Composable
internal fun rememberMoves(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}

/** What is pressed gives way a little, like a real key. */
@Composable
internal fun Modifier.pressScale(source: InteractionSource, pressedScale: Float = 0.97f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = 0.55f, stiffness = 600f),
        label = "press",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Remembers whether the pieces of a screen already made their entrance, so they make it only once. */
@Stable
internal class Entrance {
    var played by mutableStateOf(false)

    /** While the opening is on the screen, the pieces wait behind it. */
    var held by mutableStateOf(false)
}

/**
 * The pieces of a screen arrive one after the other, from a little below. [order] says which one
 * this is.
 */
@Composable
internal fun Modifier.arrive(order: Int, entrance: Entrance? = null, rise: Dp = 18.dp): Modifier {
    val still = !LocalMoves.current || entrance?.played == true
    val progress = remember { Animatable(if (still) 1f else 0f) }
    val held = entrance?.held == true
    LaunchedEffect(held) {
        if (!held && progress.value < 1f) {
            delay(40L + order * 55L)
            progress.animateTo(1f, tween(Motion.SLOW, easing = Motion.Arrive))
        }
    }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * rise.toPx()
    }
}
