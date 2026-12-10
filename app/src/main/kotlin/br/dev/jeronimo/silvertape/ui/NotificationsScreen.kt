// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import br.dev.jeronimo.silvertape.fediverse.NotificationItem

@Composable
fun NotificationsScreen(
    context: AccountContext,
    backend: FediverseBackend,
    onOpenThread: (String) -> Unit,
    onOpenProfile: (Account) -> Unit,
    modifier: Modifier = Modifier,
) {
    var items by remember { mutableStateOf<List<NotificationItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    LaunchedEffect(context.key) {
        isLoading = true
        runCatching { backend.fetchNotifications(context).items }
            .onSuccess { items = it }
        isLoading = false
    }

    if (isLoading) {
        Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
        }
    } else if (items.isEmpty()) {
        Column(modifier = modifier.fillMaxSize().padding(24.dp)) {
            Text(stringResource(R.string.notifications_empty), style = MaterialTheme.typography.titleMedium)
        }
    } else {
        LazyColumn(modifier = modifier.fillMaxSize()) {
            items(items, key = { it.id }) { notif ->
                ListItem(
                    modifier = Modifier.clickable {
                        val st = notif.status
                        if (st != null) {
                            onOpenThread(st.id)
                        } else {
                            notif.account?.let(onOpenProfile)
                        }
                    },
                    headlineContent = {
                        val acct = notif.account
                        val name = acct?.displayName?.ifBlank { acct.acct } ?: "Someone"
                        Text("$name · ${notif.type}")
                    },
                    supportingContent = {
                        notif.status?.let { st ->
                            Text(HtmlContentConverter.toPlainText(st.content), maxLines = 2)
                        }
                    },
                )
            }
        }
    }
}
