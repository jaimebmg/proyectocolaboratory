@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.model.AppData
import app.irremote.core.model.Device
import app.irremote.core.model.Ids
import app.irremote.core.model.Macro
import app.irremote.core.model.MacroStep
import app.irremote.core.model.MacroTools
import app.irremote.universal.R
import app.irremote.universal.ui.MainViewModel

@Composable
fun MacroEditorScreen(
    vm: MainViewModel,
    macroId: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val running by vm.runningMacroId.collectAsStateWithLifecycle()
    val existing = data.macros.firstOrNull { it.id == macroId }
    val newId = remember { Ids.newId() }
    val id = existing?.id ?: newId

    // A draft (template or recording) pre-fills a NEW macro; it is kept until the editor is left or saved.
    val draft = remember { if (existing == null) vm.macroDraft else null }
    var name by remember { mutableStateOf(existing?.name ?: draft?.name ?: "") }
    val steps = remember {
        mutableStateListOf<MacroStep>().apply {
            if (existing != null) addAll(existing.steps) else if (draft != null) addAll(draft.steps)
        }
    }
    val leave = {
        vm.clearMacroDraft()
        onBack()
    }
    var repeatIndex by remember { mutableStateOf(-1) }
    var addPressOpen by remember { mutableStateOf(false) }
    var addWaitOpen by remember { mutableStateOf(false) }
    var editWaitIndex by remember { mutableStateOf(-1) }
    var deleteOpen by remember { mutableStateOf(false) }

    val canSave = name.isNotBlank() && steps.isNotEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (existing == null) R.string.macro_new else R.string.macro_edit)) },
                navigationIcon = {
                    IconButton(onClick = leave) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.macro_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.macro_hint), style = MaterialTheme.typography.bodySmall)

            if (steps.isEmpty()) {
                Text(stringResource(R.string.macro_no_steps))
            }
            for (index in steps.indices) {
                val step = steps[index]
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}. " + describeStep(step, data),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = step is MacroStep.Wait) { editWaitIndex = index },
                        )
                        val repeatDesc = stringResource(R.string.macro_repeat)
                        TextButton(
                            onClick = { repeatIndex = index },
                            modifier = Modifier.semantics { contentDescription = repeatDesc },
                        ) { Text("×N") }
                        val upDesc = stringResource(R.string.macro_step_up)
                        val downDesc = stringResource(R.string.macro_step_down)
                        TextButton(
                            onClick = {
                                val moved = MacroTools.move(steps.toList(), index, -1)
                                steps.clear(); steps.addAll(moved)
                            },
                            enabled = index > 0,
                            modifier = Modifier.semantics { contentDescription = upDesc },
                        ) { Text("▲") }
                        TextButton(
                            onClick = {
                                val moved = MacroTools.move(steps.toList(), index, 1)
                                steps.clear(); steps.addAll(moved)
                            },
                            enabled = index < steps.size - 1,
                            modifier = Modifier.semantics { contentDescription = downDesc },
                        ) { Text("▼") }
                        IconButton(onClick = { steps.removeAt(index) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { addPressOpen = true }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.macro_add_press))
                }
                OutlinedButton(onClick = { addWaitOpen = true }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.macro_add_wait))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        if (running == id) vm.cancelMacro() else vm.runMacro(Macro(id, name.trim(), steps.toList()))
                    },
                    enabled = steps.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(if (running == id) R.string.cancel else R.string.macro_test)) }
                Button(
                    onClick = {
                        vm.upsertMacro(Macro(id, name.trim(), steps.toList(), existing?.favorite ?: false))
                        leave()
                    },
                    enabled = canSave,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.save)) }
            }
            if (existing != null) {
                val copyName = stringResource(R.string.macro_copy_suffix, existing.name)
                TextButton(
                    onClick = {
                        vm.upsertMacro(MacroTools.duplicate(existing, Ids.newId(), copyName))
                        leave()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.macro_duplicate)) }
                TextButton(onClick = { deleteOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (addPressOpen) {
        PickButtonDialog(
            devices = data.devices,
            onDismiss = { addPressOpen = false },
            onPick = { deviceId, buttonId ->
                addPressOpen = false
                if (steps.isNotEmpty() && steps.last() is MacroStep.Press) {
                    steps.add(MacroStep.Wait(data.settings.defaultMacroDelayMs))
                }
                steps.add(MacroStep.Press(deviceId, buttonId))
            },
        )
    }

    if (addWaitOpen) {
        WaitDialog(
            initialMs = data.settings.defaultMacroDelayMs,
            onDismiss = { addWaitOpen = false },
            onConfirm = { ms ->
                addWaitOpen = false
                steps.add(MacroStep.Wait(ms))
            },
        )
    }

    if (editWaitIndex >= 0 && editWaitIndex < steps.size) {
        val current = steps[editWaitIndex] as? MacroStep.Wait
        if (current != null) {
            WaitDialog(
                initialMs = current.millis,
                onDismiss = { editWaitIndex = -1 },
                onConfirm = { ms ->
                    steps[editWaitIndex] = MacroStep.Wait(ms)
                    editWaitIndex = -1
                },
            )
        }
    }

    if (repeatIndex >= 0 && repeatIndex < steps.size) {
        val idx = repeatIndex
        var text by remember { mutableStateOf("2") }
        val times = text.trim().toIntOrNull()
        val valid = times != null && times >= 1 && times <= MacroTools.MAX_REPEAT
        AlertDialog(
            onDismissRequest = { repeatIndex = -1 },
            title = { Text(stringResource(R.string.macro_repeat_title)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.macro_repeat_times)) },
                    isError = !valid,
                )
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    if (times != null) {
                        val out = MacroTools.repeat(steps.toList(), idx, times, data.settings.defaultMacroDelayMs)
                        steps.clear(); steps.addAll(out)
                    }
                    repeatIndex = -1
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { repeatIndex = -1 }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (deleteOpen && existing != null) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(stringResource(R.string.macro_delete_confirm, existing.name)) },
            confirmButton = {
                TextButton(onClick = {
                    deleteOpen = false
                    vm.deleteMacro(existing.id)
                    leave()
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun describeStep(step: MacroStep, data: AppData): String {
    return when (step) {
        is MacroStep.Wait -> stringResource(R.string.macro_step_wait, step.millis)
        is MacroStep.Press -> {
            val device = data.devices.firstOrNull { it.id == step.deviceId }
            val button = device?.button(step.buttonId)
            if (device == null || button == null) {
                stringResource(R.string.macro_step_missing)
            } else {
                device.name + ": " + buttonDisplayLabel(button)
            }
        }
    }
}

@Composable
private fun PickButtonDialog(
    devices: List<Device>,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit,
) {
    var selected by remember { mutableStateOf<Device?>(null) }
    val device = selected
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (device == null) R.string.macro_pick_device else R.string.macro_pick_button)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (devices.isEmpty()) {
                    Text(stringResource(R.string.empty_devices))
                } else if (device == null) {
                    for (d in devices) {
                        ListItem(
                            headlineContent = { Text(d.name) },
                            modifier = Modifier.clickable { selected = d },
                        )
                    }
                } else if (device.buttons.isEmpty()) {
                    Text(stringResource(R.string.empty_remote_hint))
                } else {
                    for (b in device.buttons) {
                        ListItem(
                            headlineContent = { Text(buttonDisplayLabel(b)) },
                            modifier = Modifier.clickable { onPick(device.id, b.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (device != null) {
                TextButton(onClick = { selected = null }) { Text(stringResource(R.string.back)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun WaitDialog(initialMs: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf(initialMs.toString()) }
    val value = text.trim().toIntOrNull()
    val valid = value != null && value >= 0 && value <= Macro.MAX_WAIT_MS
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.macro_add_wait)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.macro_wait_ms, Macro.MAX_WAIT_MS)) },
                isError = !valid,
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { if (value != null) onConfirm(value) }) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
