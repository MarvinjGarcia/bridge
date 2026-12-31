package com.marvinjgarcia.bridge.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.BridgeState
import com.marvinjgarcia.bridge.R

/** The first screen: there is no Mac yet, and this is how to get one. */
@Composable
internal fun Pairing(
    state: BridgeState,
    onScan: () -> Unit,
    entrance: Entrance,
    landing: Landing,
    opening: Boolean,
    onAbout: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val name = stringResource(R.string.app_name)
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .widthIn(max = Widest)
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = Edge, end = Edge, top = 6.dp, bottom = 16.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp).arrive(0, entrance), verticalAlignment = Alignment.CenterVertically) {
                Logo(Modifier.padding(start = 2.dp).height(38.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onAbout) {
                    Icon(painterResource(R.drawable.ic_info), stringResource(R.string.about, name))
                }
            }
            HeroCard(Modifier.padding(top = 12.dp).arrive(1, entrance, rise = 0.dp), bottom = 44.dp) {
                LivingBridge(
                    connected = false,
                    eager = state.pairing,
                    traffic = null,
                    stream = null,
                    welcome = false,
                    ink = bridgeColors.heroInk,
                    accent = bridgeColors.heroAccent,
                    ground = bridgeColors.hero,
                    modifier = Modifier.width(HeroSymbol).landingFor(landing, opening),
                    resting = opening,
                )
            }
            Text(
                stringResource(R.string.pair_title),
                Modifier.padding(top = 30.dp, bottom = 6.dp).arrive(2, entrance).semantics { heading() },
                style = MaterialTheme.typography.displaySmall,
            )
            Step(1, stringResource(R.string.pair_step1_title, name), stringResource(R.string.pair_step1_text), Modifier.arrive(3, entrance))
            Step(2, stringResource(R.string.pair_step2_title), stringResource(R.string.pair_step2_text), Modifier.arrive(4, entrance))

            // While it leaves, the notice still says what it said.
            var problem by remember { mutableStateOf(state.problem) }
            state.problem?.let { problem = it }
            AnimatedVisibility(
                state.problem != null && !state.pairing,
                enter = expandVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeIn(),
                exit = shrinkVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeOut(),
            ) {
                problem?.let { Notice(stringResource(it.text), Tone.ERROR, Modifier.padding(top = 18.dp)) }
            }
        }

        Column(
            Modifier.widthIn(max = Widest).padding(start = Edge, end = Edge, top = 8.dp, bottom = 18.dp).arrive(5, entrance),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MainButton(
                stringResource(if (state.pairing) R.string.pairing else R.string.scan),
                onScan,
                icon = R.drawable.ic_qr,
                busy = state.pairing,
            )
            Row(
                Modifier.padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_lock), null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                Text(stringResource(R.string.pair_footnote), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, text: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(32.dp).background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Text(number.toString(), style = MaterialTheme.typography.titleSmall, color = scheme.onPrimaryContainer)
        }
        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
}

private val BridgeState.Problem.text: Int
    get() = when (this) {
        BridgeState.Problem.NOT_A_CODE -> R.string.error_not_a_code
        BridgeState.Problem.NEWER_VERSION -> R.string.error_newer_version
        BridgeState.Problem.EXPIRED -> R.string.error_expired
        BridgeState.Problem.UNREACHABLE -> R.string.error_unreachable
        BridgeState.Problem.FORGOTTEN -> R.string.error_forgotten
    }
