// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.data.UserSettings
import br.dev.jeronimo.silvertape.model.ModelStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    modelStore: ModelStore,
    onUpdateSettings: ((UserSettings) -> UserSettings) -> Unit,
    onClearDigestHistory: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val downloadState by modelStore.state.collectAsState()
    var lookbackExpanded by remember { mutableStateOf(false) }
    var showAcknowledgements by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showMeteredConfirm by remember { mutableStateOf(false) }
    var downloadError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.nav_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text(stringResource(R.string.settings_ai_section), style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_force_self_hosted), modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.forceSelfHostedEngine,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(forceSelfHostedEngine = checked) } },
                    )
                }
            }

            item {
                if (downloadState.isDownloading) {
                    val frac = if (downloadState.totalBytes > 0) {
                        downloadState.bytesDownloaded.toFloat() / downloadState.totalBytes.toFloat()
                    } else {
                        0f
                    }
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                }
                downloadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!downloadState.isReady) {
                        Button(
                            onClick = {
                                if (modelStore.isNetworkMetered()) {
                                    showMeteredConfirm = true
                                } else {
                                    scope.launch {
                                        runCatching {
                                            modelStore.downloadModel(ModelStore.DEFAULT_MODEL_URL, null)
                                        }.onFailure { downloadError = it.message }
                                    }
                                }
                            },
                            enabled = !downloadState.isDownloading,
                        ) {
                            Text(stringResource(R.string.settings_download_model))
                        }
                    } else {
                        OutlinedButton(onClick = { modelStore.deleteModel() }) {
                            Text(stringResource(R.string.settings_delete_model))
                        }
                    }
                }
            }

            item {
                HorizontalDivider()
                Text(stringResource(R.string.settings_digest_section), style = MaterialTheme.typography.titleMedium)
                ExposedDropdownMenuBox(
                    expanded = lookbackExpanded,
                    onExpandedChange = { lookbackExpanded = !lookbackExpanded },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    OutlinedTextField(
                        value = "${settings.lookbackHours}h",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.settings_lookback)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = lookbackExpanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = lookbackExpanded,
                        onDismissRequest = { lookbackExpanded = false },
                    ) {
                        listOf(12, 24, 48, 168).forEach { hours ->
                            DropdownMenuItem(
                                text = { Text("${hours}h") },
                                onClick = {
                                    onUpdateSettings { it.copy(lookbackHours = hours) }
                                    lookbackExpanded = false
                                },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_include_boosts), modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.includeBoosts,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(includeBoosts = checked) } },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_include_cw_body), modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.includeCwBody,
                        onCheckedChange = { checked -> onUpdateSettings { it.copy(includeCwBody = checked) } },
                    )
                }

                OutlinedButton(
                    onClick = onClearDigestHistory,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(stringResource(R.string.settings_clear_history))
                }
            }

            item {
                HorizontalDivider()
                Text(stringResource(R.string.settings_about_section), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_about_summary), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.settings_ugc_contact), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { showAcknowledgements = true }) {
                        Text(stringResource(R.string.settings_acknowledgements))
                    }
                    OutlinedButton(onClick = { showPrivacy = true }) {
                        Text(stringResource(R.string.settings_privacy))
                    }
                }
            }
        }
    }

    if (showMeteredConfirm) {
        AlertDialog(
            onDismissRequest = { showMeteredConfirm = false },
            title = { Text(stringResource(R.string.settings_download_model)) },
            text = { Text(stringResource(R.string.settings_metered_warning)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMeteredConfirm = false
                        scope.launch {
                            runCatching {
                                modelStore.downloadModel(ModelStore.DEFAULT_MODEL_URL, null)
                            }.onFailure { downloadError = it.message }
                        }
                    },
                ) { Text(stringResource(R.string.settings_download_model)) }
            },
            dismissButton = {
                TextButton(onClick = { showMeteredConfirm = false }) { Text(stringResource(R.string.accounts_cancel)) }
            },
        )
    }

    if (showAcknowledgements) {
        AlertDialog(
            onDismissRequest = { showAcknowledgements = false },
            title = { Text(stringResource(R.string.settings_acknowledgements)) },
            text = {
                Text(
                    "• Kotlin & kotlinx (Apache-2.0)\n" +
                        "• AndroidX Core, Activity, Browser, Compose, Room (Apache-2.0)\n" +
                        "• OkHttp (Apache-2.0)\n" +
                        "• Coil (Apache-2.0)\n" +
                        "• llama.cpp (MIT)\n" +
                        "• Qwen3-1.7B / Qwen2.5-1.5B-Instruct (Apache-2.0)",
                )
            },
            confirmButton = {
                TextButton(onClick = { showAcknowledgements = false }) { Text("OK") }
            },
        )
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(stringResource(R.string.settings_privacy)) },
            text = { Text(stringResource(R.string.settings_privacy_body)) },
            confirmButton = {
                TextButton(onClick = { showPrivacy = false }) { Text("OK") }
            },
        )
    }
}
