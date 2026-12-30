package rs.lausevic.stow

import org.junit.Assert.assertEquals
import org.junit.Test
import rs.lausevic.stow.domain.TripBadge

class TripBadgeTest {
    @Test fun badgeFollowsArchiveAndClosing() {
        assertEquals(TripBadge.NONE, TripBadge.of(isArchived = false, completedAt = null))
        assertEquals(TripBadge.CLOSED, TripBadge.of(isArchived = false, completedAt = 5L))
        assertEquals(TripBadge.ARCHIVED, TripBadge.of(isArchived = true, completedAt = null))
        assertEquals(TripBadge.ARCHIVED, TripBadge.of(isArchived = true, completedAt = 5L))
    }
}
