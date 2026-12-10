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
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import br.dev.jeronimo.silvertape.content.OptOutMatcher
import br.dev.jeronimo.silvertape.data.AccountMarkerEntity
import br.dev.jeronimo.silvertape.data.AppSettingsStore
import br.dev.jeronimo.silvertape.data.BackendDigestDataSource
import br.dev.jeronimo.silvertape.data.DigestItemEntity
import br.dev.jeronimo.silvertape.data.ManualExclusionEntity
import br.dev.jeronimo.silvertape.data.SilverTapeDatabase
import br.dev.jeronimo.silvertape.fediverse.Account
import br.dev.jeronimo.silvertape.fediverse.FediverseApiException
import br.dev.jeronimo.silvertape.fediverse.MastodonApiBackend
import br.dev.jeronimo.silvertape.model.ModelStore
import br.dev.jeronimo.silvertape.summarization.DigestPipeline
import br.dev.jeronimo.silvertape.summarization.DigestPipelineConfig
import br.dev.jeronimo.silvertape.summarization.DigestProgress
import br.dev.jeronimo.silvertape.summarization.EvaluatedAccount
import br.dev.jeronimo.silvertape.summarization.MockSummarizationEngine
import br.dev.jeronimo.silvertape.ui.ComposeScreen
import br.dev.jeronimo.silvertape.ui.DigestScreen
import br.dev.jeronimo.silvertape.ui.FollowingScreen
import br.dev.jeronimo.silvertape.ui.NotificationsScreen
import br.dev.jeronimo.silvertape.ui.ProfileScreen
import br.dev.jeronimo.silvertape.ui.SearchScreen
import br.dev.jeronimo.silvertape.ui.SettingsScreen
import br.dev.jeronimo.silvertape.ui.ThreadScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var accountStore: AccountStore
    private lateinit var oauthCoordinator: OAuthCoordinator
    private lateinit var database: SilverTapeDatabase
    private lateinit var optOutMatcher: OptOutMatcher
    private lateinit var settingsStore: AppSettingsStore
    private lateinit var modelStore: ModelStore
    private val backend = MastodonApiBackend()
    private val snackbarHostState = SnackbarHostState()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        accountStore = AccountStore(applicationContext)
        oauthCoordinator = OAuthCoordinator(backend = backend, accountStore = accountStore)
        database = SilverTapeDatabase.get(applicationContext)
        settingsStore = AppSettingsStore(applicationContext)
        modelStore = ModelStore(applicationContext)
        val patternsJson = assets.open("OptOutPatterns.json").bufferedReader().use { it.readText() }
        optOutMatcher = OptOutMatcher.fromJson(patternsJson)

        lifecycleScope.launch {
            val cutoff = System.currentTimeMillis() - (settingsStore.settings.value.retentionDays * 86_400_000L)
            database.digestDao().deleteExpiredDigests(cutoff)
        }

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
                val userSettings by settingsStore.settings.collectAsState()
                val scope = rememberCoroutineScope()
                var selectedTab by remember { mutableIntStateOf(0) }
                var showAccountMenu by remember { mutableStateOf(false) }
                var showAddDialog by remember { mutableStateOf(false) }
                var instanceInput by remember { mutableStateOf("") }
                var openThreadStatusId by remember { mutableStateOf<String?>(null) }
                var openProfileAccount by remember { mutableStateOf<Account?>(null) }
                var showCompose by remember { mutableStateOf(false) }
                var showSettings by remember { mutableStateOf(false) }

                var isRunningDigest by remember { mutableStateOf(false) }
                var digestProgress by remember { mutableStateOf<DigestProgress?>(null) }
                var activeDigestJob by remember { mutableStateOf<Job?>(null) }

                var evaluatedFollowing by remember { mutableStateOf<List<EvaluatedAccount>>(emptyList()) }
                var isLoadingFollowing by remember { mutableStateOf(false) }

                val digestItemsFlow = remember(activeAccount?.key) {
                    val acct = activeAccount
                    if (acct == null) {
                        flowOf(emptyList())
                    } else {
                        database.digestDao().observeDigests(acct.serverHost, acct.accountId)
                    }
                }
                val digestItems by digestItemsFlow.collectAsState(initial = emptyList())

                fun refreshFollowing() {
                    val current = activeAccount ?: return
                    scope.launch {
                        isLoadingFollowing = true
                        runCatching {
                            val ds = BackendDigestDataSource(current, backend, database.digestDao())
                            val pipeline = DigestPipeline(optOutMatcher, MockSummarizationEngine())
                            evaluatedFollowing = pipeline.evaluateFollowing(ds)
                        }.onFailure { err ->
                            if (err is FediverseApiException.Unauthorized) {
                                accountStore.markNeedsRelogin(current.key)
                            }
                            snackbarHostState.showSnackbar(err.message ?: "Error loading following")
                        }
                        isLoadingFollowing = false
                    }
                }

                fun runCatchMeUp() {
                    val current = activeAccount ?: return
                    if (isRunningDigest) return
                    activeDigestJob = scope.launch {
                        isRunningDigest = true
                        digestProgress = null
                        try {
                            val ds = BackendDigestDataSource(current, backend, database.digestDao())
                            val pipeline = DigestPipeline(optOutMatcher, MockSummarizationEngine())
                            val lang = Locale.getDefault().toLanguageTag()
                            pipeline.run(
                                dataSource = ds,
                                config = DigestPipelineConfig(
                                    languageTag = lang,
                                    lookbackHours = userSettings.lookbackHours,
                                    includeBoosts = userSettings.includeBoosts,
                                    includeCwBody = userSettings.includeCwBody,
                                ),
                                onProgress = { digestProgress = it },
                                onItemProduced = { item ->
                                    val now = System.currentTimeMillis()
                                    database.digestDao().insertDigest(
                                        DigestItemEntity(
                                            serverHost = current.serverHost,
                                            accountId = current.accountId,
                                            clusterId = item.clusterId,
                                            summaryText = item.summaryText,
                                            engineId = item.engineId.name,
                                            languageTag = item.languageTag,
                                            authorNamesJoined = item.authorNames.joinToString(", "),
                                            statusIdsJoined = item.statusIds.joinToString(","),
                                            newestPostEpochMs = item.newestPostEpochMs,
                                            createdAtEpochMs = now,
                                        ),
                                    )
                                    for ((authorId, maxStatusId) in item.maxStatusIdByAuthor) {
                                        database.digestDao().upsertMarker(
                                            AccountMarkerEntity(
                                                serverHost = current.serverHost,
                                                accountId = current.accountId,
                                                followedAccountId = authorId,
                                                lastSeenStatusId = maxStatusId,
                                                lastCheckedAtEpochMs = now,
                                            ),
                                        )
                                    }
                                },
                            )
                        } catch (err: Throwable) {
                            if (err is FediverseApiException.Unauthorized) {
                                accountStore.markNeedsRelogin(current.key)
                            }
                            if (err !is kotlinx.coroutines.CancellationException) {
                                snackbarHostState.showSnackbar(err.message ?: "Digest error")
                            }
                        } finally {
                            isRunningDigest = false
                            digestProgress = null
                        }
                    }
                }

                LaunchedEffect(selectedTab, activeAccount?.key) {
                    if (selectedTab == 1 && activeAccount != null) {
                        refreshFollowing()
                    }
                }

                val currentAccount = activeAccount
                val prof = openProfileAccount
                val threadId = openThreadStatusId
                if (showSettings) {
                    SettingsScreen(
                        settings = userSettings,
                        modelStore = modelStore,
                        onUpdateSettings = { settingsStore.update(it) },
                        onClearDigestHistory = {
                            currentAccount?.let { acct ->
                                scope.launch {
                                    database.digestDao().clearDigestsForAccount(acct.serverHost, acct.accountId)
                                }
                            }
                        },
                        onBack = { showSettings = false },
                    )
                } else if (currentAccount != null && showCompose) {
                    ComposeScreen(
                        context = currentAccount,
                        backend = backend,
                        dao = database.digestDao(),
                        onDone = { showCompose = false },
                        onBack = { showCompose = false },
                    )
                } else if (currentAccount != null && prof != null) {
                    ProfileScreen(
                        context = currentAccount,
                        backend = backend,
                        account = prof,
                        onBack = { openProfileAccount = null },
                    )
                } else if (currentAccount != null && threadId != null) {
                    ThreadScreen(
                        context = currentAccount,
                        backend = backend,
                        statusId = threadId,
                        onBack = { openThreadStatusId = null },
                        onOpenProfile = { openProfileAccount = it },
                    )
                } else {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    floatingActionButton = {
                        if (currentAccount != null && !currentAccount.needsRelogin) {
                            FloatingActionButton(onClick = { showCompose = true }) {
                                Icon(Icons.Outlined.Edit, contentDescription = stringResource(R.string.compose_title))
                            }
                        }
                    },
                    topBar = {
                        TopAppBar(
                            title = {
                                val title = when (selectedTab) {
                                    0 -> stringResource(R.string.digest_title)
                                    1 -> stringResource(R.string.following_title)
                                    2 -> stringResource(R.string.notifications_title)
                                    else -> stringResource(R.string.search_title)
                                }
                                Text(activeAccount?.let { "$title · @${it.handle}" } ?: title)
                            },
                            actions = {
                                if (activeAccount != null && selectedTab == 0) {
                                    IconButton(onClick = { runCatchMeUp() }, enabled = !isRunningDigest) {
                                        Icon(
                                            imageVector = Icons.Outlined.Refresh,
                                            contentDescription = stringResource(R.string.digest_catch_up),
                                        )
                                    }
                                }
                                IconButton(onClick = { showSettings = true }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = stringResource(R.string.settings_title),
                                    )
                                }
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
                                                            scope.launch {
                                                                database.digestDao().clearDigestsForAccount(
                                                                    account.serverHost,
                                                                    account.accountId,
                                                                )
                                                                oauthCoordinator.removeAccount(account.key)
                                                            }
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
                                                Icon(Icons.Outlined.Add, contentDescription = null)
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
                    bottomBar = {
                        if (activeAccount != null) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = selectedTab == 0,
                                    onClick = { selectedTab = 0 },
                                    icon = { Icon(Icons.Outlined.Home, contentDescription = null) },
                                    label = { Text(stringResource(R.string.digest_title)) },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 1,
                                    onClick = { selectedTab = 1 },
                                    icon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                                    label = { Text(stringResource(R.string.following_title)) },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 2,
                                    onClick = { selectedTab = 2 },
                                    icon = { Icon(Icons.Outlined.Notifications, contentDescription = null) },
                                    label = { Text(stringResource(R.string.notifications_title)) },
                                )
                                NavigationBarItem(
                                    selected = selectedTab == 3,
                                    onClick = { selectedTab = 3 },
                                    icon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                                    label = { Text(stringResource(R.string.search_title)) },
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    val current = activeAccount
                    if (current == null) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.accounts_none),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Button(onClick = { showAddDialog = true }) {
                                Text(stringResource(R.string.accounts_add))
                            }
                        }
                    } else if (current.needsRelogin) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(16.dp),
                        ) {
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
                    } else {
                        when (selectedTab) {
                            0 -> DigestScreen(
                                items = digestItems,
                                isRunning = isRunningDigest,
                                progress = digestProgress,
                                onCatchMeUp = { runCatchMeUp() },
                                onCancel = { activeDigestJob?.cancel() },
                                onOpenDigestItem = { item ->
                                    openThreadStatusId = item.statusIdsJoined.split(',').firstOrNull { it.isNotBlank() }
                                },
                                modifier = Modifier.padding(innerPadding),
                            )
                            1 -> FollowingScreen(
                                accounts = evaluatedFollowing,
                                isLoading = isLoadingFollowing,
                                onToggleManualExclusion = { followedId, exclude ->
                                    scope.launch {
                                        if (exclude) {
                                            database.digestDao().addManualExclusion(
                                                ManualExclusionEntity(current.serverHost, current.accountId, followedId),
                                            )
                                        } else {
                                            database.digestDao().removeManualExclusion(
                                                current.serverHost,
                                                current.accountId,
                                                followedId,
                                            )
                                        }
                                        refreshFollowing()
                                    }
                                },
                                modifier = Modifier.padding(innerPadding),
                            )
                            2 -> NotificationsScreen(
                                context = current,
                                backend = backend,
                                onOpenThread = { openThreadStatusId = it },
                                onOpenProfile = { openProfileAccount = it },
                                modifier = Modifier.padding(innerPadding),
                            )
                            else -> SearchScreen(
                                context = current,
                                backend = backend,
                                onOpenThread = { openThreadStatusId = it },
                                onOpenProfile = { openProfileAccount = it },
                                modifier = Modifier.padding(innerPadding),
                            )
                        }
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
