package app.irremote.universal.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.irremote.core.update.UpdateError
import app.irremote.universal.R
import app.irremote.universal.ui.UpdateUi
import app.irremote.universal.ui.UpdateViewModel
import java.io.File

/** "Updates" block of the settings screen. Emits into the parent Column. */
@Composable
fun UpdatesSection(vm: UpdateViewModel) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    var needPermission by rememberSaveable { mutableStateOf(false) }
    var installFailed by rememberSaveable { mutableStateOf(false) }

    SectionTitle(stringResource(R.string.update_title), Modifier.padding(horizontal = 0.dp))
    Text(stringResource(R.string.update_installed, vm.installedVersionName, vm.installedVersionCode))
    Text(stringResource(R.string.update_intro), style = MaterialTheme.typography.bodySmall)

    when (val s = state) {
        is UpdateUi.Idle -> Unit
        is UpdateUi.Checking -> {
            Text(stringResource(R.string.update_checking))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        is UpdateUi.UpToDate -> Text(
            stringResource(if (s.latestVersionCode == null) R.string.update_none else R.string.update_uptodate),
            color = MaterialTheme.colorScheme.primary,
        )
        is UpdateUi.Available -> {
            Text(stringResource(R.string.update_available, s.release.versionName, s.release.versionCode))
            if (s.release.sizeBytes > 0) {
                Text(
                    stringResource(R.string.update_size, s.release.sizeBytes / 1_000_000.0),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (s.release.notes.isNotBlank()) {
                Text(stringResource(R.string.update_notes), style = MaterialTheme.typography.labelLarge)
                Text(s.release.notes, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = { vm.download(s.release) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.update_download))
            }
        }
        is UpdateUi.Downloading -> {
            val fraction = if (s.total > 0) (s.done.toFloat() / s.total).coerceIn(0f, 1f) else null
            Text(
                if (fraction != null) stringResource(R.string.update_downloading, (fraction * 100).toInt())
                else stringResource(R.string.update_downloading_unknown),
            )
            if (fraction != null) {
                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            OutlinedButton(onClick = { vm.cancel() }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
        is UpdateUi.ReadyToInstall -> {
            Text(stringResource(R.string.update_ready, s.release.versionName), color = MaterialTheme.colorScheme.primary)
            if (needPermission) {
                Text(stringResource(R.string.update_permission_needed), color = MaterialTheme.colorScheme.error)
                OutlinedButton(
                    onClick = { openUnknownSourcesSettings(context) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.update_open_permission)) }
            }
            if (installFailed) {
                Text(stringResource(R.string.update_err_install), color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    installFailed = false
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        needPermission = true
                    } else {
                        needPermission = false
                        installFailed = !launchInstaller(context, s.file)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.update_install)) }
        }
        is UpdateUi.Failed -> {
            Text(stringResource(errorText(s.error)), color = MaterialTheme.colorScheme.error)
            val retry = s.retry
            if (retry != null) {
                Button(onClick = { vm.download(retry) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.update_retry))
                }
            }
        }
    }

    val busy = state is UpdateUi.Checking || state is UpdateUi.Downloading
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { vm.check() },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.update_check)) }
    }
    Text(stringResource(R.string.update_signature_note), style = MaterialTheme.typography.bodySmall)
}

@StringRes
private fun errorText(e: UpdateError): Int = when (e) {
    UpdateError.NO_NETWORK -> R.string.update_err_network
    UpdateError.RATE_LIMITED -> R.string.update_err_rate
    UpdateError.HTTP_ERROR -> R.string.update_err_http
    UpdateError.BAD_RESPONSE -> R.string.update_err_bad
    UpdateError.NO_APK -> R.string.update_err_no_apk
    UpdateError.TOO_LARGE -> R.string.update_err_too_large
    UpdateError.UNTRUSTED_URL -> R.string.update_err_untrusted
    UpdateError.NO_SHA -> R.string.update_err_no_sha
    UpdateError.HASH_MISMATCH -> R.string.update_err_hash
    UpdateError.IO_ERROR -> R.string.update_err_io
}

private fun openUnknownSourcesSettings(context: Context) {
    try {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        // No settings screen available: the explanation in the UI is all we can offer.
    }
}

private fun launchInstaller(context: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
} catch (e: Exception) {
    false
}
