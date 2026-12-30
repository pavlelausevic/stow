// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.room.TypeConverters

/**
 * Šema je kompletna od prve verzije — katalog, putnici, obe ose stanja i faze sekcija.
 * Naknadno dodavanje kataloga značilo bi prepisivanje svakog ekrana, pa se plaća odmah.
 *
 * `exportSchema = true`, a `schemas/` se commit-uje: bez toga migracioni testovi nemaju
 * na šta da se oslone.
 */
@Database(
    entities = [
        CatalogItemEntity::class,
        TravellerEntity::class,
        ActivityEntity::class,
        DefaultEntryEntity::class,
        TombstoneEntity::class,
        TripEntity::class,
        TripSectionEntity::class,
        TripItemEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class StowDatabase : RoomDatabase() {

    abstract fun catalogDao(): CatalogDao
    abstract fun travellerDao(): TravellerDao
    abstract fun defaultsDao(): DefaultsDao
    abstract fun tripDao(): TripDao

    companion object {
        const val NAME = "stow.db"

        /**
         * 1 → 2: `seedKey` na sekcijama i stavkama putovanja.
         *
         * Bez njega je putovanje zauvek ostajalo na jeziku na kom je napravljeno, i
         * prebacivanje aplikacije na drugi jezik je menjalo katalog a ne i listu.
         *
         * Postojeća putovanja se popunjavaju unazad: stavka preko `catalogItemId`, jer
         * kataloška stavka već nosi ključ; sekcija po naslovu, jer veze sa šablonom
         * nema. Poklapanje po naslovu radi dok jezik nije menjan od pravljenja putovanja
         * — najbolje što se može, a ništa se ne kvari ako promaši: takva sekcija samo
         * ostane neprevedena, kao i do sada.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trip_item ADD COLUMN seedKey TEXT")
                db.execSQL("ALTER TABLE trip_section ADD COLUMN seedKey TEXT")
                db.execSQL(
                    """
                    UPDATE trip_item SET seedKey = (
                        SELECT c.seedKey FROM catalog_item c WHERE c.id = trip_item.catalogItemId
                    ) WHERE catalogItemId IS NOT NULL
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    UPDATE trip_section SET seedKey = (
                        SELECT s.seedKey FROM template_section s
                        WHERE s.title = trip_section.title AND s.seedKey IS NOT NULL
                        LIMIT 1
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * 2 → 3: `catalog_item.userEdited` i `traveller.seedKey`.
         *
         * Izmena stavke je ranije BRISALA `seedKey`, pa je sledeća `seedVersion` vraćala
         * izmenjenu stavku kao duplikat, a uvoz sa telefona na drugom jeziku nije imao po
         * čemu da je poveže. Sada ključ ostaje, a "korisnik menjao" je zaseban flag.
         * Ranije izmenjene stavke se ne mogu prepoznati ovde; seed ih nalazi po nazivu
         * (`SeedRepository.apply`), a putnike po nazivu na oba jezika.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE catalog_item ADD COLUMN userEdited INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE traveller ADD COLUMN seedKey TEXT")
            }
        }

        /**
         * 3 → 4: podrazumevani sadržaj umesto šablona, aktivnosti kao redovi, kanta.
         *
         * Šabloni nikad nisu bili izmenljivi u aplikaciji (samo seed Hotel i Apartman), pa
         * njihovim brisanjem ne nestaje ništa korisnikovo; njihov sadržaj seed 3 ponovo
         * pravi kao grupe podrazumevanog sadržaja. `trip` se prepisuje bez kolone
         * `sourceTemplateId` (SQLite ne briše kolonu sa stranim ključem); stranih ključeva
         * u ovom trenutku nema (Room ih uključuje tek posle migracije), pa sekcije i
         * stavke putovanja ostaju netaknute, a `foreign_key_check` posle migracije to proverava.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                MIGRATION_3_4_SQL.forEach(db::execSQL)
            }
        }

        /** 4 → 5: ručno podešena količina na stavci putovanja. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trip_item ADD COLUMN quantityManual INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): StowDatabase =
            Room.databaseBuilder(context.applicationContext, StowDatabase::class.java, NAME)
                // Strani ključevi nisu ukras: TripItem.catalogItemId je SET_NULL, pa
                // arhivirana stavka kataloga ne sme da odnese red putovanja sa sobom.
                // Room sam uključuje `PRAGMA foreign_keys` čim neki entitet ima strani
                // ključ, pa zaseban callback za to ne treba.
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}

private val MIGRATION_3_4_SQL = listOf(
    "CREATE TABLE IF NOT EXISTS `activity` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uuid` TEXT NOT NULL, " +
        "`name` TEXT NOT NULL, `seedKey` TEXT, `userEdited` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, " +
        "`updatedAt` INTEGER NOT NULL)",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_activity_uuid` ON `activity` (`uuid`)",
    "CREATE TABLE IF NOT EXISTS `default_entry` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
        "`uuid` TEXT NOT NULL, `groupKey` TEXT NOT NULL, `activityId` INTEGER, `catalogItemId` INTEGER NOT NULL, " +
        "`sortOrder` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
        "FOREIGN KEY(`catalogItemId`) REFERENCES `catalog_item`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
        "FOREIGN KEY(`activityId`) REFERENCES `activity`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_default_entry_uuid` ON `default_entry` (`uuid`)",
    "CREATE INDEX IF NOT EXISTS `index_default_entry_catalogItemId` ON `default_entry` (`catalogItemId`)",
    "CREATE INDEX IF NOT EXISTS `index_default_entry_activityId` ON `default_entry` (`activityId`)",
    "CREATE INDEX IF NOT EXISTS `index_default_entry_groupKey` ON `default_entry` (`groupKey`)",
    "CREATE TABLE IF NOT EXISTS `tombstone` (`uuid` TEXT NOT NULL, `deletedAt` INTEGER NOT NULL, " +
        "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`uuid`))",
    "CREATE TABLE IF NOT EXISTS `trip_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `uuid` TEXT NOT NULL, " +
        "`name` TEXT NOT NULL, `destination` TEXT, `startDate` INTEGER, `endDate` INTEGER, " +
        "`accommodation` TEXT NOT NULL, `mode` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `completedAt` INTEGER, " +
        "`isArchived` INTEGER NOT NULL, `deletedAt` INTEGER, `updatedAt` INTEGER NOT NULL)",
    "INSERT INTO `trip_new` (id, uuid, name, destination, startDate, endDate, accommodation, mode, createdAt, " +
        "completedAt, isArchived, deletedAt, updatedAt) SELECT id, uuid, name, destination, startDate, endDate, " +
        "accommodation, mode, createdAt, completedAt, isArchived, NULL, updatedAt FROM `trip`",
    "DROP TABLE `trip`",
    "ALTER TABLE `trip_new` RENAME TO `trip`",
    "CREATE UNIQUE INDEX IF NOT EXISTS `index_trip_uuid` ON `trip` (`uuid`)",
    "CREATE INDEX IF NOT EXISTS `index_trip_isArchived` ON `trip` (`isArchived`)",
    // Stari čarobnjak je za 14+ noći zamrzavao čarape i veš kao "fiksno 10". Sada je 10
    // pravilo dužine nad pravilom po noći, pa im se vraća pravilo iz kataloga (broj ostaje
    // 10) i izmena datuma ih opet preračunava.
    "UPDATE `trip_item` SET ruleType = (SELECT c.ruleType FROM catalog_item c WHERE c.id = trip_item.catalogItemId), " +
        "rulePer = (SELECT c.rulePer FROM catalog_item c WHERE c.id = trip_item.catalogItemId), " +
        "rulePlus = (SELECT c.rulePlus FROM catalog_item c WHERE c.id = trip_item.catalogItemId), " +
        "ruleCap = (SELECT c.ruleCap FROM catalog_item c WHERE c.id = trip_item.catalogItemId) " +
        "WHERE ruleType = 'FIXED' AND rulePer = 10 AND catalogItemId IN " +
        "(SELECT id FROM catalog_item WHERE seedKey IN ('underwear', 'socks') AND ruleType = 'PER_NIGHTS')",
    "DROP TABLE IF EXISTS `template_entry`",
    "DROP TABLE IF EXISTS `template_section`",
    "DROP TABLE IF EXISTS `template`",
)
