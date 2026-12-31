package com.marvinjgarcia.bridge.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.R

@Composable
internal fun SettingsPage(state: UiState, macName: String, actions: Actions, back: () -> Unit, onAbout: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val name = stringResource(R.string.app_name)
    var confirming by rememberSaveable { mutableStateOf(false) }

    Page(stringResource(R.string.settings), back) {
        Label(stringResource(R.string.settings_mac), Modifier.arrive(2))
        Panel(Modifier.arrive(3)) {
            Item(
                macName,
                icon = R.drawable.ic_laptop,
                text = stringResource(if (state.bridge.connected) R.string.connected else R.string.searching),
                textColor = if (state.bridge.connected) scheme.primary else scheme.onSurfaceVariant,
            )
            Line()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { confirming = true }
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Badge(R.drawable.ic_unlink, tint = scheme.onErrorContainer, container = scheme.errorContainer)
                Text(stringResource(R.string.unpair), style = MaterialTheme.typography.titleMedium, color = scheme.error)
            }
        }

        // It is the same permission for the three, and Android gives it only when one of them is on.
        val allowed = state.codes.allowed || state.music.allowed || state.relay.allowed
        val needed = state.codes.wanted || state.music.wanted || state.relay.wanted
        Label(stringResource(R.string.settings_permissions), Modifier.arrive(4))
        Panel(Modifier.arrive(5)) {
            Item(
                stringResource(R.string.permission_notify),
                icon = R.drawable.ic_bell,
                text = stringResource(R.string.permission_notify_text),
            ) {
                if (state.canNotify) StateMark(stringResource(R.string.granted), good = true)
                else Pill(stringResource(R.string.allow), actions.allowNotifications)
            }
            Line()
            Item(
                stringResource(R.string.permission_read),
                icon = R.drawable.ic_shield,
                text = stringResource(R.string.permission_read_text),
            ) {
                when {
                    allowed -> StateMark(stringResource(R.string.granted), good = true)
                    needed -> Pill(stringResource(R.string.allow), actions.allowAccess)
                    else -> Text(stringResource(R.string.not_needed), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                }
            }
        }
        Unfold(needed && !allowed && state.fromFile) {
            Notice(
                stringResource(R.string.access_held_back),
                Tone.CALM,
                action = stringResource(R.string.app_info),
                onAction = actions.appInfo,
            )
        }

        Label(stringResource(R.string.settings_shortcuts), Modifier.arrive(6))
        Panel(Modifier.arrive(7)) {
            Item(
                stringResource(R.string.tile_title),
                icon = R.drawable.ic_tile,
                text = stringResource(if (state.tile == UiState.Tile.BY_HAND) R.string.clipboard_way_tile_by_hand else R.string.tile_text),
            ) { TileState(state.tile, actions.addTile) }
        }

        Column(Modifier.padding(top = 14.dp).arrive(8)) {
            Panel { Door(stringResource(R.string.about, name), onAbout, icon = R.drawable.ic_info) }
        }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.unpair_title, macName)) },
            text = { Text(stringResource(R.string.unpair_text)) },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton({
                    confirming = false
                    actions.unpair()
                }) { Text(stringResource(R.string.unpair), color = scheme.error) }
            },
            containerColor = bridgeColors.card,
        )
    }
}
