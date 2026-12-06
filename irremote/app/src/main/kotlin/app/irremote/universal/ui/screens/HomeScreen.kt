@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.model.Device
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroStep
import app.irremote.core.model.MacroTools
import app.irremote.universal.R
import app.irremote.universal.ui.MainViewModel

@Composable
fun HomeScreen(
    vm: MainViewModel,
    snackbar: SnackbarHostState,
    onOpenDevice: (String) -> Unit,
    onAddDevice: () -> Unit,
    onOpenMacro: (String) -> Unit,
    onAddMacro: () -> Unit,
    onSettings: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val running by vm.runningMacroId.collectAsStateWithLifecycle()
    val recording by vm.recordingCount.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings))
                    }
                },
            )
        },
        floatingActionButton = {
            if (tab != 2) {
                FloatingActionButton(onClick = {
                    if (tab == 0) {
                        onAddDevice()
                    } else {
                        vm.clearMacroDraft()
                        onAddMacro()
                    }
                }) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = stringResource(if (tab == 0) R.string.add_device else R.string.add_macro),
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (!vm.hasEmitter) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.no_ir_banner),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            val recCount = recording
            if (recCount != null) {
                // A recording survives leaving the remote screen; make it visible (and stoppable) here too.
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
                            TextButton(onClick = { if (vm.finishRecording()) onAddMacro() }) {
                                Text(stringResource(R.string.remote_recording_finish))
                            }
                            TextButton(onClick = { vm.cancelRecording() }) {
                                Text(stringResource(R.string.remote_recording_cancel))
                            }
                        }
                    }
                }
            }
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_devices)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_activities)) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(stringResource(R.string.tab_favorites)) })
            }
            when (tab) {
                0 -> DevicesList(
                    devices = data.devices,
                    onOpen = onOpenDevice,
                    onToggleFavorite = vm::toggleDeviceFavorite,
                    emptyText = stringResource(R.string.empty_devices),
                )
                1 -> MacrosList(
                    macros = data.macros,
                    onCreate = {
                        vm.clearMacroDraft()
                        onAddMacro()
                    },
                    onTemplate = { nameRes, build ->
                        val steps = build(data.devices, data.settings.defaultMacroDelayMs)
                        if (steps.isEmpty()) {
                            vm.showMessage(R.string.msg_template_empty)
                        } else {
                            vm.setMacroDraft(context.getString(nameRes), steps)
                            onAddMacro()
                        }
                    },
                    runningId = running,
                    onOpen = onOpenMacro,
                    onRun = vm::runMacro,
                    onCancel = vm::cancelMacro,
                    onToggleFavorite = vm::toggleMacroFavorite,
                    emptyText = stringResource(R.string.empty_macros),
                )
                else -> FavoritesList(
                    devices = data.devices.filter { it.favorite },
                    macros = data.macros.filter { it.favorite },
                    runningId = running,
                    onOpenDevice = onOpenDevice,
                    onRun = vm::runMacro,
                    onCancel = vm::cancelMacro,
                )
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun MacrosEmptyState(
    explanation: String,
    onCreate: () -> Unit,
    onTemplate: (Int, (List<Device>, Int) -> List<MacroStep>) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.macro_empty_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        Text(text = explanation, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Button(onClick = onCreate, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.macro_create), modifier = Modifier.padding(vertical = 6.dp))
        }
        Text(
            text = stringResource(R.string.macro_templates),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        OutlinedButton(
            onClick = { onTemplate(R.string.macro_tpl_on) { d, ms -> MacroTools.powerOnAll(d, ms) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.macro_tpl_on)) }
        OutlinedButton(
            onClick = { onTemplate(R.string.macro_tpl_off) { d, ms -> MacroTools.powerOffAll(d, ms) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.macro_tpl_off)) }
        OutlinedButton(
            onClick = { onTemplate(R.string.macro_tpl_watch) { d, _ -> MacroTools.watchTv(d) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.macro_tpl_watch)) }
        Text(
            text = stringResource(R.string.macro_tpl_hint),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DevicesList(
    devices: List<Device>,
    onOpen: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    emptyText: String,
) {
    if (devices.isEmpty()) {
        EmptyState(emptyText)
        return
    }
    val noRoom = stringResource(R.string.no_room)
    val grouped = devices.groupBy { it.room.ifBlank { noRoom } }.toSortedMap()
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        for ((room, list) in grouped) {
            item(key = "room-$room") { SectionTitle(room) }
            items(list, key = { it.id }) { device ->
                DeviceRow(device, onOpen, onToggleFavorite)
            }
        }
    }
}

@Composable
private fun DeviceRow(device: Device, onOpen: (String) -> Unit, onToggleFavorite: (String) -> Unit) {
    val typeText = stringResource(typeLabelRes(device.type))
    ListItem(
        headlineContent = { Text(device.name) },
        supportingContent = {
            Text(if (device.brand.isBlank()) typeText else "$typeText - ${device.brand}")
        },
        trailingContent = {
            IconButton(onClick = { onToggleFavorite(device.id) }) {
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
        },
        modifier = Modifier.clickable { onOpen(device.id) },
    )
}

@Composable
private fun MacroRow(
    macro: Macro,
    runningId: String?,
    onOpen: ((String) -> Unit)?,
    onRun: (Macro) -> Unit,
    onCancel: () -> Unit,
    onToggleFavorite: ((String) -> Unit)?,
) {
    val isRunning = runningId == macro.id
    val stepsText = LocalContext.current.resources.getQuantityString(R.plurals.steps_count, macro.steps.size, macro.steps.size)
    ListItem(
        headlineContent = { Text(macro.name) },
        supportingContent = { Text(stepsText) },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onToggleFavorite != null) {
                    IconButton(onClick = { onToggleFavorite(macro.id) }) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = stringResource(R.string.favorite),
                            tint = if (macro.favorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                            },
                        )
                    }
                }
                if (isRunning) {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
                    }
                } else {
                    IconButton(onClick = { onRun(macro) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.run))
                    }
                }
            }
        },
        modifier = if (onOpen != null) Modifier.clickable { onOpen(macro.id) } else Modifier,
    )
}

@Composable
private fun MacrosList(
    macros: List<Macro>,
    onCreate: () -> Unit,
    onTemplate: (Int, (List<Device>, Int) -> List<MacroStep>) -> Unit,
    runningId: String?,
    onOpen: (String) -> Unit,
    onRun: (Macro) -> Unit,
    onCancel: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    emptyText: String,
) {
    if (macros.isEmpty()) {
        MacrosEmptyState(emptyText, onCreate, onTemplate)
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(macros, key = { it.id }) { macro ->
            MacroRow(macro, runningId, onOpen, onRun, onCancel, onToggleFavorite)
        }
    }
}

@Composable
private fun FavoritesList(
    devices: List<Device>,
    macros: List<Macro>,
    runningId: String?,
    onOpenDevice: (String) -> Unit,
    onRun: (Macro) -> Unit,
    onCancel: () -> Unit,
) {
    if (devices.isEmpty() && macros.isEmpty()) {
        EmptyState(stringResource(R.string.empty_favorites))
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (devices.isNotEmpty()) {
            item(key = "fav-devices") { SectionTitle(stringResource(R.string.tab_devices)) }
            items(devices, key = { "d-" + it.id }) { device ->
                val typeText = stringResource(typeLabelRes(device.type))
                ListItem(
                    headlineContent = { Text(device.name) },
                    supportingContent = { Text(typeText) },
                    modifier = Modifier.clickable { onOpenDevice(device.id) },
                )
            }
        }
        if (macros.isNotEmpty()) {
            item(key = "fav-macros") { SectionTitle(stringResource(R.string.tab_activities)) }
            items(macros, key = { "m-" + it.id }) { macro ->
                MacroRow(macro, runningId, null, onRun, onCancel, null)
            }
        }
    }
}
