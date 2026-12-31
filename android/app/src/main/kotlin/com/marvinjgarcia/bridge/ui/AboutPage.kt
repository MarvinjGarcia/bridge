package com.marvinjgarcia.bridge.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R
import com.marvinjgarcia.bridge.Traffic
import kotlinx.coroutines.flow.MutableSharedFlow

/** Who made the app, what it does with the data and what it is made with. */
@Composable
internal fun AboutPage(state: UiState, back: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val name = stringResource(R.string.app_name)
    val scroll = rememberScrollState()
    var headEnd by remember { mutableIntStateOf(Int.MAX_VALUE) }
    val headGone by remember { derivedStateOf { scroll.value > headEnd } }
    val moved by remember { derivedStateOf { scroll.value > 0 } }
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PageBar(stringResource(R.string.about, name), headGone, moved, back)
        Column(
            Modifier
                .widthIn(max = Widest)
                .fillMaxSize()
                .verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(start = Edge, end = Edge, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp)
                    .onGloballyPositioned { headEnd = it.positionInParent().y.toInt() + it.size.height * 2 / 3 },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AppIcon()
                Spacer(Modifier.height(22.dp))
                Wordmark(
                    Modifier.arrive(1).height(34.dp).semantics {
                        contentDescription = name
                        heading()
                    }
                )
                Text(
                    stringResource(R.string.about_tagline),
                    Modifier.padding(top = 6.dp).arrive(2),
                    style = MaterialTheme.typography.bodyLarge,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    stringResource(R.string.about_version, state.versionName, state.versionCode),
                    Modifier
                        .padding(top = 16.dp)
                        .arrive(3)
                        .background(scheme.secondaryContainer, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.onSecondaryContainer,
                )
            }

            Label(stringResource(R.string.about_data), Modifier.arrive(4))
            Panel(Modifier.arrive(5)) {
                Fact(R.drawable.ic_wifi, stringResource(R.string.about_data_local))
                Line(54.dp)
                Fact(R.drawable.ic_no_cloud, stringResource(R.string.about_data_account))
                Line(54.dp)
                Fact(R.drawable.ic_code, stringResource(R.string.about_data_codes))
                Line(54.dp)
                Fact(R.drawable.ic_music, stringResource(R.string.about_data_music))
            }

            Label(stringResource(R.string.about_made), Modifier.arrive(6))
            Panel(Modifier.arrive(7)) {
                val apache = stringResource(R.string.about_license_apache)
                Made("Kotlin · Jetpack Compose", apache)
                Line(16.dp)
                Made("kotlinx.coroutines · kotlinx.serialization", apache)
                Line(16.dp)
                Made("ZXing · ZXing Android Embedded", apache)
                Line(16.dp)
                Fact(R.drawable.ic_brackets, stringResource(R.string.about_open, name))
            }

            Signature(Modifier.arrive(8))
        }
    }
}

/**
 * The icon of the app, with its bridge closing as the screen opens. Touching it sends something
 * across, for whoever is curious enough to touch it.
 */
@Composable
private fun AppIcon() {
    val moves = LocalMoves.current
    val haptics = LocalHapticFeedback.current
    val source = remember { MutableInteractionSource() }
    val taps = remember { MutableSharedFlow<Traffic>(extraBufferCapacity = 8) }
    val count = remember { intArrayOf(0) }
    val landing = remember { Animatable(if (moves) 0.7f else 1f) }
    LaunchedEffect(Unit) { landing.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 220f)) }
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            taps.tryEmit(if (count[0]++ % 2 == 0) Traffic.TO_MAC else Traffic.TO_PHONE)
        },
        modifier = Modifier
            .graphicsLayer {
                scaleX = landing.value
                scaleY = landing.value
            }
            .pressScale(source, 0.94f)
            .size(116.dp),
        shape = RoundedCornerShape(34.dp),
        color = Brand.Mist,
        // By day the icon is the color of the page, so a line says where it ends.
        border = if (bridgeColors.dark) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        interactionSource = source,
    ) {
        Box(contentAlignment = Alignment.Center) {
            LivingBridge(
                connected = true,
                eager = false,
                traffic = taps,
                stream = null,
                welcome = true,
                ink = Brand.Graphite,
                accent = Brand.Forest,
                ground = Brand.Mist,
                modifier = Modifier.width(72.dp),
            )
        }
    }
}

@Composable
private fun Fact(@DrawableRes icon: Int, text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(icon), null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun Made(what: String, license: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(what, style = MaterialTheme.typography.titleSmall)
        Text(license, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The signature of the author, as his manual asks: its own ink on light and white on dark, never
 * recolored, with air around, and no smaller than this.
 */
@Composable
private fun Signature(modifier: Modifier = Modifier) {
    val who = stringResource(R.string.about_signature)
    Column(
        modifier.fillMaxWidth().padding(top = 36.dp, bottom = 8.dp).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.about_developed_by),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Image(painterResource(R.drawable.marvs_signature), who, Modifier.width(200.dp))
    }
}
