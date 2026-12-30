// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import rs.lausevic.stow.data.db.TravellerEntity
import rs.lausevic.stow.domain.TravellerNames

/** W1: seed putnik se zove po jeziku aplikacije, ma šta pisalo u bazi. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TravellerNamesTest {

    private fun names(): List<String> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Baza upisana na drugom jeziku (stara instalacija), plus ručno upisan putnik.
        return listOf(
            TravellerEntity(name = "Me", seedKey = "traveller_1"),
            TravellerEntity(name = "Ja", seedKey = "traveller_1"),
            TravellerEntity(name = "Partner", seedKey = "traveller_2"),
            TravellerEntity(name = "Me"),
        ).map { TravellerNames.localized(it, context).name }
    }

    @Test
    fun `seed travellers follow the language, also after it changes`() {
        RuntimeEnvironment.setQualifiers("b+sr+Latn")
        assertEquals(listOf("Ja", "Ja", "Partner", "Me"), names())
        RuntimeEnvironment.setQualifiers("en")
        assertEquals(listOf("Me", "Me", "Partner", "Me"), names())
    }
}
