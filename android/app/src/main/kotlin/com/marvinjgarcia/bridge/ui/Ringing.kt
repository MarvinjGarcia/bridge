package com.marvinjgarcia.bridge.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R

/**
 * The Mac is looking for the phone. The whole screen says so, in the green of the brand by day
 * and in black at night, and the button to stop it is as big as a hand in a hurry needs.
 */
@Composable
internal fun Ringing(onStop: () -> Unit) {
    val moves = LocalMoves.current
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val forever = rememberInfiniteTransition(label = "ringing")
    val wave = if (moves) {
        forever.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "wave")
    } else null
    val swing = if (moves) {
        forever.animateFloat(
            0f, 0f,
            infiniteRepeatable(
                keyframes {
                    durationMillis = 1500
                    0f at 0
                    -14f at 90
                    13f at 240
                    -10f at 390
                    8f at 540
                    -4f at 690
                    0f at 840
                    0f at 1500
                },
                RepeatMode.Restart,
            ),
            label = "swing",
        )
    } else null

    Surface(Modifier.fillMaxSize(), color = bridgeColors.alarm, contentColor = Brand.Mist) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.9f))
            Icon(
                painterResource(R.drawable.ic_phone),
                null,
                Modifier.size(48.dp).graphicsLayer { rotationZ = swing?.value ?: 0f },
                tint = Brand.Sage,
            )
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.ringing_title), style = MaterialTheme.typography.displayMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.ringing_text),
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFC6D5C9),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(184.dp)
                    .drawBehind {
                        // The sound, drawn: rings that leave the button and fade on the way.
                        val start = size.minDimension / 2
                        val reach = 210.dp.toPx()
                        for (ring in 0 until 4) {
                            val phase = ((wave?.value ?: 0.3f) + ring / 4f) % 1f
                            drawCircle(
                                Brand.Sage,
                                radius = start + phase * reach,
                                alpha = (1f - phase) * (1f - phase) * 0.55f,
                                style = Stroke(2.dp.toPx()),
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        onStop()
                    },
                    modifier = Modifier.fillMaxSize().pressScale(source, 0.94f),
                    shape = CircleShape,
                    color = Brand.Mist,
                    contentColor = Brand.Graphite,
                    interactionSource = source,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.stop), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.weight(1.1f))
        }
    }
}
