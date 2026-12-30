// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.repo

import androidx.room.withTransaction
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import rs.lausevic.stow.data.db.withCurrentRule
import rs.lausevic.stow.data.db.CatalogDao
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.data.db.ActivityEntity
import rs.lausevic.stow.data.db.DefaultEntryEntity
import rs.lausevic.stow.data.db.DefaultsDao
import rs.lausevic.stow.data.db.TombstoneEntity
import rs.lausevic.stow.data.db.TravellerDao
import rs.lausevic.stow.data.db.TravellerEntity
import rs.lausevic.stow.data.db.TripDao
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.domain.TextMatching

/**
 * Puni JSON izvoz i uvoz. Pošto je `allowBackup=false`, ovo je JEDINA kopija koja postoji,
 * pa mora da radi pouzdano — i zato se testira povratnim putem (izvoz → uvoz → izvoz).
 *
 * Uvoz je aditivan i **nikad ne briše**. Poklapanje ide prvo po UUID-u, pa po prirodnom
 * ključu (katalog, putnici, aktivnosti: `seedKey`, pa naziv; stavka podrazumevanog
 * sadržaja po grupi, aktivnosti i stavci kataloga); ako se red poklopi po ključu a UUID-i
 * se razlikuju, lokalni red PREUZIMA UUID iz kopije i od tog trenutka su isti red zauvek.
 * Sve u jednoj transakciji.
 *
 * Trajno obrisano putovanje ostavlja trag (UUID): uvoz ga ne vraća. Trag iz kopije
 * lokalno putovanje ne briše, nego ga premesti u kantu, odakle se može vratiti.
 */
class TransferRepository(
    private val catalogDao: CatalogDao,
    private val travellerDao: TravellerDao,
    private val defaultsDao: DefaultsDao,
    private val tripDao: TripDao,
    private val database: StowDatabase,
) {

    /** `updated` broji samo redove u kojima je kopija STROGO novija: ista kopija uvezena dvaput daje 0 i 0. */
    data class ImportResult(val added: Int, val updated: Int)

    class BadFormat(message: String) : Exception(message)
    class TooNew(val schema: Int) : Exception("schema $schema")

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun export(): String {
        // Sve se ucitava jednom i indeksira po id-u: bez ovoga bi svaki red radio
        // svoj upit i izvoz kataloga od dvesta stavki bi postao kvadratan.
        val catalog = catalogDao.all()
        val travellers = travellerDao.all()
        val activities = defaultsDao.activities()
        val defaultEntries = defaultsDao.entries()
        val tombstones = defaultsDao.tombstones()
        val trips = tripDao.all()
        val tripSections = tripDao.allSections()
        val tripItems = tripDao.allItems()

        val catalogUuid = catalog.associate { it.id to it.uuid }
        val travellerUuid = travellers.associate { it.id to it.uuid }
        val activityUuid = activities.associate { it.id to it.uuid }
        val tripUuid = trips.associate { it.id to it.uuid }
        val tripSectionUuid = tripSections.associate { it.id to it.uuid }

        val backup = Backup(
            schema = SCHEMA_VERSION,
            exportedAt = System.currentTimeMillis(),
            catalog = catalog.map(CatalogItemEntity::toDto),
            travellers = travellers.map(TravellerEntity::toDto),
            activities = activities.map(ActivityEntity::toDto),
            defaultEntries = defaultEntries.mapNotNull { entry ->
                DefaultEntryDto(
                    uuid = entry.uuid,
                    groupKey = entry.groupKey,
                    activityUuid = entry.activityId?.let { activityUuid[it] ?: return@mapNotNull null },
                    catalogUuid = catalogUuid[entry.catalogItemId] ?: return@mapNotNull null,
                    sortOrder = entry.sortOrder,
                    updatedAt = entry.updatedAt,
                )
            },
            tombstones = tombstones.map(TombstoneEntity::toDto),
            trips = trips.map(TripEntity::toDto),
            tripSections = tripSections.map { section ->
                TripSectionDto(
                    uuid = section.uuid,
                    tripUuid = tripUuid[section.tripId].orEmpty(),
                    title = section.title,
                    seedKey = section.seedKey,
                    phase = section.phase.name,
                    sortOrder = section.sortOrder,
                    updatedAt = section.updatedAt,
                )
            },
            tripItems = tripItems.map { item ->
                TripItemDto(
                    uuid = item.uuid,
                    sectionUuid = tripSectionUuid[item.tripSectionId].orEmpty(),
                    catalogUuid = item.catalogItemId?.let { catalogUuid[it] },
                    assigneeUuid = item.assigneeId?.let { travellerUuid[it] },
                    title = item.title,
                    note = item.note,
                    kind = item.kind.name,
                    quantityCount = item.quantityCount,
                    quantityManual = item.quantityManual,
                    ruleType = item.ruleType.name,
                    rulePer = item.rulePer,
                    rulePlus = item.rulePlus,
                    ruleCap = item.ruleCap,
                    bag = item.bag.name,
                    packStatus = item.packStatus.name,
                    isReturned = item.isReturned,
                    ruleId = item.ruleId,
                    ruleArgs = item.ruleArgs,
                    seedKey = item.seedKey,
                    sortOrder = item.sortOrder,
                    updatedAt = item.updatedAt,
                )
            },
        )
        return json.encodeToString(Backup.serializer(), backup)
    }

    suspend fun import(text: String): ImportResult {
        val backup = try {
            json.decodeFromString(Backup.serializer(), text)
        } catch (e: Exception) {
            throw BadFormat(e.message ?: "unparseable")
        }
        if (backup.magic != MAGIC) throw BadFormat("magic")
        if (backup.schema > SCHEMA_VERSION) throw TooNew(backup.schema)

        var added = 0
        var updated = 0

        database.withTransaction {
            val catalogByUuid = mutableMapOf<String, Long>()
            backup.catalog.forEach { dto ->
                val existing = matchCatalog(dto)
                if (existing == null) {
                    catalogByUuid[dto.uuid] = catalogDao.insert(dto.toEntity().withCurrentRule())
                    added++
                } else {
                    /*
                     * IDENTITET se preuzima uvek, bez obzira koja je strana novija:
                     * lokalni red uzima UUID iz kopije i od sada su isti red zauvek.
                     * Da se usvajanje vezalo za `updatedAt`, dva reda bi ostala razdvojena
                     * i sledeci uvoz bi napravio duplikat.
                     *
                     * SADRZAJ ide za novijim `updatedAt` — lokalna izmena novija od kopije
                     * se ne gazi. Brojaci su izuzetak: oni se samo uvecavaju, pa se uzima
                     * veci, inace bi jedno putovanje na novom telefonu pre vracanja kopije
                     * pojelo celu istoriju upotrebe.
                     */
                    val newer = dto.updatedAt >= existing.updatedAt
                    // Starija kopija nosi staro seed pravilo; ne sme da vrati granicu od 10.
                    val incoming = dto.toEntity().withCurrentRule()
                    val merged = if (newer) incoming else existing
                    catalogDao.update(
                        merged.copy(
                            id = existing.id,
                            uuid = dto.uuid,
                            seedKey = existing.seedKey ?: incoming.seedKey,
                            // Kopija iz starije verzije nema ključ izmenjene stavke: njen
                            // naziv je korisnikov i ne sme ga prevesti ključ lokalnog reda.
                            userEdited = merged.userEdited ||
                                (newer && incoming.seedKey == null && existing.seedKey != null),
                            timesUsed = maxOf(existing.timesUsed, incoming.timesUsed),
                            lastUsedAt = maxOfNullable(existing.lastUsedAt, incoming.lastUsedAt),
                            timesLeftBehind = maxOf(existing.timesLeftBehind, incoming.timesLeftBehind),
                            lastLeftBehindAt = maxOfNullable(existing.lastLeftBehindAt, incoming.lastLeftBehindAt),
                        ),
                    )
                    if (dto.updatedAt > existing.updatedAt) updated++
                    catalogByUuid[dto.uuid] = existing.id
                }
            }

            val travellerByUuid = mutableMapOf<String, Long>()
            backup.travellers.forEach { dto ->
                val existing = travellerDao.byUuid(dto.uuid)
                    ?: dto.seedKey?.let { travellerDao.bySeedKey(it) }
                    ?: travellerDao.byName(dto.name)
                if (existing == null) {
                    travellerByUuid[dto.uuid] = travellerDao.insert(dto.toEntity())
                    added++
                } else {
                    val newer = dto.updatedAt >= existing.updatedAt
                    val merged = if (newer) dto.toEntity() else existing
                    travellerDao.update(
                        merged.copy(
                            id = existing.id,
                            uuid = dto.uuid,
                            seedKey = existing.seedKey ?: dto.seedKey,
                        ),
                    )
                    if (dto.updatedAt > existing.updatedAt) updated++
                    travellerByUuid[dto.uuid] = existing.id
                }
            }

            // Aktivnosti: UUID, pa seed ključ, pa naziv među sopstvenim — isto kao katalog.
            val activityByUuid = mutableMapOf<String, Long>()
            backup.activities.forEach { dto ->
                val local = defaultsDao.activities()
                val existing = defaultsDao.activityByUuid(dto.uuid)
                    ?: dto.seedKey?.let { defaultsDao.activityBySeedKey(it) }
                    ?: local.firstOrNull {
                        it.seedKey == null && TextMatching.normalize(it.name) == TextMatching.normalize(dto.name)
                    }
                if (existing == null) {
                    activityByUuid[dto.uuid] = defaultsDao.insertActivity(dto.toEntity())
                    added++
                } else {
                    val newer = dto.updatedAt >= existing.updatedAt
                    val merged = if (newer) dto.toEntity() else existing
                    defaultsDao.updateActivity(
                        merged.copy(id = existing.id, uuid = dto.uuid, seedKey = existing.seedKey ?: dto.seedKey),
                    )
                    if (dto.updatedAt > existing.updatedAt) updated++
                    activityByUuid[dto.uuid] = existing.id
                }
            }

            // Stavke grupa: UUID, pa ista stavka kataloga u istoj grupi. Samo dodaje.
            val localEntries = defaultsDao.entries().toMutableList()
            backup.defaultEntries.forEach { dto ->
                val catalogId = catalogByUuid[dto.catalogUuid] ?: return@forEach
                val activityId = dto.activityUuid?.let { activityByUuid[it] ?: return@forEach }
                val existing = defaultsDao.entryByUuid(dto.uuid)
                    ?: localEntries.firstOrNull {
                        it.groupKey == dto.groupKey && it.activityId == activityId && it.catalogItemId == catalogId
                    }
                if (existing == null) {
                    val entry = DefaultEntryEntity(
                        uuid = dto.uuid,
                        groupKey = dto.groupKey,
                        activityId = activityId,
                        catalogItemId = catalogId,
                        sortOrder = dto.sortOrder,
                        updatedAt = dto.updatedAt,
                    )
                    localEntries += entry.copy(id = defaultsDao.insertEntry(entry))
                    added++
                } else if (existing.uuid != dto.uuid) {
                    defaultsDao.updateEntry(existing.copy(uuid = dto.uuid))
                }
            }

            // Tragovi obrisanih: lokalni i iz kopije. Takvo putovanje se ne uvozi.
            backup.tombstones.forEach {
                defaultsDao.insertTombstone(TombstoneEntity(uuid = it.uuid, deletedAt = it.deletedAt))
            }
            val buried = defaultsDao.tombstones().map { it.uuid }.toSet()

            val tripByUuid = mutableMapOf<String, Long>()
            backup.trips.forEach { dto ->
                if (dto.uuid in buried) return@forEach
                val existing = tripDao.byUuid(dto.uuid)
                if (existing == null) {
                    tripByUuid[dto.uuid] = tripDao.insert(dto.toEntity())
                    added++
                } else {
                    if (dto.updatedAt >= existing.updatedAt) {
                        tripDao.update(dto.toEntity().copy(id = existing.id))
                        if (dto.updatedAt > existing.updatedAt) updated++
                    }
                    tripByUuid[dto.uuid] = existing.id
                }
            }

            // Kopija kaže da je putovanje trajno obrisano, a ovde još postoji: ne briše se,
            // nego ide u kantu — osim ako je ovde menjano posle tog brisanja.
            backup.tombstones.forEach { tombstone ->
                val local = tripDao.byUuid(tombstone.uuid) ?: return@forEach
                if (local.deletedAt == null && tombstone.deletedAt >= local.updatedAt) {
                    val now = System.currentTimeMillis()
                    tripDao.setDeleted(local.id, now, now)
                    updated++
                }
            }

            val tripSectionByUuid = mutableMapOf<String, Long>()
            backup.tripSections.forEach { dto ->
                val tripId = tripByUuid[dto.tripUuid] ?: return@forEach
                val existing = tripDao.sectionByUuid(dto.uuid)
                if (existing == null) {
                    tripSectionByUuid[dto.uuid] = tripDao.insertSection(dto.toEntity(tripId))
                    added++
                } else {
                    tripSectionByUuid[dto.uuid] = existing.id
                }
            }

            backup.tripItems.forEach { dto ->
                val sectionId = tripSectionByUuid[dto.sectionUuid] ?: return@forEach
                val catalogId = dto.catalogUuid?.let { catalogByUuid[it] }
                val assigneeId = dto.assigneeUuid?.let { travellerByUuid[it] }
                val existing = tripDao.itemByUuid(dto.uuid)
                if (existing == null) {
                    tripDao.insertItem(dto.toEntity(sectionId, catalogId, assigneeId))
                    added++
                } else if (dto.updatedAt > existing.updatedAt) {
                    // Jednako staro znači isti red: lokalni ostaje, jer ga je migracija mogla
                    // dopuniti (pravilo po noći za veš i čarape) a da vreme ne pomeri.
                    tripDao.updateItem(
                        dto.toEntity(sectionId, catalogId, assigneeId).copy(id = existing.id),
                    )
                    updated++
                }
            }
        }

        return ImportResult(added, updated)
    }

    /**
     * Prirodni ključ stavke kataloga: UUID, pa `seedKey`, pa naziv među stavkama bez ključa.
     *
     * `seedKey` ide pre naziva jer je naziv seed stavke na jeziku telefona: kopija sa
     * srpskog telefona vraćena na engleski bi po nazivu duplirala ceo katalog. Naziv nije
     * jedinstven ("Kupaći kostim" je i stvar i podsetnik), pa se po nazivu spajaju samo
     * stavke bez ključa — dve seed stavke sa različitim ključevima nikad.
     */
    private suspend fun matchCatalog(dto: CatalogDto): CatalogItemEntity? {
        catalogDao.byUuid(dto.uuid)?.let { return it }
        dto.seedKey?.let { key -> catalogDao.bySeedKey(key)?.let { return it } }
        val sameName = catalogDao.allByNormalizedName(TextMatching.normalize(dto.name))
        // Kopija iz verzije koja je brisala ključ pri izmeni: stavka bez ključa sme da se
        // spoji i sa seed stavkom istog naziva, ali samo iste vrste (stvar ili zadatak).
        return sameName.firstOrNull { it.seedKey == null }
            ?: sameName.firstOrNull { dto.seedKey == null && it.kind.name == dto.kind }
    }

    private fun maxOfNullable(a: Long?, b: Long?): Long? =
        if (a == null) b else if (b == null) a else maxOf(a, b)

    companion object {
        /** 2: aktivnosti, podrazumevani sadržaj, kanta i tragovi brisanja; šabloni ispali. */
        const val SCHEMA_VERSION = 2
        const val MAGIC = "stow-backup"
    }
}

@Serializable
data class Backup(
    val magic: String = TransferRepository.MAGIC,
    val schema: Int,
    val exportedAt: Long,
    val catalog: List<CatalogDto> = emptyList(),
    val travellers: List<TravellerDto> = emptyList(),
    val activities: List<ActivityDto> = emptyList(),
    val defaultEntries: List<DefaultEntryDto> = emptyList(),
    val tombstones: List<TombstoneDto> = emptyList(),
    val trips: List<TripDto> = emptyList(),
    val tripSections: List<TripSectionDto> = emptyList(),
    val tripItems: List<TripItemDto> = emptyList(),
)
