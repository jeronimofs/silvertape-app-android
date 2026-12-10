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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.data.DigestItemEntity
import br.dev.jeronimo.silvertape.summarization.DigestProgress

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DigestScreen(
    items: List<DigestItemEntity>,
    isRunning: Boolean,
    progress: DigestProgress?,
    onCatchMeUp: () -> Unit,
    onCancel: () -> Unit,
    onOpenDigestItem: (DigestItemEntity) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
    ) {
        if (isRunning) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (progress != null && progress.total > 0) {
                    LinearProgressIndicator(
                        progress = { progress.completed.toFloat() / progress.total.toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = progress?.phase ?: stringResource(R.string.digest_running),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.accounts_cancel))
                    }
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = isRunning,
            onRefresh = onCatchMeUp,
            modifier = Modifier.weight(1f),
        ) {
            if (items.isEmpty() && !isRunning) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.digest_empty),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Button(onClick = onCatchMeUp) {
                        Text(stringResource(R.string.digest_catch_up))
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(items, key = { it.clusterId }) { item ->
                        val postCount = item.statusIdsJoined.split(',').count { it.isNotBlank() }
                        Card(
                            onClick = { onOpenDigestItem(item) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            ListItem(
                                headlineContent = { Text(item.summaryText) },
                                supportingContent = {
                                    Text("${item.authorNamesJoined} · $postCount post(s)")
                                },
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.ai_disclosure),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}
