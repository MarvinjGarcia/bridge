package com.marvinjgarcia.bridge.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R

/** What appears and disappears inside a screen opens and closes its own room. */
@Composable
internal fun ColumnScope.Unfold(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible,
        enter = expandVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeIn(tween(Motion.CALM, delayMillis = 60)),
        exit = shrinkVertically(tween(Motion.CALM, easing = Motion.Emphasized)) + fadeOut(tween(Motion.QUICK)),
    ) { content() }
}

/** A small remark under a card. */
@Composable
internal fun Footnote(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier.padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(painterResource(icon), null, Modifier.padding(top = 1.dp).size(18.dp), tint = color)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
internal fun FilesPage(state: UiState, actions: Actions, back: () -> Unit) {
    val name = stringResource(R.string.app_name)
    Page(
        stringResource(R.string.feature_files),
        back,
        lead = stringResource(R.string.files_lead),
        above = { SceneCard(Feature.FILES, stringResource(R.string.way_both)) },
    ) {
        MainButton(stringResource(R.string.send_files), actions.sendFiles, Modifier.arrive(2), icon = R.drawable.ic_send)
        Unfold(state.transfers.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label(stringResource(R.string.home_transfers))
                Transfers(state.transfers, actions)
            }
        }
        Label(stringResource(R.string.files_where), Modifier.arrive(3))
        Panel(Modifier.arrive(4)) {
            Item(stringResource(R.string.files_on_mac), icon = R.drawable.ic_laptop, text = stringResource(R.string.files_on_mac_text))
            Line()
            Item(stringResource(R.string.files_on_phone), icon = R.drawable.ic_phone, text = stringResource(R.string.files_on_phone_text)) {
                Pill(stringResource(R.string.open), actions.openDownloads)
            }
        }
        Label(stringResource(R.string.files_other_ways), Modifier.arrive(5))
        Panel(Modifier.arrive(6)) {
            Item(stringResource(R.string.way_share_title), icon = R.drawable.ic_share, text = stringResource(R.string.way_share_text))
            Line()
            Item(
                stringResource(R.string.files_from_mac_title),
                icon = R.drawable.ic_download,
                text = stringResource(R.string.files_from_mac_text, name),
            )
        }
    }
}

@Composable
internal fun ClipboardPage(state: UiState, actions: Actions, back: () -> Unit) {
    val name = stringResource(R.string.app_name)
    Page(
        stringResource(R.string.feature_clipboard),
        back,
        lead = stringResource(R.string.clipboard_lead),
        above = { SceneCard(Feature.CLIPBOARD, stringResource(R.string.way_both)) },
    ) {
        Label(stringResource(R.string.clipboard_from_mac), Modifier.arrive(2))
        Panel(Modifier.arrive(3)) {
            Item(
                stringResource(R.string.clipboard_from_mac_title),
                icon = R.drawable.ic_laptop,
                text = stringResource(R.string.clipboard_from_mac_text, name),
            )
        }
        // Sharing goes first: it is where people look, and the only way that also serves an image
        // without copying it before.
        Label(stringResource(R.string.clipboard_to_mac), Modifier.arrive(4))
        Panel(Modifier.arrive(5)) {
            Item(
                stringResource(R.string.clipboard_way_share_title),
                icon = R.drawable.ic_share,
                text = stringResource(R.string.clipboard_way_share_text),
            )
            Line()
            Item(
                stringResource(R.string.clipboard_way_after_title),
                icon = R.drawable.ic_copy_to_mac,
                text = stringResource(R.string.clipboard_way_after_text),
            )
            Line()
            Item(
                stringResource(R.string.clipboard_way_select_title),
                icon = R.drawable.ic_more,
                text = stringResource(R.string.clipboard_way_select_text, name),
            )
        }
        Footnote(R.drawable.ic_info, stringResource(R.string.clipboard_why), Modifier.arrive(6))
        Label(stringResource(R.string.clipboard_shortcuts), Modifier.arrive(7))
        Panel(Modifier.arrive(8)) {
            Item(
                stringResource(R.string.clipboard_way_here_title),
                icon = R.drawable.ic_send,
                text = stringResource(R.string.clipboard_way_here_text),
            ) { Pill(stringResource(R.string.send), actions.sendCopied) }
            Line()
            Item(
                stringResource(R.string.clipboard_way_tile_title),
                icon = R.drawable.ic_tile,
                text = stringResource(
                    when (state.tile) {
                        UiState.Tile.BY_HAND -> R.string.clipboard_way_tile_by_hand
                        UiState.Tile.CAN_ADD -> R.string.clipboard_way_tile_text
                        // Android puts a new button after all the others, where it is easy to miss.
                        UiState.Tile.ADDED -> R.string.clipboard_way_tile_added
                    }
                ),
            ) { TileState(state.tile, actions.addTile) }
        }
        Label(stringResource(R.string.links_label), Modifier.arrive(9))
        Panel(Modifier.arrive(10)) {
            Item(
                stringResource(R.string.links_to_mac_title),
                icon = R.drawable.ic_laptop,
                text = stringResource(R.string.links_to_mac_text),
            )
            Line()
            Item(
                stringResource(R.string.links_to_phone_title),
                icon = R.drawable.ic_phone,
                text = stringResource(R.string.links_to_phone_text, name),
            )
        }
    }
}

/** The button of Quick Settings: it is there, or it can be added from here. */
@Composable
internal fun TileState(tile: UiState.Tile, onAdd: () -> Unit) {
    AnimatedContent(
        tile,
        transitionSpec = { fadeIn(tween(Motion.CALM, delayMillis = 90)) togetherWith fadeOut(tween(90)) },
        label = "tile",
    ) {
        when (it) {
            UiState.Tile.CAN_ADD -> Pill(stringResource(R.string.add), onAdd)
            UiState.Tile.ADDED -> StateMark(stringResource(R.string.added), good = true)
            UiState.Tile.BY_HAND -> Unit
        }
    }
}

@Composable
internal fun CodesPage(state: UiState, actions: Actions, back: () -> Unit) {
    val codes = state.codes
    Page(
        stringResource(R.string.feature_codes),
        back,
        lead = stringResource(R.string.codes_lead),
        above = { SceneCard(Feature.CODES, stringResource(R.string.way_to_mac)) },
    ) {
        Panel(Modifier.arrive(2)) {
            SwitchItem(stringResource(R.string.codes_switch), codes.wanted, actions.setCodes, enabled = !codes.linking)
            Unfold(codes.linking) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().height(4.dp),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                    )
                    Text(
                        stringResource(R.string.codes_linking),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        var problem by remember { mutableStateOf(codes.problem) }
        codes.problem?.let { problem = it }
        Unfold(codes.problem != null) {
            problem?.let { Notice(stringResource(it), Tone.ERROR) }
        }
        Unfold(codes.wanted && !codes.allowed) {
            Notice(
                stringResource(R.string.codes_not_allowed),
                Tone.WARNING,
                action = stringResource(R.string.allow),
                onAction = actions.allowAccess,
            )
        }
        Label(stringResource(R.string.how_it_looks), Modifier.arrive(3))
        CodeExample(Modifier.arrive(4))
        Footnote(R.drawable.ic_shield, stringResource(R.string.codes_private), Modifier.arrive(5))
    }
}

/** A message with a code, and what the Mac shows of it. Worth more than a paragraph. */
@Composable
private fun CodeExample(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val code = stringResource(R.string.codes_example_code)
    Panel(modifier.clearAndSetSemantics {}) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Badge(R.drawable.ic_bell, tint = scheme.onSurfaceVariant, container = scheme.surfaceContainer)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.codes_example_from), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(
                    buildAnnotatedString {
                        append(stringResource(R.string.codes_example_message))
                        append(' ')
                        withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.Bold)) { append(code) }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        // The arch, which here says that only that piece crosses.
        Box(Modifier.padding(start = 26.dp, top = 6.dp, bottom = 6.dp)) {
            Icon(painterResource(R.drawable.ic_down), null, Modifier.size(20.dp), tint = scheme.outline)
        }
        Row(
            Modifier
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                .fillMaxWidth()
                .background(scheme.surfaceContainer, RoundedCornerShape(16.dp))
                .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Badge(R.drawable.ic_laptop)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.files_on_mac), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                Text(stringResource(R.string.codes_example_shown, code), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.codes_example_copy),
                Modifier.background(scheme.primary, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onPrimary,
            )
        }
    }
}

@Composable
internal fun MusicPage(state: UiState, actions: Actions, back: () -> Unit) {
    val music = state.music
    Page(
        stringResource(R.string.feature_music),
        back,
        lead = stringResource(R.string.music_text),
        above = { SceneCard(Feature.MUSIC, stringResource(R.string.way_music)) },
    ) {
        Panel(Modifier.arrive(2)) {
            SwitchItem(stringResource(R.string.music_switch), music.wanted, actions.setMusic)
        }
        Unfold(music.wanted && !music.allowed) {
            Notice(
                stringResource(R.string.music_not_allowed),
                Tone.WARNING,
                action = stringResource(R.string.allow),
                onAction = actions.allowAccess,
            )
        }
        Unfold(music.wanted && music.allowed) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label(stringResource(R.string.music_now))
                Panel { NowPlaying(state) }
            }
        }
        Unfold(!(music.wanted && music.allowed)) {
            Column(Modifier.arrive(3), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label(stringResource(R.string.how_it_looks))
                MusicExample()
            }
        }
        Footnote(R.drawable.ic_shield, stringResource(R.string.music_private), Modifier.arrive(4))
    }
}

/** A song as the Mac shows it, with its three keys. Drawn, so that nobody has to imagine it. */
@Composable
private fun MusicExample(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Panel(modifier.clearAndSetSemantics {}) {
        Column(
            Modifier
                .padding(10.dp)
                .fillMaxWidth()
                .background(scheme.surfaceContainer, RoundedCornerShape(16.dp))
                .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(48.dp).background(scheme.primaryContainer, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Equalizer(true, color = scheme.onPrimaryContainer)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.files_on_mac), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Text(stringResource(R.string.music_example_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.music_example_artist), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_previous), null, Modifier.size(24.dp), tint = scheme.onSurface)
                Box(Modifier.size(44.dp).background(scheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_pause), null, Modifier.size(22.dp), tint = scheme.onPrimary)
                }
                Icon(painterResource(R.drawable.ic_next), null, Modifier.size(24.dp), tint = scheme.onSurface)
            }
        }
    }
}

/** The same thing the Mac has in its menu at this moment. */
@Composable
private fun NowPlaying(state: UiState) {
    val scheme = MaterialTheme.colorScheme
    val playing = state.playing?.takeIf { state.bridge.connected && it.playing != null }
    AnimatedContent(
        // A new song comes in from below. Pausing only changes the bars and the word.
        playing?.let { it.title to it.artist },
        transitionSpec = {
            (fadeIn(tween(Motion.CALM, delayMillis = 80)) + slideInVertically(tween(Motion.CALM, easing = Motion.Arrive)) { it / 3 }) togetherWith
                (fadeOut(tween(100)) + slideOutVertically(tween(Motion.QUICK)) { -it / 3 })
        },
        label = "song",
    ) { song ->
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(48.dp).background(if (song == null) scheme.surfaceContainer else scheme.primaryContainer, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (song == null) {
                    Icon(
                        painterResource(if (state.bridge.connected) R.drawable.ic_music else R.drawable.ic_unlink),
                        null,
                        Modifier.size(24.dp),
                        tint = scheme.onSurfaceVariant,
                    )
                } else {
                    Equalizer(playing?.playing == true, color = scheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (song == null) {
                    Text(
                        stringResource(if (state.bridge.connected) R.string.music_nothing else R.string.music_no_mac),
                        style = MaterialTheme.typography.titleMedium,
                        color = scheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        song.first ?: stringResource(R.string.music_untitled),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val status = stringResource(if (playing?.playing == true) R.string.music_playing else R.string.music_paused)
                    Text(
                        listOfNotNull(song.second, status).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
