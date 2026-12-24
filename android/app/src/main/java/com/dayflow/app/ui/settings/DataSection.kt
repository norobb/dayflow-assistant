package com.dayflow.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dayflow.app.DayflowApplication
import com.dayflow.app.R
import com.dayflow.app.core.backup.BackupException
import com.dayflow.app.core.backup.DataTransfer
import com.dayflow.app.data.repository.BackupRepository
import com.dayflow.app.ui.components.DayflowCard
import com.dayflow.app.ui.components.DayflowSecondaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

@Composable
fun DataSection() {
    // The activity context carries the in-app language, the application context does not.
    val context = LocalContext.current
    val app = context.applicationContext as DayflowApplication
    val backup = remember { BackupRepository(app.database, app.notificationHelper, app.personalRepository) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }

    fun report(action: suspend () -> String) {
        message = null
        scope.launch {
            message = try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: BackupException) {
                context.getString(
                    when (e.reason) {
                        BackupException.Reason.TOO_LARGE -> R.string.data_error_too_large
                        BackupException.Reason.UNREADABLE -> R.string.data_error_unreadable
                        BackupException.Reason.NEWER_VERSION -> R.string.data_error_newer
                        BackupException.Reason.TOO_MANY_REMINDERS -> R.string.data_error_reminders
                    }
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                context.getString(R.string.data_error_io)
            }
        }
    }

    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) report {
            write(context, uri, DataTransfer.toJson(backup.read()))
            context.getString(R.string.data_exported)
        }
    }
    val icsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
        if (uri != null) report {
            val (ics, withoutStart) = DataTransfer.toIcs(backup.read())
            write(context, uri, ics)
            if (withoutStart == 0) context.getString(R.string.data_exported)
            else context.getString(R.string.data_exported_skipped, withoutStart)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report {
            val report = backup.import(DataTransfer.parse(readText(context, uri)))
            val summary = context.getString(R.string.data_imported, report.added, report.existing, report.skipped)
            if (report.recurring == 0) summary
            else summary + " " + context.getString(R.string.data_recurring, report.recurring)
        }
    }

    DayflowCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val hint = MaterialTheme.typography.bodySmall
            val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
            Text(stringResource(R.string.data_desc), style = hint, color = hintColor)
            DayflowSecondaryButton(
                text = stringResource(R.string.data_export_json),
                onClick = { jsonLauncher.launch("dayflow-${java.time.LocalDate.now()}.json") },
                modifier = Modifier.fillMaxWidth()
            )
            DayflowSecondaryButton(
                text = stringResource(R.string.data_export_ics),
                onClick = { icsLauncher.launch("dayflow-${java.time.LocalDate.now()}.ics") },
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.data_ics_note), style = hint, color = hintColor)
            // Any type: file providers often report wrong MIME types for .ics and .json.
            DayflowSecondaryButton(
                text = stringResource(R.string.data_import),
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.data_import_note), style = hint, color = hintColor)
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
}

private fun write(context: Context, uri: Uri, text: String) {
    // "wt" truncates, otherwise overwriting a longer file leaves its tail behind.
    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
}

private fun readText(context: Context, uri: Uri): String = checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        out.write(buffer, 0, n)
        if (out.size() > DataTransfer.MAX_BYTES) throw BackupException(BackupException.Reason.TOO_LARGE)
    }
    out.toString("UTF-8")
}
