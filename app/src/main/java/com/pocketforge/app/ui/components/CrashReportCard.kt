package com.pocketforge.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pocketforge.app.R
import com.pocketforge.app.core.crash.CrashReporter
import com.pocketforge.app.core.designsystem.ForceLtr
import com.pocketforge.app.core.designsystem.PfShapes
import com.pocketforge.app.core.designsystem.PfType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shows the newest locally-saved crash report (if any) with Copy / Share / Dismiss.
 * Spec §40 companion: makes on-device crashes reportable without adb.
 */
@Composable
fun CrashReportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var reportFile by remember { mutableStateOf<File?>(null) }
    var traceText by remember { mutableStateOf<String?>(null) }
    var showFull by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val latest = withContext(Dispatchers.IO) { CrashReporter.pending(context).lastOrNull() }
        if (latest != null) {
            reportFile = latest
            traceText = withContext(Dispatchers.IO) { CrashReporter.readReport(latest) }
        }
    }

    val trace = traceText
    if (reportFile != null && trace != null) {
        Card(
            modifier = modifier.fillMaxWidth(),
            shape = PfShapes.card,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
            ),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.BugReport, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(stringResource(R.string.crash_banner_title), style = MaterialTheme.typography.titleSmall)
                }
                Text(stringResource(R.string.crash_banner_body), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        CrashReporter.copyToClipboard(context, trace)
                    }) { Text(stringResource(R.string.action_copy)) }
                    TextButton(onClick = { CrashReporter.share(context, trace) }) {
                        Text(stringResource(R.string.action_send))
                    }
                    TextButton(onClick = { showFull = true }) {
                        Text(stringResource(R.string.crash_banner_view))
                    }
                    TextButton(onClick = {
                        CrashReporter.clear(context)
                        reportFile = null
                        traceText = null
                    }) { Text(stringResource(R.string.action_dismiss)) }
                }
            }
        }
    }

    if (showFull && trace != null) {
        AlertDialog(
            onDismissRequest = { showFull = false },
            confirmButton = {
                TextButton(onClick = {
                    CrashReporter.copyToClipboard(context, trace)
                }) { Text(stringResource(R.string.action_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { showFull = false }) { Text(stringResource(R.string.action_dismiss)) }
            },
            title = { Text(reportFile?.name ?: "", style = MaterialTheme.typography.titleSmall) },
            text = {
                ForceLtr {
                    Text(
                        trace,
                        style = PfType.codeStyle(11f),
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            },
        )
    }
}
