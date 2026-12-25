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
            DB, 3, true, StowDatabase.MIGRATION_1_2, StowDatabase.MIGRATION_2_3,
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

    private companion object {
        const val DB = "migration-test.db"
    }
}
