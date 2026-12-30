// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.repo

import rs.lausevic.stow.data.db.ruleColumns
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import rs.lausevic.stow.data.db.CatalogDao
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.data.db.ShoppingRow
import rs.lausevic.stow.data.db.DefaultsDao
import rs.lausevic.stow.data.db.TRASH_DAYS
import rs.lausevic.stow.data.db.TombstoneEntity
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.TripEdit
import java.util.concurrent.TimeUnit
import rs.lausevic.stow.data.db.TripDao
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.db.TripProgressByTrip
import rs.lausevic.stow.data.db.TripProgressRow
import rs.lausevic.stow.data.db.TripSectionEntity
import rs.lausevic.stow.data.db.StowDatabase
import androidx.room.withTransaction
import rs.lausevic.stow.domain.ReturnList
import rs.lausevic.stow.data.db.translatableSeedKey
import rs.lausevic.stow.data.model.Bag
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.model.QuantityRule
import rs.lausevic.stow.data.model.QuantityRule.Companion.resolve
import rs.lausevic.stow.data.model.QuantityRuleColumns
import rs.lausevic.stow.data.model.SectionPhase
import rs.lausevic.stow.data.model.TripMode

class TripRepository(
    private val tripDao: TripDao,
    private val catalogDao: CatalogDao,
    private val defaultsDao: DefaultsDao,
    private val database: StowDatabase,
) {

    fun observeActive(): Flow<List<TripEntity>> = tripDao.observeActive()
    fun observeById(id: Long): Flow<TripEntity?> = tripDao.observeById(id)
    fun observeSections(tripId: Long): Flow<List<TripSectionEntity>> = tripDao.observeSections(tripId)
    fun observeItems(tripId: Long): Flow<List<TripItemEntity>> = tripDao.observeItems(tripId)
    fun observeProgress(tripId: Long): Flow<TripProgressRow?> = tripDao.observeProgress(tripId)
    fun observeAllProgress(): Flow<List<TripProgressByTrip>> = tripDao.observeAllProgress()
    fun observeShoppingList(): Flow<List<ShoppingRow>> = tripDao.observeShoppingList()
    fun observeActiveCount(): Flow<Int> = tripDao.observeActiveCount()
    fun observeArchivedCount(): Flow<Int> = tripDao.observeArchivedCount()
    fun observeArchived(): Flow<List<TripEntity>> = tripDao.observeArchived()
    fun observeTrash(): Flow<List<TripEntity>> = tripDao.observeTrash()

    /** Povratna lista jednog putovanja, po jedinom pravilu ([ReturnList]). */
    fun observeReturnList(tripId: Long): Flow<ReturnList.Result> =
        combine(tripDao.observeSections(tripId), tripDao.observeItems(tripId)) { sections, items ->
            val phases = sections.associate { it.id to it.phase }
            ReturnList.build(items) { phases[it.tripSectionId] ?: SectionPhase.PACKING }
        }

    /** Broj ostavljenih stavki po putovanju, za listu putovanja — isto pravilo kao zatvaranje. */
    fun observeLeftBehindCounts(): Flow<Map<Long, Int>> =
        combine(tripDao.observeAllSections(), tripDao.observeAllItems()) { sections, items ->
            val byId = sections.associateBy { it.id }
            items.groupBy { byId[it.tripSectionId]?.tripId }
                .mapNotNull { (tripId, tripItems) ->
                    tripId ?: return@mapNotNull null
                    tripId to ReturnList.leftBehind(tripItems) {
                        byId[it.tripSectionId]?.phase ?: SectionPhase.PACKING
                    }.size
                }
                .toMap()
        }

    suspend fun byId(id: Long): TripEntity? = tripDao.byId(id)
    suspend fun current(): TripEntity? = tripDao.current()
    suspend fun items(tripId: Long): List<TripItemEntity> = tripDao.items(tripId)
    suspend fun sections(tripId: Long): List<TripSectionEntity> = tripDao.sections(tripId)

    /** Kopija ranijeg putovanja: ista struktura, sva stanja resetovana. */
    suspend fun createFromTrip(
        sourceTripId: Long,
        name: String,
        destination: String?,
        startDate: Long?,
        endDate: Long?,
    ): Long = database.withTransaction {
        val source = tripDao.byId(sourceTripId) ?: error("Trip $sourceTripId not found")
        val tripId = tripDao.insert(
            TripEntity(
                name = name.trim(),
                destination = destination?.takeIf { it.isNotBlank() },
                startDate = startDate,
                endDate = endDate,
                accommodation = source.accommodation,
            ),
        )

        val nights = nightsBetween(startDate, endDate)
        val seedKeys = catalogSeedKeys()
        tripDao.sections(sourceTripId).forEach { section ->
            val newSectionId = tripDao.insertSection(
                TripSectionEntity(
                    tripId = tripId,
                    title = section.title,
                    seedKey = section.seedKey,
                    phase = section.phase,
                    sortOrder = section.sortOrder,
                ),
            )
            tripDao.itemsInSection(section.id).forEach { item ->
                // Kopija je novo putovanje, pa staro seed pravilo za veš i čarape dobija novo.
                val rule = DefaultContent.currentRule(item.ruleColumns(), seedKeys.keyOf(item))
                val copy = buildItem(
                        sectionId = newSectionId,
                        catalogItemId = item.catalogItemId,
                        title = item.title,
                        note = item.note,
                        kind = item.kind,
                        rule = rule,
                        nights = nights,
                        bag = item.bag,
                        ruleId = item.ruleId,
                        ruleArgs = item.ruleArgs,
                        sortOrder = item.sortOrder,
                        assigneeId = item.assigneeId,
                        seedKey = item.seedKey,
                    )
                // Ručni broj je korisnikov izbor i prelazi u kopiju.
                tripDao.insertItem(
                    if (item.quantityManual) {
                        copy.copy(quantityCount = item.quantityCount, quantityManual = true)
                    } else {
                        copy
                    },
                )
                item.catalogItemId?.let { catalogDao.recordUse(it) }
            }
        }
        tripId
    }

    /** Podrazumevani putnik nove stavke ("Ja"); "Zajedničko" (null) se bira ručno. */
    internal suspend fun defaultAssignee(): Long? =
        database.travellerDao().bySeedKey(DefaultContent.DEFAULT_TRAVELLER)?.id

    internal suspend fun buildItem(
        sectionId: Long,
        catalogItemId: Long?,
        title: String,
        note: String?,
        kind: ItemKind,
        rule: QuantityRuleColumns,
        nights: Int?,
        bag: Bag,
        ruleId: String?,
        ruleArgs: String? = null,
        sortOrder: Int,
        assigneeId: Long? = null,
        seedKey: String? = null,
    ): TripItemEntity {
        // Zadatak nema torbu ni količinu — nije predmet.
        val effectiveRule = if (kind == ItemKind.TASK) {
            QuantityRuleColumns.from(QuantityRule.Unspecified)
        } else {
            rule
        }
        return TripItemEntity(
            tripSectionId = sectionId,
            catalogItemId = catalogItemId,
            title = title,
            note = note,
            kind = kind,
            quantityCount = if (kind == ItemKind.TASK) null else effectiveRule.toRule().resolve(nights),
            ruleType = effectiveRule.type,
            rulePer = effectiveRule.per,
            rulePlus = effectiveRule.plus,
            ruleCap = effectiveRule.cap,
            bag = if (kind == ItemKind.TASK) Bag.UNASSIGNED else bag,
            ruleId = ruleId,
            ruleArgs = ruleArgs,
            sortOrder = sortOrder,
            assigneeId = assigneeId,
            seedKey = seedKey,
        )
    }


    /**
     * Dodavanje stavke na već napravljeno putovanje.
     *
     * Ide na **dno** svoje sekcije, nikad na vrh: lista koja se pomeri kad joj nešto
     * dodaš je isto pomeranje pod prstom protiv kojeg cela aplikacija stoji.
     *
     * Ako stavka dolazi iz kataloga, sa sobom nosi torbu, napomenu i pravilo količine —
     * pravilo se razrešava **sada**, prema dužini ovog putovanja, i tu se zamrzne, isto
     * kao pri pravljenju putovanja. Slobodan unos nema pravilo i nema katalošku vezu.
     */
    suspend fun addItem(
        sectionId: Long,
        catalogItem: CatalogItemEntity?,
        title: String,
        kind: ItemKind,
        nights: Int?,
    ): Boolean {
        // Ista stavka kataloga je na putovanju najviše jednom (kao i u čarobnjaku).
        if (catalogItem != null) {
            val tripId = tripDao.sectionById(sectionId)?.tripId
            if (tripId != null && tripDao.items(tripId).any { it.catalogItemId == catalogItem.id }) return false
        }
        val order = (tripDao.itemsInSection(sectionId).maxOfOrNull { it.sortOrder } ?: -1) + 1
        val rule = catalogItem?.let {
            it.ruleColumns()
        } ?: QuantityRuleColumns.from(QuantityRule.Unspecified)

        tripDao.insertItem(
            buildItem(
                sectionId = sectionId,
                catalogItemId = catalogItem?.id,
                title = catalogItem?.name ?: title.trim(),
                note = catalogItem?.note,
                kind = catalogItem?.kind ?: kind,
                rule = rule,
                nights = nights,
                bag = catalogItem?.defaultBag ?: Bag.UNASSIGNED,
                ruleId = null,
                sortOrder = order,
                assigneeId = defaultAssignee(),
                // Iz kataloga dolazi i ključ: pre-setovana stavka je pre-setovana i kad
                // je dodata ručno. Slobodan unos ga nema i ostaje kako je ukucan.
                seedKey = catalogItem?.translatableSeedKey(),
            ),
        )
        catalogItem?.let { catalogDao.recordUse(it.id) }
        return true
    }

    /** Predlozi za ovo putovanje: najkorišćenije iz kataloga što ovde još nije. */
    fun observeSuggestions(tripId: Long) = catalogDao.observeSuggestions(tripId)
    // --- izmene stanja ---

    /**
     * Tap prebacuje TO_PACK u PACKED i nazad. `TO_BUY` se postavlja eksplicitno
     * (dugi pritisak ili list izmene) i vraća se u `TO_PACK` kad je kupljeno — tap
     * na stavku za nabavku znači "kupio sam je", ne "spakovao sam je".
     */
    suspend fun toggle(item: TripItemEntity, returning: Boolean) {
        if (returning) {
            tripDao.setReturned(item.id, !item.isReturned)
            return
        }
        val next = when (item.packStatus) {
            PackStatus.TO_BUY -> PackStatus.TO_PACK
            PackStatus.TO_PACK -> PackStatus.PACKED
            PackStatus.PACKED -> PackStatus.TO_PACK
        }
        tripDao.setStatus(item.id, next.name)
    }

    suspend fun setStatus(itemId: Long, status: PackStatus) = tripDao.setStatus(itemId, status.name)

    suspend fun setReturned(itemId: Long, returned: Boolean) = tripDao.setReturned(itemId, returned)

    suspend fun setMode(tripId: Long, mode: TripMode) = tripDao.setMode(tripId, mode.name)

    suspend fun setArchived(tripId: Long, archived: Boolean) = tripDao.setArchived(tripId, archived)

    // --- kanta ---

    /** U kantu: nestaje sa svih spiskova, nabavke i vidžeta, a može se vratiti [TRASH_DAYS] dana. */
    suspend fun moveToTrash(tripId: Long, now: Long = System.currentTimeMillis()) =
        tripDao.setDeleted(tripId, now, now)

    /**
     * Iz kante nazad. Ako je u kantu stiglo uvozom (trajno obrisano na drugom telefonu),
     * briše se i taj trag: korisnik ga je ovde vratio, pa ga sledeći uvoz ne sme preskočiti.
     */
    suspend fun restoreFromTrash(tripId: Long, now: Long = System.currentTimeMillis()) =
        database.withTransaction {
            val trip = tripDao.byId(tripId) ?: return@withTransaction
            defaultsDao.deleteTombstone(trip.uuid)
            tripDao.setDeleted(tripId, null, now)
        }

    /**
     * Trajno brisanje, samo iz kante. Ostaje trag (UUID), pa uvoz starije kopije ne vraća
     * putovanje koje je korisnik izbacio.
     */
    suspend fun deleteForever(tripId: Long, now: Long = System.currentTimeMillis()) =
        database.withTransaction {
            val trip = tripDao.byId(tripId) ?: return@withTransaction
            if (trip.deletedAt == null) return@withTransaction
            defaultsDao.insertTombstone(TombstoneEntity(uuid = trip.uuid, deletedAt = now))
            tripDao.delete(tripId)
        }

    /** Kanta se sama prazni: putovanja u njoj duže od [TRASH_DAYS] dana se brišu trajno. */
    suspend fun emptyExpiredTrash(now: Long = System.currentTimeMillis()): Int {
        val expired = tripDao.trashedBefore(now - TimeUnit.DAYS.toMillis(TRASH_DAYS.toLong()))
        expired.forEach { deleteForever(it.id, now) }
        return expired.size
    }

    /**
     * Izmena naziva, odredišta i datuma. Lista se ne pravi ponovo; broj komada po noći se
     * menja samo onoliko koliko je korisnik potvrdio ([recalculate]).
     */
    suspend fun editTrip(
        tripId: Long,
        name: String,
        destination: String?,
        startDate: Long?,
        endDate: Long?,
        recalculate: TripEdit.Recalculation,
    ) = database.withTransaction {
        val trip = tripDao.byId(tripId) ?: return@withTransaction
        val now = System.currentTimeMillis()
        tripDao.update(
            trip.copy(
                name = name.trim(),
                destination = destination?.trim()?.takeIf { it.isNotEmpty() },
                startDate = startDate,
                endDate = endDate,
                updatedAt = now,
            ),
        )
        if (recalculate != TripEdit.Recalculation.NONE) {
            val nights = nightsBetween(startDate, endDate)
            val items = tripDao.items(tripId)
            val seedKeys = catalogSeedKeys()
            val changes = TripEdit.recalculate(items, trip.nights(), nights) { seedKeys.keyOf(it) }
            tripDao.updateItems(TripEdit.apply(items, changes, nights, now, recalculate))
        }
    }

    /** Koliko stavki bi promenilo broj za nove datume — pitanje pre čuvanja izmene. */
    suspend fun recalculationFor(tripId: Long, startDate: Long?, endDate: Long?): List<TripEdit.Change> {
        val seedKeys = catalogSeedKeys()
        val oldNights = tripDao.byId(tripId)?.nights()
        return TripEdit.recalculate(tripDao.items(tripId), oldNights, nightsBetween(startDate, endDate)) {
            seedKeys.keyOf(it)
        }
    }

    private fun TripEntity.nights(): Int? = nightsBetween(startDate, endDate)

    /** Predloženi broj komada stavke, za list količine. */
    suspend fun suggestedQuantity(itemId: Long): Int? {
        val item = tripDao.itemById(itemId) ?: return null
        val trip = tripDao.sectionById(item.tripSectionId)?.let { tripDao.byId(it.tripId) } ?: return null
        return TripEdit.suggested(item, trip.nights())
    }

    /** Ručni korak količine; u transakciji, da brzi dodiri ne računaju od starog broja. */
    suspend fun stepQuantity(itemId: Long, delta: Int) = database.withTransaction {
        val item = tripDao.itemById(itemId) ?: return@withTransaction
        val next = TripEdit.step(item, delta, suggestedQuantity(itemId), System.currentTimeMillis())
        if (next != item) tripDao.updateItem(next)
    }

    suspend fun resetQuantity(itemId: Long) = database.withTransaction {
        val item = tripDao.itemById(itemId) ?: return@withTransaction
        tripDao.updateItem(TripEdit.reset(item, suggestedQuantity(itemId), System.currentTimeMillis()))
    }

    /** Seed ključ NEIZMENJENE stavke kataloga po ID-u; stavka putovanja bez kataloga daje svoj. */
    private suspend fun catalogSeedKeys(): Map<Long, String?> =
        catalogDao.all().associate { it.id to it.translatableSeedKey() }

    private fun Map<Long, String?>.keyOf(item: TripItemEntity): String? =
        item.catalogItemId?.takeIf(::containsKey).let { if (it == null) item.seedKey else this[it] }

    suspend fun uncheckAll(tripId: Long) = tripDao.uncheckAll(tripId)

    suspend fun completeSection(sectionId: Long) = tripDao.completeSection(sectionId)

    /** Dodela putnika jednoj stavci. `null` = zajedničko. */
    suspend fun assignItem(itemId: Long, assigneeId: Long?) =
        tripDao.assignItem(itemId, assigneeId)

    suspend fun assignSection(sectionId: Long, assigneeId: Long?) =
        tripDao.assignSection(sectionId, assigneeId)

    suspend fun updateItem(item: TripItemEntity) =
        tripDao.updateItem(item.copy(updatedAt = System.currentTimeMillis()))

    suspend fun deleteItem(itemId: Long) = tripDao.deleteItem(itemId)

    /** "Poništi" posle uklanjanja: ista stavka, sa istim id-jem, uuid-om i mestom. */
    suspend fun restoreItem(item: TripItemEntity) {
        tripDao.insertItem(item)
    }

    suspend fun setBag(itemId: Long, bag: Bag) = tripDao.setBag(itemId, bag.name)

    suspend fun itemById(id: Long) = tripDao.itemById(id)

    suspend fun addSection(tripId: Long, title: String, phase: SectionPhase): Long =
        tripDao.insertSection(
            TripSectionEntity(
                tripId = tripId,
                title = title.trim(),
                phase = phase,
                sortOrder = tripDao.nextSectionOrder(tripId),
            ),
        )

    suspend fun renameSection(section: TripSectionEntity, title: String) =
        tripDao.updateSection(section.copy(title = title.trim(), updatedAt = System.currentTimeMillis()))

    suspend fun deleteSection(sectionId: Long) = tripDao.deleteSection(sectionId)

    /** Preuređivanje: redni brojevi se prepisuju u celoj sekciji, da ne ostanu rupe. */
    suspend fun reorderItems(sectionId: Long, orderedIds: List<Long>) {
        val items = tripDao.itemsInSection(sectionId).associateBy { it.id }
        val now = System.currentTimeMillis()
        val updated = orderedIds.mapIndexedNotNull { index, id ->
            items[id]?.copy(sortOrder = index, updatedAt = now)
        }
        tripDao.updateItems(updated)
    }

    suspend fun reorderSections(tripId: Long, orderedIds: List<Long>) {
        val sections = tripDao.sections(tripId).associateBy { it.id }
        val now = System.currentTimeMillis()
        val updated = orderedIds.mapIndexedNotNull { index, id ->
            sections[id]?.copy(sortOrder = index, updatedAt = now)
        }
        tripDao.updateSections(updated)
    }

    /**
     * "Sredi" — spakovano na dno, jednom, na eksplicitnu radnju.
     *
     * Nikad u hodu: štikliranje koje pomera red pod prstom je konkretan, ponovljiv
     * propust konkurencije i jedan od razloga zašto ova aplikacija postoji.
     */
    suspend fun tidy(tripId: Long) {
        tripDao.sections(tripId).forEach { section ->
            val items = tripDao.itemsInSection(section.id)
            val sorted = items.sortedBy { it.packStatus == PackStatus.PACKED }
            reorderItems(section.id, sorted.map { it.id })
        }
    }

    /**
     * Zatvaranje putovanja: ono što je poneto a nije vraćeno upisuje se u katalog
     * kao brojač zaboravljanja — nikad preko korisnikove napomene.
     *
     * @return stavke koje su ostale iza tebe
     */
    suspend fun finishTrip(tripId: Long): List<TripItemEntity> = database.withTransaction {
        // Zatvoreno putovanje se ne zatvara drugi put: brojači bi se uvećali još jednom.
        val trip = tripDao.byId(tripId)
        if (trip == null || trip.completedAt != null) return@withTransaction emptyList()
        val leftBehind = leftBehindPreview(tripId)
        leftBehind.forEach { item -> item.catalogItemId?.let { catalogDao.recordLeftBehind(it) } }
        val now = System.currentTimeMillis()
        tripDao.setCompleted(tripId, now)
        tripDao.setArchived(tripId, true, now)
        leftBehind
    }

    suspend fun leftBehindPreview(tripId: Long): List<TripItemEntity> {
        val phases = tripDao.sections(tripId).associate { it.id to it.phase }
        return ReturnList.leftBehind(tripDao.items(tripId)) {
            phases[it.tripSectionId] ?: SectionPhase.PACKING
        }
    }

    companion object {
        /** Noći između dva epoch dana. Bez datuma nema broja — i to je tačan odgovor. */
        fun nightsBetween(startDay: Long?, endDay: Long?): Int? {
            if (startDay == null || endDay == null) return null
            val nights = (endDay - startDay).toInt()
            return if (nights > 0) nights else null
        }
    }
}
