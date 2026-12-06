@file:OptIn(ExperimentalMaterial3Api::class)

package app.irremote.universal.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.model.AppSettings
import app.irremote.core.model.ThemeMode
import app.irremote.universal.R
import app.irremote.universal.ui.MainViewModel
import app.irremote.universal.ui.UpdateViewModel

@Composable
fun SettingsScreen(
    vm: MainViewModel,
    updates: UpdateViewModel,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val data by vm.data.collectAsStateWithLifecycle()
    val settings = data.settings
    val context = LocalContext.current

    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) vm.exportTo(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) pendingImport = uri
    }

    var repeatValue by remember(settings.repeatIntervalMs) { mutableFloatStateOf(settings.repeatIntervalMs.toFloat()) }
    var delayValue by remember(settings.defaultMacroDelayMs) { mutableFloatStateOf(settings.defaultMacroDelayMs.toFloat()) }

    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle(stringResource(R.string.settings_transmission), Modifier.padding(horizontal = 0.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(
                    checked = settings.haptics,
                    onCheckedChange = { v -> vm.updateSettings { it.copy(haptics = v) } },
                )
                Text(stringResource(R.string.settings_haptics))
            }
            Text(stringResource(R.string.settings_repeat_interval, repeatValue.toInt()))
            Slider(
                value = repeatValue,
                onValueChange = { repeatValue = it },
                onValueChangeFinished = { vm.updateSettings { it.copy(repeatIntervalMs = repeatValue.toInt()) } },
                valueRange = AppSettings.MIN_REPEAT_MS.toFloat()..AppSettings.MAX_REPEAT_MS.toFloat(),
            )
            Text(stringResource(R.string.settings_macro_delay, delayValue.toInt()))
            Slider(
                value = delayValue,
                onValueChange = { delayValue = it },
                onValueChangeFinished = { vm.updateSettings { it.copy(defaultMacroDelayMs = delayValue.toInt()) } },
                valueRange = 0f..5000f,
            )

            SectionTitle(stringResource(R.string.settings_theme), Modifier.padding(horizontal = 0.dp))
            for (mode in ThemeMode.values()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.updateSettings { it.copy(theme = mode) } },
                ) {
                    RadioButton(selected = settings.theme == mode, onClick = { vm.updateSettings { it.copy(theme = mode) } })
                    Text(
                        stringResource(
                            when (mode) {
                                ThemeMode.SYSTEM -> R.string.theme_system
                                ThemeMode.LIGHT -> R.string.theme_light
                                ThemeMode.DARK -> R.string.theme_dark
                                ThemeMode.DYNAMIC -> R.string.theme_dynamic
                            },
                        ),
                    )
                }
            }

            SectionTitle(stringResource(R.string.settings_backup), Modifier.padding(horizontal = 0.dp))
            Text(stringResource(R.string.settings_backup_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedButton(
                onClick = { exportLauncher.launch("irremote-backup.json") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_export)) }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.settings_import)) }

            if (updates.enabled) UpdatesSection(updates)

            SectionTitle(stringResource(R.string.settings_hardware), Modifier.padding(horizontal = 0.dp))
            Text(
                stringResource(if (vm.hasEmitter) R.string.hardware_ir_yes else R.string.hardware_ir_no),
                color = if (vm.hasEmitter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            if (vm.carrierRanges.isNotEmpty()) {
                val ranges = vm.carrierRanges.joinToString(", ") { "${it.minHz}-${it.maxHz} Hz" }
                Text(stringResource(R.string.hardware_carriers, ranges), style = MaterialTheme.typography.bodySmall)
            }

            SectionTitle(stringResource(R.string.settings_about), Modifier.padding(horizontal = 0.dp))
            Text(stringResource(R.string.about_text, versionName), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.about_privacy), style = MaterialTheme.typography.bodySmall)
        }
    }

    val pending = pendingImport
    if (pending != null) {
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.settings_import)) },
            text = { Text(stringResource(R.string.settings_import_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.importFrom(pending)
                    pendingImport = null
                }) { Text(stringResource(R.string.settings_import_replace)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
