// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.auth

import android.content.Context
import br.dev.jeronimo.silvertape.fediverse.AccountContext
import br.dev.jeronimo.silvertape.fediverse.AccountKey
import br.dev.jeronimo.silvertape.fediverse.InstanceConfigSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
private data class StoredAccountRecord(
    val serverHost: String,
    val accountId: String,
    val encryptedAccessToken: String,
    val clientId: String,
    val encryptedClientSecret: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val instanceConfig: InstanceConfigSnapshot = InstanceConfigSnapshot(),
    val lastVerifiedAtEpochMs: Long = 0L,
    val needsRelogin: Boolean = false,
)

@Serializable
private data class StoredServerApp(
    val serverHost: String,
    val clientId: String,
    val encryptedClientSecret: String,
)

@Serializable
private data class AccountStoreSnapshot(
    val activeKey: AccountKey? = null,
    val accounts: List<StoredAccountRecord> = emptyList(),
    val serverApps: List<StoredServerApp> = emptyList(),
)

/**
 * Multi-account store keyed by (serverHost, accountId).
 * Secrets are encrypted via [KeystoreTokenVault] and metadata is written to noBackupFilesDir.
 */
class AccountStore(
    context: Context,
    private val vault: KeystoreTokenVault = KeystoreTokenVault(),
) {
    private val storeFile = File(context.noBackupFilesDir, "accounts_v1.json")
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val _accounts = MutableStateFlow<List<AccountContext>>(emptyList())
    val accounts: StateFlow<List<AccountContext>> = _accounts.asStateFlow()

    private val _activeAccount = MutableStateFlow<AccountContext?>(null)
    val activeAccount: StateFlow<AccountContext?> = _activeAccount.asStateFlow()

    private var snapshot: AccountStoreSnapshot = loadFromDisk()

    init {
        publishSnapshot()
    }

    suspend fun getCachedServerApp(host: String): Pair<String, String>? = mutex.withLock {
        val found = snapshot.serverApps.firstOrNull { it.serverHost == host } ?: return@withLock null
        found.clientId to vault.decrypt(found.encryptedClientSecret)
    }

    suspend fun cacheServerApp(host: String, clientId: String, clientSecret: String) = mutex.withLock {
        val updatedApps = snapshot.serverApps.filterNot { it.serverHost == host } + StoredServerApp(
            serverHost = host,
            clientId = clientId,
            encryptedClientSecret = vault.encrypt(clientSecret),
        )
        snapshot = snapshot.copy(serverApps = updatedApps)
        saveToDisk()
    }

    suspend fun upsertAccount(account: AccountContext, setActive: Boolean = true) = mutex.withLock {
        val record = StoredAccountRecord(
            serverHost = account.serverHost,
            accountId = account.accountId,
            encryptedAccessToken = vault.encrypt(account.accessToken),
            clientId = account.clientId,
            encryptedClientSecret = vault.encrypt(account.clientSecret),
            handle = account.handle,
            displayName = account.displayName,
            avatarUrl = account.avatarUrl,
            instanceConfig = account.instanceConfig,
            lastVerifiedAtEpochMs = account.lastVerifiedAtEpochMs,
            needsRelogin = account.needsRelogin,
        )
        val remaining = snapshot.accounts.filterNot {
            it.serverHost == account.serverHost && it.accountId == account.accountId
        }
        val nextActive = if (setActive || snapshot.activeKey == null) account.key else snapshot.activeKey
        snapshot = snapshot.copy(
            activeKey = nextActive,
            accounts = remaining + record,
        )
        saveToDisk()
        publishSnapshot()
    }

    suspend fun switchActive(key: AccountKey) = mutex.withLock {
        if (snapshot.accounts.any { it.serverHost == key.serverHost && it.accountId == key.accountId }) {
            snapshot = snapshot.copy(activeKey = key)
            saveToDisk()
            publishSnapshot()
        }
    }

    suspend fun markNeedsRelogin(key: AccountKey) = mutex.withLock {
        val updated = snapshot.accounts.map {
            if (it.serverHost == key.serverHost && it.accountId == key.accountId) {
                it.copy(needsRelogin = true)
            } else {
                it
            }
        }
        snapshot = snapshot.copy(accounts = updated)
        saveToDisk()
        publishSnapshot()
    }

    suspend fun removeAccount(key: AccountKey): AccountContext? = mutex.withLock {
        val removedRecord = snapshot.accounts.firstOrNull {
            it.serverHost == key.serverHost && it.accountId == key.accountId
        }
        val remaining = snapshot.accounts.filterNot {
            it.serverHost == key.serverHost && it.accountId == key.accountId
        }
        val nextActive = if (snapshot.activeKey == key) {
            remaining.firstOrNull()?.let { AccountKey(it.serverHost, it.accountId) }
        } else {
            snapshot.activeKey
        }
        snapshot = snapshot.copy(activeKey = nextActive, accounts = remaining)
        saveToDisk()
        publishSnapshot()
        removedRecord?.toContext()
    }

    private fun loadFromDisk(): AccountStoreSnapshot {
        if (!storeFile.exists()) return AccountStoreSnapshot()
        return runCatching {
            json.decodeFromString<AccountStoreSnapshot>(storeFile.readText())
        }.getOrDefault(AccountStoreSnapshot())
    }

    private fun saveToDisk() {
        storeFile.writeText(json.encodeToString(snapshot))
    }

    private fun publishSnapshot() {
        val decoded = snapshot.accounts.mapNotNull { record ->
            runCatching { record.toContext() }.getOrNull()
        }
        _accounts.value = decoded
        _activeAccount.value = decoded.firstOrNull { it.key == snapshot.activeKey } ?: decoded.firstOrNull()
    }

    private fun StoredAccountRecord.toContext(): AccountContext = AccountContext(
        serverHost = serverHost,
        accountId = accountId,
        accessToken = vault.decrypt(encryptedAccessToken),
        clientId = clientId,
        clientSecret = vault.decrypt(encryptedClientSecret),
        handle = handle,
        displayName = displayName,
        avatarUrl = avatarUrl,
        instanceConfig = instanceConfig,
        lastVerifiedAtEpochMs = lastVerifiedAtEpochMs,
        needsRelogin = needsRelogin,
    )
}
