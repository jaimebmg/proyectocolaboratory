@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.codes.ProfileSync
import app.irremote.core.model.Device
import app.irremote.core.model.DeviceType
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import app.irremote.universal.R
import app.irremote.universal.ui.MainViewModel

/** What is drawn on the remote, top to bottom. */
private sealed interface Section {
    /** A row of keys. [dynamic] rows only show the keys the device actually has (plus Power). */
    class Keys(val keys: List<StdKey>, val dynamic: Boolean = false) : Section

    object DPad : Section

    /**
     * A titled group (Smart TV / apps, extras). Outside edit mode only keys the device has are shown and
     * the whole group is hidden when it has none; in edit mode every key is shown so it can be assigned.
     */
    class Group(val titleRes: Int, val keys: List<StdKey>) : Section
}

private class KeyCtx(
    val device: Device,
    val editMode: Boolean,
    val haptics: Boolean,
    val onDown: (StdKey) -> Unit,
    val onUp: () -> Unit,
)

private val powerRow = Section.Keys(listOf(StdKey.POWER_ON, StdKey.POWER, StdKey.POWER_OFF), dynamic = true)

private fun sectionsFor(type: DeviceType): List<Section> = when (type) {
    DeviceType.AC -> listOf(
        powerRow,
        Section.Keys(listOf(StdKey.TEMP_UP, StdKey.TEMP_DOWN)),
        Section.Keys(listOf(StdKey.MODE, StdKey.FAN_SPEED, StdKey.SWING, StdKey.TIMER)),
    )
    DeviceType.FAN -> listOf(
        powerRow,
        Section.Keys(listOf(StdKey.FAN_SPEED, StdKey.SWING, StdKey.TIMER, StdKey.MODE)),
    )
    else -> listOf(
        powerRow,
        Section.Keys(listOf(StdKey.VOL_UP, StdKey.MUTE, StdKey.CH_UP)),
        Section.Keys(listOf(StdKey.VOL_DOWN, StdKey.INPUT, StdKey.CH_DOWN)),
        Section.DPad,
        Section.Keys(listOf(StdKey.BACK, StdKey.HOME, StdKey.MENU)),
        Section.Keys(listOf(StdKey.EXIT, StdKey.INFO, StdKey.GUIDE)),
        Section.Group(
            R.string.section_smart,
            listOf(
                StdKey.NETFLIX, StdKey.PRIME_VIDEO, StdKey.YOUTUBE, StdKey.DISNEY_PLUS,
                StdKey.SETTINGS, StdKey.Q_MENU, StdKey.APPS,
            ),
        ),
        Section.Keys(listOf(StdKey.NUM_1, StdKey.NUM_2, StdKey.NUM_3)),
        Section.Keys(listOf(StdKey.NUM_4, StdKey.NUM_5, StdKey.NUM_6)),
        Section.Keys(listOf(StdKey.NUM_7, StdKey.NUM_8, StdKey.NUM_9)),
        Section.Keys(listOf(StdKey.NUM_0)),
        Section.Keys(listOf(StdKey.REWIND, StdKey.PLAY, StdKey.PAUSE, StdKey.FORWARD)),
        Section.Keys(listOf(StdKey.PREV, StdKey.STOP, StdKey.NEXT, StdKey.RECORD)),
        Section.Keys(listOf(StdKey.RED, StdKey.GREEN, StdKey.YELLOW, StdKey.BLUE)),
        Section.Group(
            R.string.section_extras,
            listOf(
                StdKey.CH_LIST, StdKey.FAVORITES, StdKey.SUBTITLE, StdKey.TEXT, StdKey.ASPECT, StdKey.SLEEP,
            ),
        ),
    )
}

private fun arrowFor(key: StdKey): String? = when (key) {
    StdKey.UP -> "▲"
    StdKey.DOWN -> "▼"
    StdKey.LEFT -> "◀"
    StdKey.RIGHT -> "▶"
    else -> null
}

@Composable
fun RemoteScreen(
    vm: MainViewModel,
    deviceId: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenEditor: (buttonId: String, keyId: String) -> Unit,
    onNewMacro: () -> Unit,
    onOpenExplorer: () -> Unit,
    onOpenCodes: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val recording by vm.recordingCount.collectAsStateWithLifecycle()
    val running by vm.runningMacroId.collectAsStateWithLifecycle()
    val device = data.devices.firstOrNull { it.id == deviceId }

    DisposableEffect(Unit) {
        onDispose { vm.pressEnd() }
    }
    // A release event can be lost when the app leaves the foreground while a key is held.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.pressEnd() }

    if (device == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var editMode by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var macrosOpen by remember { mutableStateOf(false) }

    val ctx = KeyCtx(
        device = device,
        editMode = editMode,
        haptics = data.settings.haptics,
        onDown = { key ->
            val button = device.buttonForKey(key)
            if (editMode) {
                onOpenEditor(button?.id ?: "new", key.id)
            } else if (button != null) {
                vm.pressStart(device, button)
            }
        },
        onUp = { vm.pressEnd() },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(device.name) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = { macrosOpen = true }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.remote_macros))
                    }
                    IconButton(onClick = { vm.toggleDeviceFavorite(device.id) }) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = stringResource(R.string.favorite),
                            tint = if (device.favorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                        )
                    }
                    IconButton(onClick = { editMode = !editMode }) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.edit_mode),
                            tint = if (editMode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rename)) },
                            onClick = { menuOpen = false; renameOpen = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.add_custom_button)) },
                            onClick = { menuOpen = false; onOpenEditor("new", "none") },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.remote_macro_record)) },
                            onClick = { menuOpen = false; vm.startRecording() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.remote_sync_menu)) },
                            onClick = { menuOpen = false; vm.syncDeviceWithProfile(device.id) },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.explorer_menu)) },
                            onClick = { menuOpen = false; onOpenExplorer() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.codes_menu)) },
                            onClick = { menuOpen = false; onOpenCodes() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete_device)) },
                            onClick = { menuOpen = false; deleteOpen = true },
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            if (!vm.hasEmitter) {
                InfoCard(stringResource(R.string.no_ir_banner), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            }
            if (device.type == DeviceType.AC) {
                InfoCard(stringResource(R.string.ac_experimental), MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
            }
            val recCount = recording
            if (recCount != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.remote_recording_banner, recCount),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Row {
                            TextButton(onClick = {
                                if (vm.finishRecording()) onNewMacro()
                            }) { Text(stringResource(R.string.remote_recording_finish)) }
                            TextButton(onClick = { vm.cancelRecording() }) {
                                Text(stringResource(R.string.remote_recording_cancel))
                            }
                        }
                    }
                }
            }
            val missing = ProfileSync.missingKeys(device)
            if (missing.isNotEmpty() && !editMode) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = stringResource(R.string.remote_sync_banner, missing.size),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        TextButton(onClick = { vm.syncDeviceWithProfile(device.id) }) {
                            Text(stringResource(R.string.remote_sync_action))
                        }
                    }
                }
            }
            if (!editMode && device.buttons.any { b -> b.key?.let { k -> ProfileSync.isUnverified(device, k) } == true }) {
                InfoCard(stringResource(R.string.remote_unverified_hint), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (editMode) {
                InfoCard(stringResource(R.string.edit_mode_hint), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            } else if (device.buttons.isEmpty()) {
                InfoCard(stringResource(R.string.empty_remote_hint), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
            }

            for (section in sectionsFor(device.type)) {
                when (section) {
                    is Section.Keys -> KeysRow(section, ctx)
                    is Section.DPad -> DPad(ctx)
                    is Section.Group -> KeyGroup(section, ctx)
                }
            }

            CustomKeys(ctx, onOpenEditor, vm)
            Spacer(Modifier.padding(bottom = 24.dp))
        }
    }

    if (macrosOpen) {
        AlertDialog(
            onDismissRequest = { macrosOpen = false },
            title = { Text(stringResource(R.string.remote_macros)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (data.macros.isEmpty()) Text(stringResource(R.string.remote_macros_none))
                    for (m in data.macros) {
                        ListItem(
                            headlineContent = { Text(m.name) },
                            trailingContent = {
                                Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.run))
                            },
                            modifier = Modifier.clickable {
                                macrosOpen = false
                                if (running == m.id) vm.cancelMacro() else vm.runMacro(m)
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    macrosOpen = false
                    vm.clearMacroDraft()
                    onNewMacro()
                }) { Text(stringResource(R.string.macro_create)) }
            },
            dismissButton = { TextButton(onClick = { macrosOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (renameOpen) {
        var text by remember { mutableStateOf(device.name) }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text(stringResource(R.string.rename)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.device_name)) },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = {
                        vm.updateDevice(device.copy(name = text.trim()))
                        renameOpen = false
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(stringResource(R.string.delete_device)) },
            text = { Text(stringResource(R.string.delete_device_confirm, device.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteOpen = false
                    // The screen closes itself once the device no longer exists.
                    vm.deleteDevice(device.id)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun InfoCard(text: String, container: Color, content: Color) {
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(text = text, color = content, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun KeysRow(section: Section.Keys, ctx: KeyCtx) {
    val keys = if (section.dynamic) {
        section.keys.filter { it == StdKey.POWER || ctx.device.buttonForKey(it) != null }
    } else {
        section.keys
    }
    val anyPresent = keys.any { ctx.device.buttonForKey(it) != null }
    if (!anyPresent && !ctx.editMode) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (key in keys) {
            KeyButton(key, ctx, Modifier.weight(1f))
        }
    }
}

@Composable
private fun KeyGroup(section: Section.Group, ctx: KeyCtx) {
    val keys = if (ctx.editMode) section.keys else section.keys.filter { ctx.device.buttonForKey(it) != null }
    if (keys.isEmpty()) return
    SectionTitle(stringResource(section.titleRes))
    for (chunk in keys.chunked(3)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (key in chunk) KeyButton(key, ctx, Modifier.weight(1f))
            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun DPad(ctx: KeyCtx) {
    val keys = listOf(StdKey.UP, StdKey.DOWN, StdKey.LEFT, StdKey.RIGHT, StdKey.OK)
    if (keys.none { ctx.device.buttonForKey(it) != null } && !ctx.editMode) return
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.weight(1f))
            KeyButton(StdKey.UP, ctx, Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton(StdKey.LEFT, ctx, Modifier.weight(1f))
            KeyButton(StdKey.OK, ctx, Modifier.weight(1f))
            KeyButton(StdKey.RIGHT, ctx, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.weight(1f))
            KeyButton(StdKey.DOWN, ctx, Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun KeyButton(key: StdKey, ctx: KeyCtx, modifier: Modifier) {
    val button = ctx.device.buttonForKey(key)
    val localized = keyLabel(key)
    val baseLabel = arrowFor(key)
        ?: if (button != null && button.label.isNotBlank() && button.label != key.defaultLabel) button.label else localized
    // Keys the profile flags as not fully confirmed carry a "?" until the user has tested them.
    val label = if (button != null && ProfileSync.isUnverified(ctx.device, key)) "$baseLabel ?" else baseLabel
    var container = MaterialTheme.colorScheme.secondaryContainer
    var content = MaterialTheme.colorScheme.onSecondaryContainer
    when (key) {
        StdKey.POWER, StdKey.POWER_OFF -> {
            container = MaterialTheme.colorScheme.tertiary
            content = MaterialTheme.colorScheme.onTertiary
        }
        StdKey.RED -> { container = Color(0xFFD32F2F); content = Color.White }
        StdKey.GREEN -> { container = Color(0xFF2E7D32); content = Color.White }
        StdKey.YELLOW -> { container = Color(0xFFF9A825); content = Color.Black }
        StdKey.BLUE -> { container = Color(0xFF1565C0); content = Color.White }
        else -> Unit
    }
    RemoteKey(
        label = label,
        modifier = modifier,
        dimmed = button == null,
        haptics = ctx.haptics,
        containerColor = container,
        contentColor = content,
        onPress = { ctx.onDown(key) },
        onRelease = ctx.onUp,
    )
}

@Composable
private fun CustomKeys(ctx: KeyCtx, onOpenEditor: (String, String) -> Unit, vm: MainViewModel) {
    val custom = ctx.device.customButtons
    if (custom.isEmpty() && !ctx.editMode) return
    SectionTitle(stringResource(R.string.custom_buttons))
    for (chunk in custom.chunked(3)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (b in chunk) {
                CustomKey(b, ctx, onOpenEditor, vm, Modifier.weight(1f))
            }
            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (ctx.editMode) {
        OutlinedButton(
            onClick = { onOpenEditor("new", "none") },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        ) { Text(stringResource(R.string.add_custom_button)) }
    }
}

@Composable
private fun CustomKey(
    button: RemoteButton,
    ctx: KeyCtx,
    onOpenEditor: (String, String) -> Unit,
    vm: MainViewModel,
    modifier: Modifier,
) {
    RemoteKey(
        label = button.label,
        modifier = modifier,
        haptics = ctx.haptics,
        onPress = {
            if (ctx.editMode) onOpenEditor(button.id, "none") else vm.pressStart(ctx.device, button)
        },
        onRelease = ctx.onUp,
    )
}
