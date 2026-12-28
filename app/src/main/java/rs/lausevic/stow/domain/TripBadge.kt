// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

/**
 * Oznaka na kartici zatvorenog putovanja. Zatvoreno putovanje vraćeno iz arhive nije
 * arhivirano, pa mu ne piše "Arhivirano": piše "Završeno".
 */
enum class TripBadge {
    NONE, CLOSED, ARCHIVED;

    companion object {
        fun of(isArchived: Boolean, completedAt: Long?): TripBadge = when {
            isArchived -> ARCHIVED
            completedAt != null -> CLOSED
            else -> NONE
        }
    }
}
