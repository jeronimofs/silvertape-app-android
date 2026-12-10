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
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.content.HtmlContentConverter
import br.dev.jeronimo.silvertape.fediverse.Account
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.FediverseBackend
import br.dev.jeronimo.silvertape.fediverse.SearchResults
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(
    context: AccountContext,
    backend: FediverseBackend,
    onOpenThread: (String) -> Unit,
    onOpenProfile: (Account) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<SearchResults?>(null) }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    scope.launch {
                        runCatching { backend.search(context, query, resolve = true) }
                            .onSuccess { results = it }
                    }
                },
                enabled = query.isNotBlank(),
            ) {
                Text(stringResource(R.string.search_title))
            }
        }

        results?.let { res ->
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (res.accounts.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.search_accounts), style = MaterialTheme.typography.titleSmall)
                    }
                    items(res.accounts, key = { "a-${it.id}" }) { account ->
                        ListItem(
                            modifier = Modifier.clickable { onOpenProfile(account) },
                            headlineContent = { Text(account.displayName.ifBlank { account.username }) },
                            supportingContent = { Text("@${account.acct}") },
                        )
                    }
                }
                if (res.statuses.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.search_posts), style = MaterialTheme.typography.titleSmall)
                    }
                    items(res.statuses, key = { "s-${it.id}" }) { status ->
                        ListItem(
                            modifier = Modifier.clickable { onOpenThread(status.id) },
                            headlineContent = { Text(HtmlContentConverter.toPlainText(status.content), maxLines = 3) },
                            supportingContent = { Text("@${status.account?.acct ?: ""}") },
                        )
                    }
                }
                if (res.hashtags.isNotEmpty()) {
                    item {
                        Text(stringResource(R.string.search_hashtags), style = MaterialTheme.typography.titleSmall)
                    }
                    items(res.hashtags, key = { "h-${it.name}" }) { tag ->
                        ListItem(headlineContent = { Text("#${tag.name}") })
                    }
                }
            }
        }
    }
}
