// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import br.dev.jeronimo.silvertape.auth.AccountStore
import br.dev.jeronimo.silvertape.auth.OAuthCoordinator
import br.dev.jeronimo.silvertape.fediverse.MastodonApiBackend
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var accountStore: AccountStore
    private lateinit var oauthCoordinator: OAuthCoordinator
    private val snackbarHostState = SnackbarHostState()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accountStore = AccountStore(applicationContext)
        oauthCoordinator = OAuthCoordinator(
            backend = MastodonApiBackend(),
            accountStore = accountStore,
        )

        intent?.data?.let { uri ->
            lifecycleScope.launch {
                runCatching { oauthCoordinator.handleRedirect(uri) }
                    .onFailure { snackbarHostState.showSnackbar(it.message ?: "OAuth error") }
            }
        }

        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                val accounts by accountStore.accounts.collectAsState()
                val activeAccount by accountStore.activeAccount.collectAsState()
                val scope = rememberCoroutineScope()
                var showAccountMenu by remember { mutableStateOf(false) }
                var showAddDialog by remember { mutableStateOf(false) }
                var instanceInput by remember { mutableStateOf("") }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    activeAccount?.let { "@${it.handle}" }
                                        ?: stringResource(R.string.digest_title),
                                )
                            },
                            actions = {
                                Box {
                                    IconButton(onClick = { showAccountMenu = true }) {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountCircle,
                                            contentDescription = stringResource(R.string.accounts_switch),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showAccountMenu,
                                        onDismissRequest = { showAccountMenu = false },
                                    ) {
                                        accounts.forEach { account ->
                                            DropdownMenuItem(
                                                text = { Text("@${account.handle}") },
                                                onClick = {
                                                    showAccountMenu = false
                                                    scope.launch { accountStore.switchActive(account.key) }
                                                },
                                                trailingIcon = {
                                                    IconButton(
                                                        onClick = {
                                                            showAccountMenu = false
                                                            scope.launch { oauthCoordinator.removeAccount(account.key) }
                                                        },
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Delete,
                                                            contentDescription = stringResource(R.string.accounts_remove),
                                                        )
                                                    }
                                                },
                                            )
                                        }
                                        if (accounts.isNotEmpty()) {
                                            HorizontalDivider()
                                        }
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.accounts_add)) },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Add,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                showAccountMenu = false
                                                showAddDialog = true
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val current = activeAccount
                        if (current == null) {
                            Text(
                                text = stringResource(R.string.accounts_none),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Button(onClick = { showAddDialog = true }) {
                                Text(stringResource(R.string.accounts_add))
                            }
                        } else if (current.needsRelogin) {
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.accounts_needs_relogin),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                runCatching {
                                                    oauthCoordinator.startLogin(this@MainActivity, current.serverHost)
                                                }.onFailure {
                                                    snackbarHostState.showSnackbar(it.message ?: "Login error")
                                                }
                                            }
                                        },
                                    ) {
                                        Text(stringResource(R.string.accounts_relogin))
                                    }
                                }
                            }
                        }

                        Text(
                            text = stringResource(R.string.ai_disclosure),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (showAddDialog) {
                        AlertDialog(
                            onDismissRequest = { showAddDialog = false },
                            title = { Text(stringResource(R.string.accounts_add)) },
                            text = {
                                OutlinedTextField(
                                    value = instanceInput,
                                    onValueChange = { instanceInput = it },
                                    label = { Text(stringResource(R.string.accounts_instance_hint)) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        val host = instanceInput
                                        showAddDialog = false
                                        instanceInput = ""
                                        scope.launch {
                                            runCatching {
                                                oauthCoordinator.startLogin(this@MainActivity, host)
                                            }.onFailure {
                                                snackbarHostState.showSnackbar(it.message ?: "Login error")
                                            }
                                        }
                                    },
                                ) {
                                    Text(stringResource(R.string.accounts_sign_in))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showAddDialog = false }) {
                                    Text(stringResource(R.string.accounts_cancel))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { uri ->
            lifecycleScope.launch {
                runCatching { oauthCoordinator.handleRedirect(uri) }
                    .onFailure { snackbarHostState.showSnackbar(it.message ?: "OAuth error") }
            }
        }
    }
}
