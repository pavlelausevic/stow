package rs.lausevic.stow

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * Ekran koji sklapa "N stavki · M putovanja" mora da sklapa dve množine, ne dva broja uz
 * fiksnu reč: "1 items · 1 trips" je bila greška iz prvog kruga. Ovde se proverava da svaki
 * oblik koji jezik traži postoji (en: one/other; sr: one/few/other) i da svaki nosi `%1$d`.
 */
class PluralsTest {
    private val res = File("src/main/res")

    private fun plurals(dir: String): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(res, "$dir/strings.xml"))
        val out = mutableMapOf<String, Map<String, String>>()
        val nodes = doc.getElementsByTagName("plurals")
        for (i in 0 until nodes.length) {
            val p = nodes.item(i) as Element
            val items = p.getElementsByTagName("item")
            out[p.getAttribute("name")] = (0 until items.length).associate {
                val item = items.item(it) as Element
                item.getAttribute("quantity") to item.textContent
            }
        }
        return out
    }

    private val needed = listOf("items_count", "tasks_count", "trips_count", "trips_active_count", "trips_archived_count")

    @Test fun englishHasOneAndOther() {
        val p = plurals("values")
        needed.forEach { name ->
            assertEquals(name, setOf("one", "other"), p.getValue(name).keys)
        }
    }

    @Test fun serbianHasOneFewAndOther() {
        val p = plurals("values-b+sr+Latn")
        needed.forEach { name ->
            assertEquals(name, setOf("one", "few", "other"), p.getValue(name).keys)
        }
    }

    @Test fun everyFormCarriesTheNumber() {
        listOf("values", "values-b+sr+Latn").forEach { dir ->
            plurals(dir).filterKeys { it in needed }.forEach { (name, forms) ->
                forms.forEach { (q, text) -> assertTrue("$dir $name/$q", "%1\$d" in text) }
            }
        }
    }
}
