// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import br.dev.jeronimo.silvertape.content.HtmlContentConverter
import br.dev.jeronimo.silvertape.fediverse.Account
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import br.dev.jeronimo.silvertape.fediverse.Status
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(
    context: AccountContext,
    backend: FediverseBackend,
    statusId: String,
    onBack: () -> Unit,
    onOpenProfile: (Account) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf<List<Status>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var unavailableMessage by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<Status?>(null) }
    var reportComment by remember { mutableStateOf("") }

    LaunchedEffect(statusId) {
        isLoading = true
        unavailableMessage = null
        runCatching {
            val target = backend.fetchStatus(context, statusId)
            val ctx = backend.fetchStatusContext(context, statusId)
            ctx.ancestors + target + ctx.descendants
        }.onSuccess {
            statuses = it
        }.onFailure {
            unavailableMessage = it.message
        }
        isLoading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.thread_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.nav_back))
                    }
                },
            )
        },
    ) { innerPadding ->
        if (isLoading) {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
            }
        } else if (unavailableMessage != null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.thread_unavailable), style = MaterialTheme.typography.titleMedium)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                items(statuses, key = { it.id }) { status ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            status.account?.let { author ->
                                Text(
                                    text = "${author.displayName.ifBlank { author.username }} (@${author.acct})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { onOpenProfile(author) },
                                )
                            }
                            if (status.spoilerText.isNotBlank()) {
                                Text(
                                    text = "CW: ${status.spoilerText}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Text(
                                text = HtmlContentConverter.toPlainText(status.content),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val updated = backend.favouriteStatus(context, status.id, status.favourited != true)
                                                statuses = statuses.map { if (it.id == updated.id) updated else it }
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.FavoriteBorder, contentDescription = stringResource(R.string.action_favourite))
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val updated = backend.reblogStatus(context, status.id, status.reblogged != true)
                                                statuses = statuses.map { if (it.id == updated.id) updated else it }
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_boost))
                                }
                                IconButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val updated = backend.bookmarkStatus(context, status.id, status.bookmarked != true)
                                                statuses = statuses.map { if (it.id == updated.id) updated else it }
                                            }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Star, contentDescription = stringResource(R.string.action_bookmark))
                                }
                                IconButton(onClick = { reportTarget = status }) {
                                    Icon(Icons.Outlined.Warning, contentDescription = stringResource(R.string.action_report))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reportTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reportTarget = null },
            title = { Text(stringResource(R.string.action_report)) },
            text = {
                OutlinedTextField(
                    value = reportComment,
                    onValueChange = { reportComment = it },
                    label = { Text(stringResource(R.string.report_reason_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val acctId = target.account?.id
                        val comment = reportComment
                        reportTarget = null
                        reportComment = ""
                        if (acctId != null) {
                            scope.launch {
                                runCatching {
                                    backend.reportAccount(context, acctId, listOf(target.id), comment)
                                }
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.action_report))
                }
            },
            dismissButton = {
                TextButton(onClick = { reportTarget = null }) {
                    Text(stringResource(R.string.accounts_cancel))
                }
            },
        )
    }
}
