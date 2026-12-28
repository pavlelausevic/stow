// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.repo

import androidx.room.withTransaction
import rs.lausevic.stow.data.db.ActivityEntity
import rs.lausevic.stow.data.db.CatalogDao
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.data.db.DefaultEntryEntity
import rs.lausevic.stow.data.db.DefaultsDao
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.data.db.TripDao
import rs.lausevic.stow.data.db.TripEntity
import rs.lausevic.stow.data.db.TripSectionEntity
import rs.lausevic.stow.data.db.ruleColumns
import rs.lausevic.stow.data.db.translatableSeedKey
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.QuantityRuleColumns
import rs.lausevic.stow.data.model.SectionPhase
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.DefaultGroup
import rs.lausevic.stow.domain.TripLayout

/**
 * Čarobnjak: odgovori → grupe podrazumevanog sadržaja → stavke kataloga → lista.
 *
 * Pregled u čarobnjaku ([preview]) i pravljenje ([compose]) idu kroz istu funkciju
 * [DefaultContent.select], pa pregled ne može da pokaže nešto što se neće desiti.
 * Svaka stavka nosi `ruleId` svoje grupe, pa "zašto je ovo ovde?" ima šta da pokaže.
 */
class TripComposer(
    private val tripDao: TripDao,
    private val catalogDao: CatalogDao,
    private val defaultsDao: DefaultsDao,
    private val seedRepository: SeedRepository,
    private val tripRepository: TripRepository,
    private val database: StowDatabase,
) {

    data class Request(
        val name: String,
        val destination: String?,
        val startDate: Long?,
        val endDate: Long?,
        val accommodation: Accommodation,
        val activityIds: List<Long>,
        /** Prazna lista: putovanje bez ijedne stavke, sve se dodaje ručno. */
        val empty: Boolean = false,
    )

    /** Koliko stavki dodaje svaka grupa, redom primene. Ulaz za pregled u čarobnjaku. */
    data class GroupPreview(val group: DefaultGroup, val count: Int)

    /** U jednoj transakciji: prekid usred generisanja ne sme da ostavi pola liste. */
    suspend fun compose(request: Request): Long = database.withTransaction {
        val nights = TripRepository.nightsBetween(request.startDate, request.endDate)
        val tripId = tripDao.insert(
            TripEntity(
                name = request.name.trim(),
                destination = request.destination?.takeIf { it.isNotBlank() },
                startDate = request.startDate,
                endDate = request.endDate,
                accommodation = request.accommodation,
            ),
        )
        if (request.empty) return@withTransaction tripId

        val activities = defaultsDao.activities()
        val answers = answers(request.accommodation, nights, request.activityIds, activities)
        val catalog = catalogDao.allActive().associateBy { it.id }
        val picks = DefaultContent.select(answers, usableEntries(defaultsDao.entries(), catalog.keys))

        val seed = seedRepository.read()
        val seedSections = seed.sections.map {
            TripLayout.SeedSection(it.key, setOf(it.sr, it.en))
        }
        val seedSectionOfItem = seed.items.associate { it.key to it.section }

        val placed = picks.mapNotNull { pick ->
            val item = catalog[pick.catalogItemId] ?: return@mapNotNull null
            val place = TripLayout.placeFor(
                catalogSection = item.defaultSection,
                seedSectionOfItem = item.seedKey?.let { seedSectionOfItem[it] },
                seedSections = seedSections,
            )
            Triple(pick, item, place)
        }

        val sectionByKey = seed.sections.associateBy { it.key }
        val sectionIds = TripLayout.order(placed.map { it.third }, seedSections)
            .mapIndexed { order, place ->
                val entity = when (place) {
                    is TripLayout.Place.Seed -> {
                        val section = sectionByKey.getValue(place.key)
                        TripSectionEntity(
                            tripId = tripId,
                            title = if (SeedRepository.isSerbian()) section.sr else section.en,
                            seedKey = section.key,
                            phase = runCatching { SectionPhase.valueOf(section.phase) }
                                .getOrDefault(SectionPhase.PACKING),
                            sortOrder = order,
                        )
                    }
                    is TripLayout.Place.Custom -> TripSectionEntity(
                        tripId = tripId,
                        title = place.title,
                        sortOrder = order,
                    )
                }
                place to tripDao.insertSection(entity)
            }
            .toMap()

        val activityKey = activities.associate { it.id to it.ruleKey() }
        val itemOrder = mutableMapOf<Long, Int>()
        placed.forEach { (pick, item, place) ->
            val sectionId = sectionIds.getValue(place)
            val rule = DefaultContent.quantityOverride(item.seedKey, nights)
                ?.let { QuantityRuleColumns.from(it) }
                ?: item.ruleColumns()
            val order = itemOrder.getOrDefault(sectionId, 0)
            itemOrder[sectionId] = order + 1
            tripDao.insertItem(
                tripRepository.buildItem(
                    sectionId = sectionId,
                    catalogItemId = item.id,
                    title = item.name,
                    note = item.note,
                    kind = item.kind,
                    rule = rule,
                    nights = nights,
                    bag = item.defaultBag,
                    ruleId = DefaultContent.ruleId(pick.group) { activityKey[it] },
                    ruleArgs = nights?.let { """{"nights":$it}""" },
                    sortOrder = order,
                    seedKey = item.translatableSeedKey(),
                ),
            )
            catalogDao.recordUse(item.id)
        }

        tripId
    }

    companion object {
        /** Odgovori iz čarobnjaka; aktivnosti redom kojim stoje u podešavanjima. */
        fun answers(
            accommodation: Accommodation,
            nights: Int?,
            selected: Collection<Long>,
            activities: List<ActivityEntity>,
        ) = DefaultContent.Answers(accommodation, nights, activities.map { it.id }.filter { it in selected })

        /** Stavke grupa čija je stavka kataloga aktivna. Arhivirana stavka ne ide na novo putovanje. */
        fun usableEntries(entries: List<DefaultEntryEntity>, activeCatalog: Set<Long>) =
            entries.mapNotNull { entry ->
                if (entry.catalogItemId !in activeCatalog) return@mapNotNull null
                DefaultGroup.of(entry.groupKey, entry.activityId)
                    ?.let { DefaultContent.Entry(it, entry.catalogItemId, entry.sortOrder) }
            }

        /** Pregled za čarobnjak: koliko stavki dodaje svaka grupa. Ista funkcija kao [compose]. */
        fun preview(
            answers: DefaultContent.Answers,
            entries: List<DefaultEntryEntity>,
            catalog: List<CatalogItemEntity>,
        ): List<GroupPreview> {
            val active = catalog.filterNot { it.isArchived }.map { it.id }.toSet()
            val counts = DefaultContent.select(answers, usableEntries(entries, active))
                .groupingBy { it.group }.eachCount()
            return DefaultContent.groupsFor(answers).map { GroupPreview(it, counts[it] ?: 0) }
        }
    }
}

/** Ključ aktivnosti u `ruleId`: seed ključ ne menja se pri preimenovanju, UUID za sopstvene. */
fun ActivityEntity.ruleKey(): String = seedKey ?: uuid
