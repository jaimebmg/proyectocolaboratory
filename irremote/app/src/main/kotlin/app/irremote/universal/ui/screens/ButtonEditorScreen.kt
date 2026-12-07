@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.ir.IrPatterns
import app.irremote.core.ir.NumberParser
import app.irremote.core.ir.IrProtocol
import app.irremote.core.ir.IrSignal
import app.irremote.core.model.ButtonAction
import app.irremote.core.model.ButtonOrigin
import app.irremote.core.model.Ids
import app.irremote.core.model.RemoteButton
import app.irremote.core.model.StdKey
import app.irremote.universal.R
import app.irremote.universal.ui.MainViewModel

private const val KIND_PROTOCOL = 0
private const val KIND_PRONTO = 1
private const val KIND_RAW = 2

private fun hex(value: Int): String = "0x" + Integer.toHexString(value).uppercase()

/** Builds an action from the form fields; the failure message is shown to the user as-is. */
private fun buildAction(
    kind: Int,
    protocol: IrProtocol,
    address: String,
    command: String,
    extra: String,
    pronto: String,
    rawFreq: String,
    raw: String,
): Result<ButtonAction> {
    return try {
        when (kind) {
            KIND_PROTOCOL -> {
                val a = NumberParser.parse(address)
                val c = NumberParser.parse(command)
                val e = if (protocol == IrProtocol.PANASONIC && extra.isNotBlank()) NumberParser.parse(extra) else 0
                if (a == null || c == null || e == null) {
                    Result.failure(IllegalArgumentException("address, command and vendor must be numbers (decimal or 0x hex)"))
                } else {
                    Result.success(ButtonAction.Protocol(protocol, a, c, e))
                }
            }
            KIND_PRONTO -> Result.success(ButtonAction.ProntoHex(pronto.trim()))
            else -> {
                val f = NumberParser.parse(rawFreq)
                if (f == null) {
                    Result.failure(IllegalArgumentException("frequency must be a number (Hz)"))
                } else {
                    Result.success(ButtonAction.Raw(f, IrPatterns.parseRaw(raw)))
                }
            }
        }
    } catch (e: IllegalArgumentException) {
        Result.failure(e)
    }
}

@Composable
fun ButtonEditorScreen(
    vm: MainViewModel,
    deviceId: String,
    buttonId: String,
    presetKeyId: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenExplorer: (keyId: String) -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val device = data.devices.firstOrNull { it.id == deviceId }
    if (device == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val existing = if (buttonId == "new") null else device.button(buttonId)
    val existingAction = existing?.action
    val presetKey = StdKey.fromId(presetKeyId)

    var label by remember { mutableStateOf(existing?.label ?: presetKey?.defaultLabel ?: "") }
    var keyId by remember { mutableStateOf(existing?.key?.id ?: presetKey?.id ?: "none") }
    var repeatable by remember { mutableStateOf(existing?.repeatable ?: presetKey?.repeatable ?: false) }
    var kind by remember {
        mutableIntStateOf(
            when (existingAction) {
                is ButtonAction.ProntoHex -> KIND_PRONTO
                is ButtonAction.Raw -> KIND_RAW
                else -> KIND_PROTOCOL
            },
        )
    }
    val existingProtocol = existingAction as? ButtonAction.Protocol
    var protocol by remember { mutableStateOf(existingProtocol?.protocol ?: IrProtocol.NEC) }
    var address by remember { mutableStateOf(existingProtocol?.let { hex(it.address) } ?: "") }
    var command by remember { mutableStateOf(existingProtocol?.let { hex(it.command) } ?: "") }
    var extra by remember { mutableStateOf(existingProtocol?.let { if (it.extra != 0) hex(it.extra) else "" } ?: "") }
    var pronto by remember { mutableStateOf((existingAction as? ButtonAction.ProntoHex)?.hex ?: "") }
    var rawFreq by remember {
        mutableStateOf((existingAction as? ButtonAction.Raw)?.frequencyHz?.toString() ?: "38000")
    }
    var raw by remember {
        mutableStateOf((existingAction as? ButtonAction.Raw)?.let { IrPatterns.formatRaw(it.pattern) } ?: "")
    }
    var protocolMenu by remember { mutableStateOf(false) }
    var keyMenu by remember { mutableStateOf(false) }

    val built = buildAction(kind, protocol, address, command, extra, pronto, rawFreq, raw)
    val action = built.getOrNull()
    val problem: String? = if (action == null) {
        built.exceptionOrNull()?.message ?: ""
    } else {
        action.validate()
    }
    val signal: IrSignal? = if (action != null && problem == null) {
        runCatching { action.toSignal(false) }.getOrNull()
    } else {
        null
    }
    val summary: String? = signal?.let {
        stringResource(R.string.editor_signal_summary, it.frequencyHz, it.frame.size, it.frameDurationUs() / 1000)
    }

    val usedKeys = device.buttons.filter { it.id != existing?.id }.mapNotNull { it.key }.toSet()
    val keyOptions = StdKey.values().filter { it !in usedKeys }
    val currentKey = StdKey.fromId(keyId)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(stringResource(if (existing == null) R.string.editor_new_button else R.string.editor_edit_button))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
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
                value = label,
                onValueChange = { label = it },
                label = { Text(stringResource(R.string.editor_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.editor_standard_key), style = MaterialTheme.typography.labelLarge)
            Box {
            OutlinedButton(onClick = { keyMenu = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (currentKey == null) stringResource(R.string.editor_no_standard_key) else keyLabel(currentKey))
            }
            DropdownMenu(expanded = keyMenu, onDismissRequest = { keyMenu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.editor_no_standard_key)) },
                    onClick = { keyId = "none"; keyMenu = false },
                )
                for (k in keyOptions) {
                    DropdownMenuItem(
                        text = { Text(keyLabel(k)) },
                        onClick = {
                            keyId = k.id
                            repeatable = k.repeatable
                            keyMenu = false
                        },
                    )
                }
            }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = kind == KIND_PROTOCOL,
                    onClick = { kind = KIND_PROTOCOL },
                    label = { Text(stringResource(R.string.editor_kind_protocol)) },
                )
                FilterChip(
                    selected = kind == KIND_PRONTO,
                    onClick = { kind = KIND_PRONTO },
                    label = { Text(stringResource(R.string.editor_kind_pronto)) },
                )
                FilterChip(
                    selected = kind == KIND_RAW,
                    onClick = { kind = KIND_RAW },
                    label = { Text(stringResource(R.string.editor_kind_raw)) },
                )
            }

            when (kind) {
                KIND_PROTOCOL -> {
                    Box {
                        OutlinedButton(onClick = { protocolMenu = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(protocol.displayName)
                        }
                        DropdownMenu(expanded = protocolMenu, onDismissRequest = { protocolMenu = false }) {
                            for (p in IrProtocol.values()) {
                                DropdownMenuItem(
                                    text = { Text(p.displayName) },
                                    onClick = { protocol = p; protocolMenu = false },
                                )
                            }
                        }
                    }
                    val maxAddr = (1L shl protocol.addressBits) - 1
                    val maxCmd = (1L shl protocol.commandBits) - 1
                    Text(
                        stringResource(R.string.editor_ranges, maxAddr.toString(), maxCmd.toString()),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        label = { Text(stringResource(R.string.editor_address)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = command,
                        onValueChange = { command = it },
                        label = { Text(stringResource(R.string.editor_command)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (protocol == IrProtocol.PANASONIC) {
                        OutlinedTextField(
                            value = extra,
                            onValueChange = { extra = it },
                            label = { Text(stringResource(R.string.editor_vendor)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                KIND_PRONTO -> {
                    OutlinedTextField(
                        value = pronto,
                        onValueChange = { pronto = it },
                        label = { Text(stringResource(R.string.editor_pronto)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> {
                    OutlinedTextField(
                        value = rawFreq,
                        onValueChange = { rawFreq = it },
                        label = { Text(stringResource(R.string.editor_raw_frequency)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = raw,
                        onValueChange = { raw = it },
                        label = { Text(stringResource(R.string.editor_raw_pattern)) },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (summary != null) {
                Text(summary, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            } else if (problem != null && problem.isNotEmpty()) {
                Text(
                    stringResource(R.string.editor_invalid, problem),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(checked = repeatable, onCheckedChange = { repeatable = it })
                Text(stringResource(R.string.editor_repeatable))
            }

            OutlinedButton(onClick = { onOpenExplorer(keyId) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.explorer_menu))
            }

            val canUse = action != null && problem == null
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { if (action != null) vm.testAction(action) },
                    enabled = canUse,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.editor_test)) }
                Button(
                    onClick = {
                        if (action != null) {
                            vm.upsertButton(
                                deviceId,
                                RemoteButton(
                                    id = existing?.id ?: Ids.newId(),
                                    key = StdKey.fromId(keyId),
                                    label = label.trim(),
                                    action = action,
                                    repeatable = repeatable,
                                    origin = if (existing != null && existing.action == action) existing.origin else ButtonOrigin.EDITED,
                                ),
                            )
                            onBack()
                        }
                    },
                    enabled = canUse && label.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.save)) }
            }
            if (existing != null) {
                TextButton(
                    onClick = {
                        vm.deleteButton(deviceId, existing.id)
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
