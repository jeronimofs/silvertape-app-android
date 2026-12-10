// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

package br.dev.jeronimo.silvertape.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "digest_items",
    primaryKeys = ["serverHost", "accountId", "clusterId"],
)
data class DigestItemEntity(
    val serverHost: String,
    val accountId: String,
    val clusterId: String,
    val summaryText: String,
    val engineId: String,
    val languageTag: String,
    val authorNamesJoined: String,
    val statusIdsJoined: String,
    val newestPostEpochMs: Long,
    val createdAtEpochMs: Long,
)

@Entity(
    tableName = "account_markers",
    primaryKeys = ["serverHost", "accountId", "followedAccountId"],
)
data class AccountMarkerEntity(
    val serverHost: String,
    val accountId: String,
    val followedAccountId: String,
    val lastSeenStatusId: String,
    val lastCheckedAtEpochMs: Long,
)

@Entity(
    tableName = "manual_exclusions",
    primaryKeys = ["serverHost", "accountId", "followedAccountId"],
)
data class ManualExclusionEntity(
    val serverHost: String,
    val accountId: String,
    val followedAccountId: String,
)

@Entity(
    tableName = "thread_draft_parts",
    primaryKeys = ["draftId", "partIndex"],
)
data class ThreadDraftPartEntity(
    val draftId: String,
    val partIndex: Int,
    val serverHost: String,
    val accountId: String,
    val text: String,
    val idempotencyKey: String,
    val visibility: String,
    val spoilerText: String,
    val language: String,
    val mediaIdsJoined: String,
    val postedStatusId: String? = null,
)

@Dao
interface DigestDao {
    @Query(
        "SELECT * FROM digest_items WHERE serverHost = :host AND accountId = :accountId ORDER BY newestPostEpochMs DESC",
    )
    fun observeDigests(host: String, accountId: String): Flow<List<DigestItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDigest(item: DigestItemEntity)

    @Query("DELETE FROM digest_items WHERE serverHost = :host AND accountId = :accountId")
    suspend fun clearDigestsForAccount(host: String, accountId: String)

    @Query("DELETE FROM digest_items WHERE createdAtEpochMs < :cutoffEpochMs")
    suspend fun deleteExpiredDigests(cutoffEpochMs: Long)

    @Query(
        "SELECT lastSeenStatusId FROM account_markers WHERE serverHost = :host AND accountId = :accountId AND followedAccountId = :followedId",
    )
    suspend fun getLastSeenStatusId(host: String, accountId: String, followedId: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMarker(marker: AccountMarkerEntity)

    @Query("SELECT followedAccountId FROM manual_exclusions WHERE serverHost = :host AND accountId = :accountId")
    suspend fun getManualExclusions(host: String, accountId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addManualExclusion(entity: ManualExclusionEntity)

    @Query(
        "DELETE FROM manual_exclusions WHERE serverHost = :host AND accountId = :accountId AND followedAccountId = :followedId",
    )
    suspend fun removeManualExclusion(host: String, accountId: String, followedId: String)

    @Query(
        "SELECT * FROM thread_draft_parts WHERE serverHost = :host AND accountId = :accountId ORDER BY draftId, partIndex",
    )
    suspend fun getPendingThreadParts(host: String, accountId: String): List<ThreadDraftPartEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreadPart(part: ThreadDraftPartEntity)

    @Query("DELETE FROM thread_draft_parts WHERE draftId = :draftId")
    suspend fun deleteThreadDraft(draftId: String)
}

@Database(
    entities = [
        DigestItemEntity::class,
        AccountMarkerEntity::class,
        ManualExclusionEntity::class,
        ThreadDraftPartEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class SilverTapeDatabase : RoomDatabase() {
    abstract fun digestDao(): DigestDao

    companion object {
        @Volatile
        private var instance: SilverTapeDatabase? = null

        fun get(context: Context): SilverTapeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SilverTapeDatabase::class.java,
                    "silvertape.db",
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
