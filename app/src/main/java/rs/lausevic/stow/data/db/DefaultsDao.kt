// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Aktivnosti i grupe podrazumevanog sadržaja. */
@Dao
interface DefaultsDao {

    @Query("SELECT * FROM activity ORDER BY sortOrder, name COLLATE NOCASE")
    fun observeActivities(): Flow<List<ActivityEntity>>

    @Query("SELECT * FROM activity ORDER BY sortOrder, name COLLATE NOCASE")
    suspend fun activities(): List<ActivityEntity>

    @Query("SELECT * FROM activity WHERE id = :id")
    suspend fun activityById(id: Long): ActivityEntity?

    @Query("SELECT * FROM activity WHERE uuid = :uuid")
    suspend fun activityByUuid(uuid: String): ActivityEntity?

    @Query("SELECT * FROM activity WHERE seedKey = :seedKey LIMIT 1")
    suspend fun activityBySeedKey(seedKey: String): ActivityEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM activity")
    suspend fun nextActivityOrder(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertActivity(activity: ActivityEntity): Long

    @Update
    suspend fun updateActivity(activity: ActivityEntity)

    @Query("DELETE FROM activity WHERE id = :id")
    suspend fun deleteActivity(id: Long)

    // --- stavke grupa ---

    @Query("SELECT * FROM default_entry ORDER BY sortOrder, id")
    fun observeEntries(): Flow<List<DefaultEntryEntity>>

    @Query("SELECT * FROM default_entry ORDER BY sortOrder, id")
    suspend fun entries(): List<DefaultEntryEntity>

    @Query("SELECT * FROM default_entry WHERE uuid = :uuid")
    suspend fun entryByUuid(uuid: String): DefaultEntryEntity?

    @Query("SELECT COUNT(*) FROM default_entry WHERE groupKey = :groupKey AND activityId IS :activityId")
    suspend fun countInGroup(groupKey: String, activityId: Long?): Int

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM default_entry WHERE groupKey = :groupKey AND activityId IS :activityId")
    suspend fun nextEntryOrder(groupKey: String, activityId: Long?): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEntry(entry: DefaultEntryEntity): Long

    @Update
    suspend fun updateEntry(entry: DefaultEntryEntity)

    @Query("DELETE FROM default_entry WHERE id = :id")
    suspend fun deleteEntry(id: Long)

    // --- tragovi obrisanih putovanja ---

    @Query("SELECT * FROM tombstone")
    suspend fun tombstones(): List<TombstoneEntity>

    @Query("SELECT * FROM tombstone WHERE uuid = :uuid")
    suspend fun tombstone(uuid: String): TombstoneEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTombstone(tombstone: TombstoneEntity)

    @Query("DELETE FROM tombstone WHERE uuid = :uuid")
    suspend fun deleteTombstone(uuid: String)
}
