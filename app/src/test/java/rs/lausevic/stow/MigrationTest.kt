// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rs.lausevic.stow.data.db.StowDatabase

/**
 * Migracije nad pravim šemama iz `schemas/`: baza napravljena verzijom 1 mora da stigne
 * do tekuće verzije sa podacima i sa šemom koju Room očekuje.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        StowDatabase::class.java,
    )

    @Test
    fun `a version 1 database migrates to the current schema and keeps its rows`() {
        helper.createDatabase(DB, 1).apply {
            execSQL(
                """
                INSERT INTO catalog_item (id, uuid, name, normalizedName, kind, defaultBag, ruleType,
                    timesUsed, timesLeftBehind, seedKey, isArchived, updatedAt)
                VALUES (1, 'c1', 'Pasoš', 'pasos', 'ITEM', 'PERSONAL', 'FIXED', 3, 0, 'passport', 0, 1)
                """.trimIndent(),
            )
            execSQL("INSERT INTO traveller (id, uuid, name, sortOrder, updatedAt) VALUES (1, 't1', 'Ja', 0, 1)")
            close()
        }

        val db = helper.runMigrationsAndValidate(
            DB, 5, true, StowDatabase.MIGRATION_1_2, StowDatabase.MIGRATION_2_3, StowDatabase.MIGRATION_3_4,
            StowDatabase.MIGRATION_4_5,
        )

        db.query("SELECT name, timesUsed, seedKey, userEdited FROM catalog_item").use { c ->
            c.moveToFirst()
            assertEquals("Pasoš", c.getString(0))
            assertEquals(3, c.getInt(1))
            assertEquals("passport", c.getString(2))
            assertEquals("nova kolona počinje kao netaknuto", 0, c.getInt(3))
        }
        db.query("SELECT name, seedKey FROM traveller").use { c ->
            c.moveToFirst()
            assertEquals("Ja", c.getString(0))
            assertEquals(true, c.isNull(1))
        }
    }

    @Test
    fun `version 3 trips keep their sections and items and the templates go away`() {
        helper.createDatabase(DB, 3).apply {
            execSQL(
                """
                INSERT INTO catalog_item (id, uuid, name, normalizedName, kind, defaultBag, ruleType,
                    timesUsed, timesLeftBehind, seedKey, isArchived, userEdited, updatedAt)
                VALUES (1, 'c1', 'Pasoš', 'pasos', 'ITEM', 'PERSONAL', 'FIXED', 3, 0, 'passport', 0, 0, 1)
                """.trimIndent(),
            )
            execSQL(
                """
                INSERT INTO catalog_item (id, uuid, name, normalizedName, kind, defaultBag, ruleType, rulePer,
                    rulePlus, ruleCap, timesUsed, timesLeftBehind, seedKey, isArchived, userEdited, updatedAt)
                VALUES (2, 'c2', 'Čarape', 'carape', 'ITEM', 'CHECKED', 'PER_NIGHTS', 1, 1, 10, 0, 0, 'socks', 0, 0, 1)
                """.trimIndent(),
            )
            execSQL(
                "INSERT INTO template (id, uuid, name, seedKey, isBuiltIn, sortOrder, updatedAt) " +
                    "VALUES (1, 'tp1', 'Hotel', 'hotel', 1, 0, 1)",
            )
            execSQL(
                """
                INSERT INTO trip (id, uuid, name, destination, startDate, endDate, accommodation, mode,
                    sourceTemplateId, isArchived, completedAt, createdAt, updatedAt)
                VALUES (1, 'tr1', 'Split', 'Split', 20000, 20007, 'APARTMENT', 'PACKING', 1, 0, NULL, 1, 1)
                """.trimIndent(),
            )
            execSQL(
                "INSERT INTO trip_section (id, uuid, tripId, title, phase, sortOrder, updatedAt) " +
                    "VALUES (1, 's1', 1, 'Dokumenta', 'PACKING', 0, 1)",
            )
            execSQL(
                """
                INSERT INTO trip_item (id, uuid, tripSectionId, catalogItemId, title, kind, ruleType, bag,
                    packStatus, isReturned, sortOrder, updatedAt)
                VALUES (1, 'i1', 1, 1, 'Pasoš', 'ITEM', 'FIXED', 'PERSONAL', 'PACKED', 0, 0, 1)
                """.trimIndent(),
            )
            // Stari čarobnjak, 20 noći: čarape zamrznute kao fiksno 10.
            execSQL(
                """
                INSERT INTO trip_item (id, uuid, tripSectionId, catalogItemId, title, kind, quantityCount, ruleType,
                    rulePer, bag, packStatus, isReturned, sortOrder, updatedAt)
                VALUES (2, 'i2', 1, 2, 'Čarape', 'ITEM', 10, 'FIXED', 10, 'CHECKED', 'TO_PACK', 0, 1, 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(DB, 4, true, StowDatabase.MIGRATION_3_4)

        db.query("SELECT name, startDate, deletedAt FROM trip").use { c ->
            c.moveToFirst()
            assertEquals("Split", c.getString(0))
            assertEquals(20000L, c.getLong(1))
            assertEquals("novo putovanje nije u kanti", true, c.isNull(2))
        }
        db.query("SELECT i.title, i.packStatus FROM trip_item i JOIN trip_section s ON s.id = i.tripSectionId").use { c ->
            c.moveToFirst()
            assertEquals("stavka i njeno stanje prežive", "Pasoš", c.getString(0))
            assertEquals("PACKED", c.getString(1))
        }
        db.query("SELECT quantityCount, ruleType, rulePer, rulePlus FROM trip_item WHERE id = 2").use { c ->
            c.moveToFirst()
            assertEquals("broj ostaje", 10, c.getInt(0))
            assertEquals("pravilo po noći se vraća", "PER_NIGHTS", c.getString(1))
            assertEquals(1, c.getInt(2))
            assertEquals(1, c.getInt(3))
        }
        db.query("SELECT ruleType FROM trip_item WHERE id = 1").use { c ->
            c.moveToFirst()
            assertEquals("ostale stavke se ne diraju", "FIXED", c.getString(0))
        }
        db.query("PRAGMA foreign_key_check").use { c ->
            assertEquals("nijedna strana veza ne pokazuje u prazno", 0, c.count)
        }
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name LIKE 'template%'").use { c ->
            assertEquals("šabloni su uklonjeni", 0, c.count)
        }
    }

    @Test
    fun `version 4 trip items keep their quantity and start as not set by hand`() {
        helper.createDatabase(DB, 4).apply {
            execSQL(
                "INSERT INTO trip (id, uuid, name, accommodation, mode, createdAt, isArchived, updatedAt) " +
                    "VALUES (1, 'tr1', 'Split', 'HOTEL', 'PACKING', 1, 0, 1)",
            )
            execSQL(
                "INSERT INTO trip_section (id, uuid, tripId, title, phase, sortOrder, updatedAt) " +
                    "VALUES (1, 's1', 1, 'Odeća', 'PACKING', 0, 1)",
            )
            execSQL(
                """
                INSERT INTO trip_item (id, uuid, tripSectionId, title, kind, quantityCount, ruleType, bag,
                    packStatus, isReturned, sortOrder, updatedAt)
                VALUES (1, 'i1', 1, 'Čarape', 'ITEM', 10, 'FIXED', 'CHECKED', 'PACKED', 0, 0, 1)
                """.trimIndent(),
            )
            close()
        }

        val db = helper.runMigrationsAndValidate(DB, 5, true, StowDatabase.MIGRATION_4_5)

        db.query("SELECT quantityCount, quantityManual, packStatus FROM trip_item").use { c ->
            c.moveToFirst()
            assertEquals(10, c.getInt(0))
            assertEquals(0, c.getInt(1))
            assertEquals("PACKED", c.getString(2))
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
