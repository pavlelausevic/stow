// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import android.content.Context
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.TravellerEntity

/**
 * Ime putnika za prikaz. Seed putnik se zove po jeziku aplikacije, bez obzira na kom je
 * jeziku upisan u bazu; ostali se zovu kako su upisani. Jedino mesto ovog pravila: ekrani
 * i PDF dobijaju već prevedene redove.
 */
object TravellerNames {

    fun localized(traveller: TravellerEntity, context: Context): TravellerEntity {
        val name = when (traveller.seedKey) {
            DefaultContent.DEFAULT_TRAVELLER -> R.string.traveller_me
            "traveller_2" -> R.string.traveller_partner
            else -> return traveller
        }
        return traveller.copy(name = context.getString(name))
    }
}
