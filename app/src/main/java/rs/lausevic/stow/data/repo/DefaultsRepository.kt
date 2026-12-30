// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.repo

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import rs.lausevic.stow.data.db.ActivityEntity
import rs.lausevic.stow.data.db.DefaultEntryEntity
import rs.lausevic.stow.data.db.DefaultsDao
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.domain.DefaultGroup

/**
 * Podešavanje "Podrazumevani sadržaj": šta ide uvek, za koji smeštaj, dužinu i aktivnost.
 * Zamenjuje šablone; čarobnjak čita samo ovo ([TripComposer]).
 */
class DefaultsRepository(
    private val defaultsDao: DefaultsDao,
    private val database: StowDatabase,
) {
    fun observeActivities(): Flow<List<ActivityEntity>> = defaultsDao.observeActivities()
    fun observeEntries(): Flow<List<DefaultEntryEntity>> = defaultsDao.observeEntries()

    suspend fun addActivity(name: String): Long =
        defaultsDao.insertActivity(
            ActivityEntity(name = name.trim(), userEdited = true, sortOrder = defaultsDao.nextActivityOrder()),
        )

    /** Preimenovana aktivnost je korisnikova: promena jezika joj više ne menja naziv. */
    suspend fun renameActivity(activity: ActivityEntity, name: String) =
        defaultsDao.updateActivity(
            activity.copy(name = name.trim(), userEdited = true, updatedAt = System.currentTimeMillis()),
        )

    /** Brišu se samo sopstvene aktivnosti; seed aktivnost bi je sledeći seed vratio. */
    suspend fun deleteActivity(activity: ActivityEntity) {
        if (activity.seedKey == null) defaultsDao.deleteActivity(activity.id)
    }

    /**
     * Sadržaj grupe postaje tačno [catalogIds]: izbačene stavke se brišu iz grupe, nove
     * idu na kraj, postojeće zadržavaju svoj red. Katalog se ne dira.
     */
    suspend fun setGroupItems(group: DefaultGroup, catalogIds: Collection<Long>) = database.withTransaction {
        val activityId = (group as? DefaultGroup.Activity)?.activityId
        val current = defaultsDao.entries().filter { it.groupKey == group.key && it.activityId == activityId }
        val wanted = catalogIds.toSet()
        current.filter { it.catalogItemId !in wanted }.forEach { defaultsDao.deleteEntry(it.id) }
        val present = current.map { it.catalogItemId }.toSet()
        var order = defaultsDao.nextEntryOrder(group.key, activityId)
        catalogIds.filter { it !in present }.distinct().forEach { catalogId ->
            defaultsDao.insertEntry(
                DefaultEntryEntity(
                    groupKey = group.key,
                    activityId = activityId,
                    catalogItemId = catalogId,
                    sortOrder = order++,
                ),
            )
        }
    }
}
