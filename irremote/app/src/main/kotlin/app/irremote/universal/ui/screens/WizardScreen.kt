@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.codes.BrandDatabase
import app.irremote.core.model.Confidence
import app.irremote.core.model.DeviceType
import app.irremote.universal.R
import app.irremote.universal.domain.SendResult
import app.irremote.universal.ui.MainViewModel
import app.irremote.universal.ui.WizardStep
import app.irremote.universal.ui.WizardViewModel

@Composable
fun WizardScreen(
    vm: MainViewModel,
    wiz: WizardViewModel,
    snackbar: SnackbarHostState,
    onClose: () -> Unit,
    onCreated: (String) -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val step = wiz.step

    BackHandler(enabled = step != WizardStep.TYPE) { wiz.back() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.add_device)) },
                navigationIcon = {
                    IconButton(onClick = { if (step == WizardStep.TYPE) onClose() else wiz.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            when (step) {
                WizardStep.TYPE -> TypeStep(wiz)
                WizardStep.BRAND -> BrandStep(wiz)
                WizardStep.TEST -> TestStep(wiz)
                WizardStep.NAME -> NameStep(
                    wiz = wiz,
                    existingRooms = data.devices.map { it.room }.filter { it.isNotBlank() }.distinct(),
                    onCreate = { name, room ->
                        val device = wiz.buildDevice(name, room)
                        vm.addDevice(device)
                        onCreated(device.id)
                    },
                )
            }
        }
    }
}

@Composable
private fun StepTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(16.dp),
    )
}

@Composable
private fun TypeStep(wiz: WizardViewModel) {
    val supported = BrandDatabase.supportedTypes()
    StepTitle(stringResource(R.string.wizard_choose_type))
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(DeviceType.values().toList(), key = { it.id }) { type ->
            val hasCodes = type in supported
            ListItem(
                headlineContent = { Text(stringResource(typeLabelRes(type))) },
                supportingContent = {
                    Text(
                        stringResource(
                            when {
                                type.experimental -> R.string.wizard_type_experimental
                                hasCodes -> R.string.wizard_type_has_codes
                                else -> R.string.wizard_type_no_codes
                            },
                        ),
                    )
                },
                modifier = Modifier.clickable { wiz.chooseType(type) },
            )
        }
    }
}

@Composable
private fun BrandStep(wiz: WizardViewModel) {
    val entries = wiz.entries()
    StepTitle(stringResource(R.string.wizard_choose_brand))
    if (entries.isEmpty()) {
        Text(
            text = stringResource(R.string.wizard_no_codes_for_type),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(entries, key = { it.brand + "/" + it.type.id }) { entry ->
            val conf = stringResource(confidenceLabelRes(entry.bestConfidence))
            ListItem(
                headlineContent = { Text(entry.brand) },
                supportingContent = {
                    Text(stringResource(R.string.wizard_brand_summary, entry.profiles.size, conf))
                },
                modifier = Modifier.clickable { wiz.chooseBrand(entry) },
            )
        }
        item(key = "empty") {
            ListItem(
                headlineContent = { Text(stringResource(R.string.wizard_other_brand)) },
                supportingContent = { Text(stringResource(R.string.wizard_other_brand_hint)) },
                modifier = Modifier.clickable { wiz.chooseEmpty() },
            )
        }
    }
}

@Composable
private fun TestStep(wiz: WizardViewModel) {
    val entry = wiz.entry
    val profile = wiz.currentProfile
    val total = entry?.profiles?.size ?: 0
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (entry == null || profile == null) {
            Text(stringResource(R.string.wizard_no_codes_for_type))
            return@Column
        }
        Text(entry.brand + " - " + stringResource(typeLabelRes(entry.type)), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.wizard_code_set_n, wiz.profileIndex + 1, total, profile.name),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(stringResource(R.string.wizard_confidence, stringResource(confidenceLabelRes(profile.confidence))))
        if (profile.confidence != Confidence.HIGH) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.wizard_low_confidence_warning),
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }
        if (!wiz.hasEmitter) {
            Text(stringResource(R.string.no_ir_banner), color = MaterialTheme.colorScheme.error)
        }

        if (wiz.exhausted) {
            Text(stringResource(R.string.wizard_exhausted), style = MaterialTheme.typography.bodyLarge)
            OutlinedButton(onClick = { wiz.retryFromFirst() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.wizard_retry))
            }
            OutlinedButton(onClick = { wiz.testWorked() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.wizard_use_anyway))
            }
            OutlinedButton(onClick = { wiz.back() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.wizard_other_brand_action))
            }
            return@Column
        }

        Text(stringResource(R.string.wizard_test_instructions))
        Button(onClick = { wiz.sendTest() }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.wizard_send_test))
        }
        when (val r = wiz.lastResult) {
            is SendResult.NoEmitter -> Text(stringResource(R.string.msg_no_emitter), color = MaterialTheme.colorScheme.error)
            is SendResult.Failed -> Text(stringResource(R.string.msg_send_failed, r.reason), color = MaterialTheme.colorScheme.error)
            is SendResult.Invalid -> Text(stringResource(R.string.msg_invalid_code, r.reason), color = MaterialTheme.colorScheme.error)
            else -> Unit
        }
        if (wiz.sentOnce) {
            Text(stringResource(R.string.wizard_did_it_respond), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { wiz.testWorked() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.yes))
                }
                OutlinedButton(onClick = { wiz.testFailedTryNext() }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.wizard_no_try_next))
                }
            }
        }
    }
}

@Composable
private fun NameStep(
    wiz: WizardViewModel,
    existingRooms: List<String>,
    onCreate: (String, String) -> Unit,
) {
    val typeLabel = stringResource(typeLabelRes(wiz.type))
    var name by remember { mutableStateOf(wiz.defaultName(typeLabel)) }
    var room by remember { mutableStateOf("") }
    val context = LocalContext.current
    val roomSuggestions = (existingRooms + context.resources.getStringArray(R.array.default_rooms).toList()).distinct()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.wizard_name_title), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(stringResource(R.string.device_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = room,
            onValueChange = { room = it },
            label = { Text(stringResource(R.string.room)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (r in roomSuggestions) {
                AssistChip(onClick = { room = r }, label = { Text(r) })
            }
        }
        Button(
            onClick = { onCreate(name, room) },
            enabled = name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.wizard_create)) }
    }
}
