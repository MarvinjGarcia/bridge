package com.marvinjgarcia.bridge.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.marvinjgarcia.bridge.PhoneApp
import com.marvinjgarcia.bridge.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun NotificationsPage(state: UiState, actions: Actions, back: () -> Unit, chooseApps: () -> Unit) {
    val relay = state.relay
    val scheme = MaterialTheme.colorScheme
    Page(
        stringResource(R.string.feature_notifications),
        back,
        lead = stringResource(R.string.relay_lead),
        above = { SceneCard(Feature.NOTIFICATIONS, stringResource(R.string.way_relay)) },
    ) {
        Panel(Modifier.arrive(2)) {
            SwitchItem(stringResource(R.string.relay_switch), relay.wanted, actions.setRelay)
        }
        Unfold(relay.wanted && !relay.allowed) {
            Notice(
                stringResource(R.string.codes_not_allowed),
                Tone.WARNING,
                action = stringResource(R.string.allow),
                onAction = actions.allowAccess,
            )
        }
        Label(stringResource(R.string.relay_apps), Modifier.arrive(3))
        Panel(Modifier.arrive(4)) {
            val chosen = relay.apps.size
            Door(
                stringResource(R.string.relay_choose),
                chooseApps,
                icon = R.drawable.ic_tile,
                text = if (chosen == 0) stringResource(R.string.relay_none_chosen)
                else pluralStringResource(R.plurals.relay_chosen, chosen, chosen),
                // Turned on and with nothing chosen it does nothing, and that has to be seen.
                textColor = if (chosen == 0 && relay.wanted) scheme.error else scheme.onSurfaceVariant,
            )
        }
        Label(stringResource(R.string.how_it_looks), Modifier.arrive(5))
        NotificationExample(Modifier.arrive(6))
        Footnote(R.drawable.ic_shield, stringResource(R.string.relay_private), Modifier.arrive(7))
        Footnote(R.drawable.ic_bell, stringResource(R.string.relay_silent), Modifier.arrive(8))
        Footnote(R.drawable.ic_lock, stringResource(R.string.relay_locked), Modifier.arrive(9))
    }
}

/** A message on the phone, and the same message as the Mac shows it, with its way to answer. */
@Composable
private fun NotificationExample(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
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
                    stringResource(R.string.relay_example_message, stringResource(R.string.relay_example_who), stringResource(R.string.relay_example_text)),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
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
                Text(stringResource(R.string.relay_example_who), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.relay_example_text), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            Text(
                stringResource(R.string.relay_example_reply),
                Modifier.border(1.dp, scheme.outline, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurface,
            )
        }
    }
}

/**
 * The apps of the phone, each with its switch. They can be many, so only the rows on the screen
 * are built, and each one draws its piece of the card they make together.
 */
@Composable
internal fun AppsPage(state: UiState, actions: Actions, back: () -> Unit) {
    val chosen = state.relay.apps
    // In the order of when the page opened: a row that moves away when it is touched is hard to follow.
    val first = remember { chosen }
    val apps by produceState<List<PhoneApp>?>(null) {
        value = withContext(Dispatchers.Default) {
            val all = actions.installedApps()
            all.filter { it.id in first } + all.filterNot { it.id in first }
        }
    }
    val list = rememberLazyListState()
    val titleGone by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }
    val moved by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > 0 } }
    val title = stringResource(R.string.relay_apps)
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    ) {
        PageBar(title, titleGone, moved, back)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val below = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            LazyColumn(
                Modifier.widthIn(max = Widest).fillMaxSize(),
                state = list,
                contentPadding = PaddingValues(start = Edge, end = Edge, top = 4.dp, bottom = 36.dp + below),
            ) {
                item(key = "title", contentType = "title") {
                    Column(Modifier.arrive(0).padding(bottom = 24.dp)) {
                        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
                        Text(
                            stringResource(R.string.relay_apps_lead),
                            Modifier.padding(top = 10.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val all = apps
                if (all == null) {
                    item(key = "loading", contentType = "loading") {
                        Text(
                            stringResource(R.string.relay_apps_loading),
                            Modifier.padding(start = 6.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    itemsIndexed(all, key = { _, app -> app.id }, contentType = { _, _ -> "app" }) { index, app ->
                        AppRow(
                            app,
                            checked = app.id in chosen,
                            first = index == 0,
                            last = index == all.lastIndex,
                            picture = actions.appPicture,
                            modifier = Modifier.animateItem(fadeInSpec = tween(Motion.CALM), placementSpec = null, fadeOutSpec = null),
                        ) { actions.chooseApp(app.id, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(
    app: PhoneApp,
    checked: Boolean,
    first: Boolean,
    last: Boolean,
    picture: (String) -> Bitmap?,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    val colors = bridgeColors
    val haptics = LocalHapticFeedback.current
    val corner = 24.dp
    val shape = RoundedCornerShape(
        topStart = if (first) corner else 0.dp, topEnd = if (first) corner else 0.dp,
        bottomStart = if (last) corner else 0.dp, bottomEnd = if (last) corner else 0.dp,
    )
    val icon by produceState<ImageBitmap?>(null, app.id) {
        value = withContext(Dispatchers.IO) { picture(app.id)?.asImageBitmap() }
    }
    Column(modifier.fillMaxWidth().clip(shape).background(colors.card).cardEdge(first, last, corner, colors.cardLine)) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(checked, role = Role.Switch) {
                    haptics.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onChange(it)
                }
                .heightIn(min = 66.dp)
                .padding(start = 16.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(40.dp)) {
                icon?.let { Image(it, null, Modifier.fillMaxSize()) }
            }
            Text(
                app.name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Switch(
                checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    { Icon(painterResource(R.drawable.ic_check), null, Modifier.size(SwitchDefaults.IconSize)) }
                } else null,
            )
        }
        if (!last) Line()
    }
}

/**
 * The edge of a card, for a row that is only a piece of it. The whole outline is drawn, longer
 * than the row where the card goes on, and the row shows the part that falls inside it.
 */
private fun Modifier.cardEdge(first: Boolean, last: Boolean, corner: Dp, color: Color) = drawWithContent {
    drawContent()
    val line = 1.dp.toPx()
    val radius = corner.toPx()
    val top = if (first) line / 2 else -radius
    val bottom = if (last) size.height - line / 2 else size.height + radius
    drawRoundRect(
        color,
        topLeft = Offset(line / 2, top),
        size = Size(size.width - line, bottom - top),
        cornerRadius = CornerRadius(radius - line / 2),
        style = Stroke(line),
    )
}
