package com.marvinjgarcia.bridge

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun BridgeScreen(
    state: BridgeState,
    ringing: Boolean,
    transfers: List<Transfer>,
    codes: CodesState,
    music: MusicState,
    canNotify: Boolean,
    onScan: () -> Unit,
    onUnpair: () -> Unit,
    onSend: () -> Unit,
    onSendCopied: () -> Unit,
    /** Null when there is nothing to add. */
    onAddTile: (() -> Unit)?,
    onCodes: (Boolean) -> Unit,
    onMusic: (Boolean) -> Unit,
    /** Opens the question of Android about reading notifications. */
    onAllowAccess: () -> Unit,
    onCancel: (Transfer) -> Unit,
    onDismiss: (Transfer) -> Unit,
    onOpen: (Transfer) -> Unit,
    onStopRinging: () -> Unit,
    onAllowNotifications: () -> Unit,
) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            if (ringing) {
                Ringing(onStopRinging)
            } else {
                Column(
                    Modifier
                        .widthIn(max = 480.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                    val mac = state.mac
                    if (mac == null) NotPaired(state, onScan)
                    else Paired(mac, state.connected, canNotify, onUnpair, onAllowNotifications) {
                        Button(onSend, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Text(stringResource(R.string.send_files))
                        }
                        FilledTonalButton(onSendCopied, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                            Text(stringResource(R.string.send_copied))
                        }
                        transfers.forEach { TransferCard(it, onCancel, onDismiss, onOpen) }
                        MusicCard(music, onMusic, onAllowAccess)
                        CodesCard(codes, onCodes, onAllowAccess)
                        onAddTile?.let { TileCard(it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.NotPaired(state: BridgeState, onScan: () -> Unit) {
    Spacer(Modifier.height(24.dp))
    Text(stringResource(R.string.not_paired_title), style = MaterialTheme.typography.headlineMedium)
    Text(
        stringResource(R.string.not_paired_text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    state.problem?.let {
        Text(stringResource(it.text), color = MaterialTheme.colorScheme.error)
    }
    if (state.pairing) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(24.dp))
            Text(stringResource(R.string.pairing))
        }
    } else {
        Button(onScan, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.scan)) }
    }
}

@Composable
private fun ColumnScope.Paired(
    mac: PairedMac,
    connected: Boolean,
    canNotify: Boolean,
    onUnpair: () -> Unit,
    onAllowNotifications: () -> Unit,
    files: @Composable () -> Unit,
) {
    var confirming by rememberSaveable { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(mac.name, style = MaterialTheme.typography.headlineSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val color = with(MaterialTheme.colorScheme) { if (connected) primary else outline }
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Text(stringResource(if (connected) R.string.connected else R.string.searching))
            }
            Text(
                stringResource(if (connected) R.string.shares else R.string.searching_help),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    files()
    if (!canNotify) {
        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer),
        ) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
                Text(stringResource(R.string.notifications_off))
                TextButton(onAllowNotifications, Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.notifications_allow))
                }
            }
        }
    }
    TextButton({ confirming = true }, Modifier.align(Alignment.CenterHorizontally)) {
        Text(stringResource(R.string.unpair))
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.unpair_title, mac.name)) },
            text = { Text(stringResource(R.string.unpair_text)) },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                TextButton({
                    confirming = false
                    onUnpair()
                }) { Text(stringResource(R.string.unpair), color = MaterialTheme.colorScheme.error) }
            },
        )
    }
}

@Composable
private fun CodesCard(codes: CodesState, onChange: (Boolean) -> Unit, onAllow: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(R.string.codes_title, codes.wanted, enabled = !codes.linking, onChange)
            Text(stringResource(R.string.codes_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (codes.linking) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.codes_linking))
            }
            codes.problem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            if (codes.wanted && !codes.allowed) {
                Text(stringResource(R.string.codes_not_allowed), color = MaterialTheme.colorScheme.error)
                TextButton(onAllow, Modifier.align(Alignment.End)) { Text(stringResource(R.string.allow)) }
            }
        }
    }
}

@Composable
private fun MusicCard(music: MusicState, onChange: (Boolean) -> Unit, onAllow: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(R.string.music_title, music.wanted, enabled = true, onChange)
            Text(stringResource(R.string.music_text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (music.wanted && !music.allowed) {
                Text(stringResource(R.string.music_not_allowed), color = MaterialTheme.colorScheme.error)
                TextButton(onAllow, Modifier.align(Alignment.End)) { Text(stringResource(R.string.allow)) }
            }
        }
    }
}

/** The whole row is the switch, which is easier to hit than the switch alone. */
@Composable
private fun SwitchRow(@StringRes title: Int, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled, Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun TileCard(onAdd: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
            Text(stringResource(R.string.tile_help), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onAdd, Modifier.align(Alignment.End)) { Text(stringResource(R.string.tile_add)) }
        }
    }
}

@Composable
private fun TransferCard(
    transfer: Transfer,
    onCancel: (Transfer) -> Unit,
    onDismiss: (Transfer) -> Unit,
    onOpen: (Transfer) -> Unit,
) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                transfer.title(context),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            if (transfer.active) {
                val progress = transfer.progress.takeIf { transfer.state == Transfer.State.MOVING }
                if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else LinearProgressIndicator({ progress }, Modifier.fillMaxWidth())
            }
            Text(
                transfer.status(context),
                color = with(MaterialTheme.colorScheme) { if (transfer.failed) error else onSurfaceVariant },
            )
            Row(Modifier.align(Alignment.End)) {
                if (transfer.active) {
                    TextButton({ onCancel(transfer) }) { Text(stringResource(R.string.cancel)) }
                } else {
                    TextButton({ onDismiss(transfer) }) { Text(stringResource(R.string.dismiss)) }
                    if (transfer.saved.isNotEmpty()) {
                        TextButton({ onOpen(transfer) }) { Text(stringResource(R.string.open)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Ringing(onStop: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.ringing_title), style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.ringing_text),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(48.dp))
        Button(
            onStop,
            Modifier.size(180.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.stop), style = MaterialTheme.typography.headlineSmall) }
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
