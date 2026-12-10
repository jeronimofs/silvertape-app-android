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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.content.HtmlContentConverter
import br.dev.jeronimo.silvertape.fediverse.Account
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    context: AccountContext,
    backend: FediverseBackend,
    account: Account,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val domain = account.acct.substringAfter('@', missingDelimiterValue = "")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(account.displayName.ifBlank { account.username }) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(
                        model = account.avatar,
                        contentDescription = account.displayName,
                        modifier = Modifier.size(64.dp),
                    )
                    Column {
                        Text(account.displayName.ifBlank { account.username }, style = MaterialTheme.typography.titleLarge)
                        Text("@${account.acct}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                Text(HtmlContentConverter.toPlainText(account.note.orEmpty()), style = MaterialTheme.typography.bodyMedium)
            }

            items(account.fields) { field ->
                HorizontalDivider()
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(HtmlContentConverter.toPlainText(field.name), style = MaterialTheme.typography.labelMedium)
                    Text(HtmlContentConverter.toPlainText(field.value), style = MaterialTheme.typography.bodyMedium)
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(onClick = { scope.launch { runCatching { backend.followAccount(context, account.id, true) } } }) {
                        Text(stringResource(R.string.action_follow))
                    }
                    OutlinedButton(onClick = { scope.launch { runCatching { backend.muteAccount(context, account.id, true) } } }) {
                        Text(stringResource(R.string.action_mute))
                    }
                    OutlinedButton(onClick = { scope.launch { runCatching { backend.blockAccount(context, account.id, true) } } }) {
                        Text(stringResource(R.string.action_block))
                    }
                }
                if (domain.isNotBlank()) {
                    OutlinedButton(
                        onClick = { scope.launch { runCatching { backend.blockDomain(context, domain, true) } } },
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        Text(stringResource(R.string.action_block_domain, domain))
                    }
                }
            }
        }
    }
}
