@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.explore.AssignTarget
import app.irremote.core.explore.ExplorerProtocols
import app.irremote.core.explore.SweepMode
import app.irremote.core.explore.SweepSpec
import app.irremote.core.model.AppSettings
import app.irremote.core.model.StdKey
import app.irremote.core.explore.CommandExplorer
import app.irremote.universal.R
import app.irremote.universal.ui.AssignedItem
import app.irremote.universal.ui.ExplorerViewModel
import app.irremote.universal.ui.MainViewModel

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun hexOf(v: Int): String = "0x" + Integer.toHexString(v).uppercase().padStart(2, '0')

@Composable
fun ExplorerScreen(
    vm: MainViewModel,
    ex: ExplorerViewModel,
    deviceId: String,
    presetKeyId: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenCodes: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val device = data.devices.firstOrNull { it.id == deviceId }
    LaunchedEffect(deviceId) { ex.init(deviceId, StdKey.fromId(presetKeyId)) }

    val context = LocalContext.current
    // Keep the screen on only while a sweep is actually transmitting; never transmit once we leave.
    DisposableEffect(ex.running) {
        val window = context.findActivity()?.window
        if (ex.running) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(Unit) { onDispose { ex.pause() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { ex.pause() }
    LaunchedEffect(ex) {
        ex.events.collect { e ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(context.getString(e.messageRes, *e.args.toTypedArray()))
        }
    }

    if (device == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.explorer_title)) },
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
            Notice(stringResource(R.string.explorer_warning), error = false)
            Notice(stringResource(R.string.explorer_latency_notice), error = false)
            if (!ex.hasEmitter) Notice(stringResource(R.string.no_ir_banner), error = true)

            if (ex.sweep == null) ConfigForm(ex) else SweepPanel(ex)

            AssignedList(ex)
            OutlinedButton(onClick = onOpenCodes, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.explorer_view_codes))
            }
        }
    }

    if (ex.assignOpen) {
        AssignDialog(ex, device = device)
    }
}

@Composable
private fun Notice(text: String, error: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            color = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ConfigForm(ex: ExplorerViewModel) {
    var protocolMenu by rememberSaveable { mutableStateOf(false) }
    val addressMode = ex.mode == SweepMode.ADDRESSES

    Text(stringResource(R.string.explorer_protocol), style = MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(onClick = { protocolMenu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(ex.protocol.displayName)
        }
        DropdownMenu(expanded = protocolMenu, onDismissRequest = { protocolMenu = false }) {
            for (p in ExplorerProtocols.supported) {
                DropdownMenuItem(
                    text = { Text(p.displayName) },
                    onClick = { ex.chooseProtocol(p); protocolMenu = false },
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = !addressMode,
            onClick = { ex.chooseMode(SweepMode.COMMANDS) },
            label = { Text(stringResource(R.string.explorer_mode_commands)) },
        )
        FilterChip(
            selected = addressMode,
            onClick = { ex.chooseMode(SweepMode.ADDRESSES) },
            label = { Text(stringResource(R.string.explorer_mode_addresses)) },
        )
    }
    if (addressMode) Text(stringResource(R.string.explorer_mode_addresses_hint), style = MaterialTheme.typography.bodySmall)

    val spec = ex.spec
    OutlinedTextField(
        value = ex.fixedText,
        onValueChange = { ex.fixedText = it },
        label = { Text(stringResource(if (addressMode) R.string.explorer_fixed_command else R.string.explorer_address)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = ex.fromText,
            onValueChange = { ex.fromText = it },
            label = { Text(stringResource(if (addressMode) R.string.explorer_from_address else R.string.explorer_from_command)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = ex.toText,
            onValueChange = { ex.toText = it },
            label = { Text(stringResource(if (addressMode) R.string.explorer_to_address else R.string.explorer_to_command)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
    val max = (spec ?: SweepSpec(ex.protocol, ex.mode, 0)).maxValue
    Text(stringResource(R.string.explorer_ranges, max), style = MaterialTheme.typography.bodySmall)

    Text(stringResource(R.string.explorer_interval, ex.intervalMs), style = MaterialTheme.typography.labelLarge)
    Slider(
        value = ex.intervalMs.toFloat(),
        onValueChange = { ex.intervalMs = SweepSpec.clampInterval((it / 50f).toInt() * 50) },
        valueRange = SweepSpec.MIN_INTERVAL_MS.toFloat()..SweepSpec.MAX_INTERVAL_MS.toFloat(),
        modifier = Modifier.semantics { contentDescription = "${ex.intervalMs} ms" },
    )

    ReactionControl(ex)

    val problem = ex.specProblem
    if (problem != null) {
        Text(stringResource(R.string.explorer_invalid, problem), color = MaterialTheme.colorScheme.error)
    }
    Button(
        onClick = { ex.start() },
        enabled = problem == null && ex.hasEmitter,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.explorer_start)) }
}

@Composable
private fun SweepPanel(ex: ExplorerViewModel) {
    val st = ex.sweep ?: return
    val action = st.action
    val addressMode = st.spec.mode == SweepMode.ADDRESSES
    val swept = st.value
    var jumpText by rememberSaveable { mutableStateOf("") }

    Text(
        stringResource(
            R.string.explorer_info,
            st.spec.protocol.displayName,
            "${hexOf(action.address)} (${action.address})",
            "${hexOf(action.command)} (${action.command})",
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    val desc = stringResource(
        if (addressMode) R.string.explorer_current_address else R.string.explorer_current_command,
    ) + " $swept, " + hexOf(swept)
    Card(modifier = Modifier.fillMaxWidth().semantics { contentDescription = desc }) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(if (addressMode) R.string.explorer_current_address else R.string.explorer_current_command),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                "$swept  ·  ${hexOf(swept)}",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(stringResource(R.string.explorer_progress, st.position, st.total))
            val progressDesc = stringResource(R.string.explorer_progress_desc, st.position, st.total)
            LinearProgressIndicator(
                progress = { st.fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).semantics { contentDescription = progressDesc },
            )
        }
    }
    if (ex.finished) Text(stringResource(R.string.explorer_finished), color = MaterialTheme.colorScheme.primary)

    ex.justAssigned?.let { item -> JustAssignedCard(ex, item) }

    Button(
        onClick = { ex.reacted() },
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) { Text(stringResource(R.string.explorer_reacted), fontSize = 22.sp, fontWeight = FontWeight.Bold) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { ex.previous() }, enabled = st.hasPrevious, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.explorer_prev))
        }
        Button(onClick = { ex.togglePlay() }, enabled = ex.hasEmitter, modifier = Modifier.weight(1f)) {
            Text(stringResource(if (ex.running) R.string.explorer_pause else R.string.explorer_play))
        }
        OutlinedButton(onClick = { ex.next() }, enabled = st.hasNext, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.explorer_next))
        }
    }
    OutlinedButton(onClick = { ex.repeatCurrent() }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.explorer_repeat))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = jumpText,
            onValueChange = { jumpText = it },
            label = { Text(stringResource(R.string.explorer_jump_label)) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(
            onClick = { if (ex.jump(jumpText)) jumpText = "" },
            enabled = jumpText.isNotBlank(),
        ) { Text(stringResource(R.string.explorer_jump_go)) }
    }
    ReactionControl(ex)
    Text(stringResource(R.string.explorer_tip), style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { ex.editParameters() }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.explorer_edit_params))
    }
}

@Composable
private fun ReactionControl(ex: ExplorerViewModel) {
    Text(stringResource(R.string.explorer_reaction_label, ex.reactionSteps), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (n in 0..AppSettings.MAX_REACTION_STEPS) {
            val desc = stringResource(R.string.explorer_reaction_option_desc, n)
            FilterChip(
                selected = ex.reactionSteps == n,
                onClick = { ex.updateReactionSteps(n) },
                label = { Text(n.toString()) },
                modifier = Modifier.semantics { contentDescription = desc },
            )
        }
    }
    Text(stringResource(R.string.explorer_reaction_hint), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun JustAssignedCard(ex: ExplorerViewModel, item: AssignedItem) {
    val name = when (val t = item.target) {
        is AssignTarget.Std -> keyLabel(t.key)
        is AssignTarget.Custom -> t.label
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(
                    R.string.explorer_just_assigned,
                    name,
                    item.action.command.toString(),
                    hexOf(item.action.command),
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { ex.testJustAssigned() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.explorer_test_now))
                }
                Button(onClick = { ex.continueSweep() }, enabled = ex.hasEmitter, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.explorer_continue))
                }
            }
        }
    }
}

@Composable
private fun AssignedList(ex: ExplorerViewModel) {
    Text(stringResource(R.string.explorer_assigned_title), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    if (ex.assigned.isEmpty()) {
        Text(stringResource(R.string.explorer_assigned_none), style = MaterialTheme.typography.bodyMedium)
    }
    for (item in ex.assigned) {
        val name = when (val t = item.target) {
            is AssignTarget.Std -> keyLabel(t.key)
            is AssignTarget.Custom -> t.label
        }
        Text(
            stringResource(
                R.string.explorer_assigned_item,
                name,
                hexOf(item.action.address),
                item.action.command.toString(),
                hexOf(item.action.command),
            ),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun AssignDialog(ex: ExplorerViewModel, device: app.irremote.core.model.Device) {
    val st = ex.sweep ?: return
    var custom by rememberSaveable { mutableStateOf(false) }
    var keyId by rememberSaveable { mutableStateOf(ex.presetKey?.id ?: "") }
    var label by rememberSaveable { mutableStateOf("") }
    val keys = CommandExplorer.keysFor(device.type)
    val target: AssignTarget? = if (custom) {
        label.trim().takeIf { it.isNotEmpty() }?.let { AssignTarget.Custom(it) }
    } else {
        StdKey.fromId(keyId)?.takeIf { it in keys }?.let { AssignTarget.Std(it) }
    }
    val action = ex.candidates.getOrNull(ex.selected)?.action ?: st.action
    AlertDialog(
        onDismissRequest = { ex.dismissAssign() },
        title = {
            Text(stringResource(R.string.explorer_assign_title, "${action.command} (${hexOf(action.command)})"))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.explorer_candidates_title), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.explorer_candidates_hint), style = MaterialTheme.typography.bodySmall)
                for ((i, c) in ex.candidates.withIndex()) {
                    val stepsLabel = if (c.stepsBack == 0) {
                        stringResource(R.string.explorer_candidate_current)
                    } else {
                        stringResource(R.string.explorer_candidate_back, c.stepsBack)
                    }
                    val line = stringResource(
                        R.string.explorer_candidate_line,
                        stepsLabel, c.action.command, hexOf(c.action.command), c.ageMs / 1000f,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { ex.selectCandidate(i) },
                    ) {
                        RadioButton(selected = ex.selected == i, onClick = { ex.selectCandidate(i) })
                        Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { ex.selectCandidate(i) }) {
                            Text(stringResource(R.string.explorer_candidate_test))
                        }
                    }
                }
                Text(stringResource(R.string.explorer_assign_hint), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !custom, onClick = { custom = false },
                        label = { Text(stringResource(R.string.explorer_assign_std)) },
                    )
                    FilterChip(
                        selected = custom, onClick = { custom = true },
                        label = { Text(stringResource(R.string.explorer_assign_custom)) },
                    )
                }
                if (custom) {
                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it.take(CommandExplorer.MAX_LABEL) },
                        label = { Text(stringResource(R.string.explorer_custom_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 200.dp)) {
                        items(keys, key = { it.id }) { k ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { keyId = k.id },
                            ) {
                                RadioButton(selected = keyId == k.id, onClick = { keyId = k.id })
                                Column {
                                    Text(keyLabel(k))
                                    if (device.buttonForKey(k) != null) {
                                        Text(stringResource(R.string.explorer_replaces), style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = target != null, onClick = { target?.let { ex.assign(it) } }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = { ex.dismissAssign() }) { Text(stringResource(R.string.cancel)) } },
    )
}
