package rs.lausevic.stow

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import rs.lausevic.stow.domain.DateFormats

class DateFormatsTest {
    private val day = LocalDate.of(2026, 12, 28)
    private val en = Locale.forLanguageTag("en")
    private val sr = Locale.forLanguageTag("sr-Latn")

    @Test fun formatFollowsTheGivenLocaleNotTheDefault() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(sr)
            val first = day.format(DateFormats.dayMonth(en))
            Locale.setDefault(en)
            val second = day.format(DateFormats.dayMonth(en))
            assertEquals("28 Dec", first)
            assertEquals(first, second)
        } finally {
            Locale.setDefault(saved)
        }
    }

    @Test fun languagesDiffer() {
        assertNotEquals(day.format(DateFormats.dayMonth(en)), day.format(DateFormats.dayMonth(sr)))
        assertEquals("28 Dec 2026", day.format(DateFormats.dayMonthYear(en)))
    }
}
