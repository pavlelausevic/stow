// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.db

import rs.lausevic.stow.data.model.QuantityRuleColumns
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.Bag
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.model.RuleType
import rs.lausevic.stow.data.model.SectionPhase
import rs.lausevic.stow.data.model.TripMode
import rs.lausevic.stow.domain.DefaultContent
import java.util.UUID

/*
 * Tri sloja, i razlika među njima je glavna arhitektonska ideja aplikacije:
 *
 *   KATALOG      — stvari koje posedujem. Jedini izvor istine za naziv, podrazumevanu
 *                  torbu, količinu i fotografiju.
 *   PODRAZUMEVANO — grupe (uvek, smeštaj, dužina, aktivnost) koje POKAZUJU na katalog.
 *                  Živa veza: izmena kataloga se vidi u grupi.
 *   PUTOVANJA    — SNIMCI. Duboko kopirani i denormalizovani pri kreiranju, pa izmena
 *                  kataloga ili podrazumevanog sadržaja ne dira putovanje koje postoji.
 *
 * Svaki red nosi `uuid` i `updatedAt`. Bez stabilnog identiteta reda aditivni uvoz ne
 * postoji — auto-increment `id` je lokalan i posle uvoza znači nešto drugo. Poklapanje
 * pri uvozu ide prvo po UUID-u, pa po prirodnom ključu.
 */

fun newUuid(): String = UUID.randomUUID().toString()

@Entity(
    tableName = "catalog_item",
    indices = [
        Index("uuid", unique = true),
        Index("normalizedName"),
        Index("isArchived"),
    ],
)
data class CatalogItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val name: String,
    /** Naziv bez dijakritike i interpunkcije. Nosilac poklapanja sličnih pri dodavanju. */
    val normalizedName: String,
    val kind: ItemKind = ItemKind.ITEM,
    val defaultBag: Bag = Bag.UNASSIGNED,
    val ruleType: RuleType = RuleType.UNSPECIFIED,
    val rulePer: Int? = null,
    val rulePlus: Int? = null,
    val ruleCap: Int? = null,
    val defaultSection: String? = null,
    val photoPath: String? = null,
    val note: String? = null,
    val timesUsed: Int = 0,
    val lastUsedAt: Long? = null,
    /**
     * Koliko puta je stavka ostala iza tebe. Brojač, a NE napomena — napomena je
     * korisnikovo polje i ne sme da se gazi. Diže stavku na vrh povratne sekcije.
     */
    val timesLeftBehind: Int = 0,
    val lastLeftBehindAt: Long? = null,
    /**
     * Ključ u seed JSON-u. Ostaje zauvek, i posle izmene: on je identitet stavke za
     * sledeći seed i za uvoz sa telefona na drugom jeziku. Da se brisao pri izmeni,
     * sledeća `seedVersion` bi vratila izmenjenu stavku kao duplikat.
     */
    val seedKey: String? = null,
    /**
     * Korisnik je menjao stavku: naziv je njegov i ne prevodi se pri promeni jezika,
     * a putovanja je dobijaju bez ključa. Vidi [translatableSeedKey].
     */
    val userEdited: Boolean = false,
    val isArchived: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Ključ koji stavka putovanja sme da ponese iz kataloga: samo dok je naziv seed-ov.
 * Izmenjena stavka nosi korisnikov naziv, pa ga promena jezika ne sme prepisati.
 * Jedino mesto ovog pravila: katalog i čarobnjak ga oba zovu.
 */
fun translatableSeedKey(seedKey: String?, userEdited: Boolean): String? =
    seedKey.takeUnless { userEdited }

fun CatalogItemEntity.translatableSeedKey(): String? = translatableSeedKey(seedKey, userEdited)

/** Neizmenjena seed stavka sa starim seed pravilom količine dobija tekuće. */
fun CatalogItemEntity.withCurrentRule(): CatalogItemEntity {
    val rule = DefaultContent.currentRule(ruleColumns(), translatableSeedKey())
    return copy(rulePer = rule.per, rulePlus = rule.plus, ruleCap = rule.cap)
}

/** Pravilo količine stavke kataloga u kolonskom obliku — jedno mesto za ovo mapiranje. */
fun CatalogItemEntity.ruleColumns() = QuantityRuleColumns(ruleType, rulePer, rulePlus, ruleCap)

@Entity(tableName = "traveller", indices = [Index("uuid", unique = true)])
data class TravellerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val name: String,
    /** Ključ seed putnika ("Ja" / "Me" su isti putnik), za seed i uvoz na drugom jeziku. */
    val seedKey: String? = null,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Aktivnost iz čarobnjaka (plaža, skijanje, ...). Ranije enum; sada red, jer korisnik
 * dodaje svoje i preimenuje postojeće. Seed aktivnost nosi `seedKey`: dok je
 * neizmenjena, naziv prati jezik aplikacije.
 */
@Entity(tableName = "activity", indices = [Index("uuid", unique = true)])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val name: String,
    val seedKey: String? = null,
    val userEdited: Boolean = false,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Jedna stavka kataloga u jednoj grupi podrazumevanog sadržaja: "uvek", smeštaj,
 * dužina ili aktivnost. Ovo je JEDINI izvor onoga što čarobnjak stavlja na novo
 * putovanje (ranije: zakucana pravila plus šabloni).
 *
 * Grupa je `groupKey` (vidi [rs.lausevic.stow.domain.DefaultGroup]); za aktivnost je
 * `groupKey = "activity"` i `activityId` pokazuje na nju, pa preimenovanje ili novi
 * UUID aktivnosti posle uvoza ne kidaju vezu.
 */
@Entity(
    tableName = "default_entry",
    foreignKeys = [
        ForeignKey(
            entity = CatalogItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["catalogItemId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ActivityEntity::class,
            parentColumns = ["id"],
            childColumns = ["activityId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("uuid", unique = true),
        Index("catalogItemId"),
        Index("activityId"),
        Index("groupKey"),
    ],
)
data class DefaultEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val groupKey: String,
    val activityId: Long? = null,
    val catalogItemId: Long,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Trag trajno obrisanog putovanja. Bez njega bi sledeći uvoz starije kopije vratio
 * putovanje koje je korisnik izbacio iz kante. Putuje u izvozu.
 */
@Entity(tableName = "tombstone")
data class TombstoneEntity(
    @PrimaryKey val uuid: String,
    val deletedAt: Long,
    val updatedAt: Long = deletedAt,
)

@Entity(tableName = "trip", indices = [Index("uuid", unique = true), Index("isArchived")])
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val name: String,
    val destination: String? = null,
    /** Epoch dan. `null` znači putovanje bez datuma — pravila po noći tada ostaju tekst. */
    val startDate: Long? = null,
    val endDate: Long? = null,
    val accommodation: Accommodation = Accommodation.HOTEL,
    val mode: TripMode = TripMode.PACKING,
    val createdAt: Long = System.currentTimeMillis(),
    /**
     * Trenutak u kome je povratak proglašen završenim. Bez ove tačke aplikacija nikad ne
     * zna da je putovanje gotovo, pa se brojač zaboravljanja nikad ne uveća.
     */
    val completedAt: Long? = null,
    val isArchived: Boolean = false,
    /**
     * U kanti od ovog trenutka. Putovanje u kanti ne vidi se nigde osim u kanti (ni u
     * nabavci ni u vidžetu) i samo se trajno briše posle [TRASH_DAYS] dana.
     */
    val deletedAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Koliko dana putovanje stoji u kanti pre nego što se samo obriše. */
const val TRASH_DAYS = 30

@Entity(
    tableName = "trip_section",
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("uuid", unique = true), Index("tripId")],
)
data class TripSectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val tripId: Long,
    val title: String,
    /**
     * Ključ u seed JSON-u, prepisan sa seed sekcije. Dok postoji, naslov prati jezik
     * aplikacije; sekcija koju je korisnik napravio ga nema i ostaje kako ju je nazvao.
     */
    val seedKey: String? = null,
    val phase: SectionPhase = SectionPhase.PACKING,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Snimak jedne stavke na putovanju. Denormalizovan namerno: `title` je kopija, ne veza.
 *
 * `catalogItemId` postoji samo radi porekla i statistike i sme da bude `null` — arhivirana
 * ili obrisana stavka kataloga ne sme da odnese red sa sobom (otud `SET_NULL`).
 */
@Entity(
    tableName = "trip_item",
    foreignKeys = [
        ForeignKey(
            entity = TripSectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["tripSectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CatalogItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["catalogItemId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = TravellerEntity::class,
            parentColumns = ["id"],
            childColumns = ["assigneeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index("uuid", unique = true),
        Index("tripSectionId"),
        Index("catalogItemId"),
        Index("assigneeId"),
        Index("packStatus"),
    ],
)
data class TripItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = newUuid(),
    val tripSectionId: Long,
    val catalogItemId: Long? = null,
    val title: String,
    val note: String? = null,
    val kind: ItemKind = ItemKind.ITEM,
    /** Razrešen broj komada, ili `null` kad broj nema smisla. */
    val quantityCount: Int? = null,
    /** Broj je korisnik sam podesio: prikazuje se kao ručni i preračun noći ga ne menja bez pitanja. */
    val quantityManual: Boolean = false,
    /*
     * Pravilo se zamrzava uz stavku, ali se NE upisuje kao tekst: tekst bi zamrznuo i
     * jezik, pa bi "1 po noći, +1" ostalo na srpskom i posle prebacivanja na engleski.
     * Ovako se ljudski oblik sastavlja iz resursa u trenutku prikaza.
     */
    val ruleType: RuleType = RuleType.UNSPECIFIED,
    val rulePer: Int? = null,
    val rulePlus: Int? = null,
    val ruleCap: Int? = null,
    val bag: Bag = Bag.UNASSIGNED,
    val packStatus: PackStatus = PackStatus.TO_PACK,
    /** `null` = zajedničko ili nedodeljeno. */
    val assigneeId: Long? = null,
    /**
     * Druga osa, namerno odvojena od `packStatus`. Pakovanje i povratak su dva različita
     * prolaza kroz istu listu; spajanje bi pitanje "šta nisam doneo kući" učinilo neodgovorivim.
     */
    val isReturned: Boolean = false,
    /** ID pravila čarobnjaka, npr. `nights.gte5.rotation`. Nikad rečenica — vidi napomenu gore. */
    val ruleId: String? = null,
    val ruleArgs: String? = null,
    /**
     * Ključ u seed JSON-u, prepisan sa kataloške stavke pri pravljenju putovanja.
     *
     * Dok postoji, naziv prati jezik aplikacije — pre-setovana stavka je ista stvar na
     * oba jezika, pa nema razloga da putovanje zauvek ostane na jeziku na kom je
     * napravljeno. Stavka koju je korisnik sam ukucao ga nema i **nikad se ne prevodi**;
     * automatskog prevodioca nema i neće ga biti, postoje samo dva spiska.
     */
    val seedKey: String? = null,
    val sortOrder: Int = 0,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    /** Nula komada: stavka ostaje na listi, ali ne ulazi u zbir, napredak, nabavku ni PDF. */
    val counted: Boolean get() = quantityCount != 0
}

/** Zamrznuto pravilo stavke putovanja u kolonskom obliku. */
fun TripItemEntity.ruleColumns() = QuantityRuleColumns(ruleType, rulePer, rulePlus, ruleCap)
