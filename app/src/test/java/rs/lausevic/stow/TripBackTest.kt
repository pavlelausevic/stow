package rs.lausevic.stow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import rs.lausevic.stow.domain.TripBack

class TripBackTest {
    private val queries = listOf("", "pas", "  ")

    @Test fun backClosesWhatIsOpenAndClearsTheQuery() {
        for (s in listOf(true, false)) for (r in listOf(true, false)) for (q in queries) {
            val next = TripBack.close(TripBack.State(s, r, q))
            if (s || r) assertEquals(TripBack.State(false, false, ""), next)
            else assertNull("nothing open leaves the screen: q='$q'", next)
        }
    }

    @Test fun secondBackLeavesTheScreen() {
        val first = TripBack.close(TripBack.State(searching = true, reordering = false, query = "pas"))!!
        assertNull(TripBack.close(first))
    }
}
