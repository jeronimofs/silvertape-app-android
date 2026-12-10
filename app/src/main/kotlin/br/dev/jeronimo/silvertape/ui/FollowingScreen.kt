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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import br.dev.jeronimo.silvertape.R
import br.dev.jeronimo.silvertape.summarization.EvaluatedAccount
import coil3.compose.AsyncImage

enum class FollowingFilter {
    ALL,
    SUMMARIZED,
    NOT_SUMMARIZED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FollowingScreen(
    accounts: List<EvaluatedAccount>,
    isLoading: Boolean,
    onToggleManualExclusion: (accountId: String, exclude: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(FollowingFilter.ALL) }
    var selectedAccount by remember { mutableStateOf<EvaluatedAccount?>(null) }

    val filtered = remember(accounts, filter) {
        when (filter) {
            FollowingFilter.ALL -> accounts
            FollowingFilter.SUMMARIZED -> accounts.filter { it.isEligible }
            FollowingFilter.NOT_SUMMARIZED -> accounts.filter { !it.isEligible }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            val options = listOf(
                FollowingFilter.ALL to R.string.following_filter_all,
                FollowingFilter.SUMMARIZED to R.string.following_filter_summarized,
                FollowingFilter.NOT_SUMMARIZED to R.string.following_filter_not_summarized,
            )
            options.forEachIndexed { idx, (value, labelRes) ->
                SegmentedButton(
                    selected = filter == value,
                    onClick = { filter = value },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                ) {
                    Text(stringResource(labelRes))
                }
            }
        }

        if (isLoading) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(filtered, key = { it.account.id }) { item ->
                    val excluded = !item.isEligible
                    ListItem(
                        modifier = Modifier.clickable { selectedAccount = item },
                        leadingContent = {
                            AsyncImage(
                                model = item.account.avatarUrl,
                                contentDescription = item.account.displayName,
                                modifier = Modifier.size(40.dp),
                            )
                        },
                        headlineContent = {
                            Text(
                                text = item.account.displayName,
                                color = if (excluded) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        supportingContent = {
                            Column {
                                Text("@${item.account.acct}")
                                if (excluded) {
                                    Text(
                                        text = item.exclusionReason ?: stringResource(R.string.following_not_summarized),
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            if (excluded) {
                                Icon(
                                    imageVector = Icons.Outlined.Warning,
                                    contentDescription = stringResource(R.string.following_not_summarized),
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    selectedAccount?.let { item ->
        ModalBottomSheet(onDismissRequest = { selectedAccount = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = item.account.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (!item.isEligible) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text("@${item.account.acct}", style = MaterialTheme.typography.bodyMedium)

                if (!item.optOut.eligible) {
                    Text(
                        text = item.exclusionReason ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    item.optOut.matchedText?.let { excerpt ->
                        Text(
                            text = stringResource(R.string.following_matched_excerpt, excerpt),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.following_manual_exclude))
                        Switch(
                            checked = item.isManuallyExcluded,
                            onCheckedChange = { checked ->
                                onToggleManualExclusion(item.account.id, checked)
                                selectedAccount = null
                            },
                        )
                    }
                }
            }
        }
    }
}
