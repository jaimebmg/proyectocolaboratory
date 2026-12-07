@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.explore.CodeKind
import app.irremote.core.explore.CodeListFormatter
import app.irremote.core.explore.CodeRow
import app.irremote.core.explore.CodeRows
import app.irremote.core.explore.CodeSource
import app.irremote.core.explore.CodeTuner
import app.irremote.core.model.Confidence
import app.irremote.core.model.StdKey
import app.irremote.core.ir.NumberParser
import app.irremote.universal.R
import app.irremote.universal.ui.CodesViewModel
import app.irremote.universal.ui.MainViewModel

private fun hexOf(v: Int): String = CodeRows.hex(v)

@Composable
fun CodesScreen(
    vm: MainViewModel,
    cv: CodesViewModel,
    deviceId: String,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val device = data.devices.firstOrNull { it.id == deviceId }
    LaunchedEffect(deviceId) { cv.init(deviceId) }

    val context = LocalContext.current
    LaunchedEffect(cv) {
        cv.events.collect { e ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(context.getString(e.messageRes, *e.args.toTypedArray()))
        }
    }

    if (device == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    var query by rememberSaveable { mutableStateOf("") }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val allRows = CodeRows.build(device)
    val rows = CodeRows.filter(allRows, query)
    val session = cv.session
    val exportText = CodeListFormatter.format(device, allRows)
    val shareTitle = stringResource(R.string.codes_share)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.codes_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.codes_autosave),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            if (!cv.hasEmitter) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            stringResource(R.string.no_ir_banner),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(device.name, exportText))
                            cv.notifyCopied()
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.codes_copy)) }
                    OutlinedButton(
                        onClick = {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, device.name)
                                putExtra(Intent.EXTRA_TEXT, exportText)
                            }
                            context.startActivity(Intent.createChooser(send, shareTitle))
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.codes_share)) }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.codes_search)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (rows.isEmpty()) {
                item { Text(stringResource(R.string.codes_empty), style = MaterialTheme.typography.bodyMedium) }
            }
            items(rows, key = { it.buttonId }) { row ->
                CodeCard(
                    row = row,
                    changed = device.button(row.buttonId)?.let { session.isChanged(it.id, it.action) } ?: false,
                    cv = cv,
                    onEdit = { editId = row.buttonId },
                )
            }
        }
    }

    val editing = editId?.let { id -> allRows.firstOrNull { it.buttonId == id && it.kind == CodeKind.PROTOCOL } }
    if (editing != null) {
        EditCodeDialog(cv = cv, row = editing, onClose = { editId = null })
    }
}

@Composable
private fun rowName(row: CodeRow): String {
    val key = row.keyId?.let { StdKey.fromId(it) }
    return if (key != null && row.label == key.defaultLabel) keyLabel(key) else row.label
}

@Composable
private fun sourceText(row: CodeRow): String = when (row.source) {
    CodeSource.PROFILE ->
        if (row.confidence != null && row.confidence != Confidence.HIGH) {
            stringResource(R.string.codes_source_profile_unverified)
        } else {
            stringResource(R.string.codes_source_profile)
        }
    CodeSource.EXPLORER -> stringResource(R.string.codes_source_explorer)
    CodeSource.EDITED -> stringResource(R.string.codes_source_edited)
    CodeSource.UNKNOWN -> stringResource(R.string.codes_source_unknown)
}

@Composable
private fun CodeCard(row: CodeRow, changed: Boolean, cv: CodesViewModel, onEdit: () -> Unit) {
    val name = rowName(row)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(
                sourceText(row) + if (changed) " · " + stringResource(R.string.codes_changed) else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            when (row.kind) {
                CodeKind.PROTOCOL -> {
                    val p = row.protocol!!
                    Text(
                        stringResource(
                            R.string.codes_row_protocol,
                            p.displayName,
                            hexOf(row.address), row.address,
                            hexOf(row.command), row.command,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val maxCmd = CodeTuner.maxCommand(p)
                    val canDown = row.command > 0
                    val canUp = row.command < maxCmd
                    val dec1 = stringResource(R.string.codes_cd_dec, name, 1)
                    val inc1 = stringResource(R.string.codes_cd_inc, name, 1)
                    val dec10 = stringResource(R.string.codes_cd_dec, name, 10)
                    val inc10 = stringResource(R.string.codes_cd_inc, name, 10)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { cv.nudge(row.buttonId, -10) },
                            enabled = canDown,
                            modifier = Modifier.weight(1f).semantics { contentDescription = dec10 },
                        ) { Text(stringResource(R.string.codes_minus10)) }
                        OutlinedButton(
                            onClick = { cv.nudge(row.buttonId, -1) },
                            enabled = canDown,
                            modifier = Modifier.weight(1f).semantics { contentDescription = dec1 },
                        ) { Text(stringResource(R.string.codes_minus1)) }
                        OutlinedButton(
                            onClick = { cv.nudge(row.buttonId, 1) },
                            enabled = canUp,
                            modifier = Modifier.weight(1f).semantics { contentDescription = inc1 },
                        ) { Text(stringResource(R.string.codes_plus1)) }
                        OutlinedButton(
                            onClick = { cv.nudge(row.buttonId, 10) },
                            enabled = canUp,
                            modifier = Modifier.weight(1f).semantics { contentDescription = inc10 },
                        ) { Text(stringResource(R.string.codes_plus10)) }
                    }
                }
                CodeKind.PRONTO -> Text(stringResource(R.string.codes_readonly_pronto), style = MaterialTheme.typography.bodyMedium)
                CodeKind.RAW -> Text(stringResource(R.string.codes_readonly_raw), style = MaterialTheme.typography.bodyMedium)
            }
            val testDesc = stringResource(R.string.codes_cd_test, name)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { cv.test(row.buttonId) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = testDesc },
                ) { Text(stringResource(R.string.codes_test)) }
                if (row.kind == CodeKind.PROTOCOL) {
                    TextButton(onClick = onEdit, modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.codes_edit))
                    }
                    TextButton(
                        onClick = { cv.undo(row.buttonId) },
                        enabled = changed,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.codes_undo)) }
                }
            }
        }
    }
}

@Composable
private fun EditCodeDialog(cv: CodesViewModel, row: CodeRow, onClose: () -> Unit) {
    val p = row.protocol ?: return
    var address by rememberSaveable(row.buttonId) { mutableStateOf("0x" + Integer.toHexString(row.address).uppercase()) }
    var command by rememberSaveable(row.buttonId) { mutableStateOf("0x" + Integer.toHexString(row.command).uppercase()) }
    val a = NumberParser.parse(address)
    val c = NumberParser.parse(command)
    val maxA = CodeTuner.maxAddress(p)
    val maxC = CodeTuner.maxCommand(p)
    val valid = a != null && c != null && a in 0..maxA && c in 0..maxC
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.codes_edit_title, rowName(row))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.codes_edit_ranges, maxA, maxC), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text(stringResource(R.string.explorer_address)) },
                    singleLine = true,
                    isError = a == null || a !in 0..maxA,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    label = { Text(stringResource(R.string.editor_command)) },
                    singleLine = true,
                    isError = c == null || c !in 0..maxC,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { if (cv.setCode(row.buttonId, a, c)) onClose() },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}
