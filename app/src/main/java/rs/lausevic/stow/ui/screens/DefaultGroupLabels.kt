// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import rs.lausevic.stow.R
import rs.lausevic.stow.data.db.ActivityEntity
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.DefaultGroup

/** Naziv grupe podrazumevanog sadržaja. Isti u čarobnjaku i u podešavanjima. */
@Composable
fun groupName(group: DefaultGroup, activities: List<ActivityEntity>): String = when (group) {
    DefaultGroup.Always -> stringResource(R.string.group_always)
    is DefaultGroup.Stay -> accommodationLabel(group.accommodation)
    is DefaultGroup.Nights -> stringResource(R.string.group_nights, group.min)
    is DefaultGroup.Activity -> activities.firstOrNull { it.id == group.activityId }?.name.orEmpty()
}

@Composable
fun accommodationLabel(accommodation: Accommodation): String = when (accommodation) {
    Accommodation.HOTEL -> stringResource(R.string.accommodation_hotel)
    Accommodation.APARTMENT -> stringResource(R.string.accommodation_apartment)
    Accommodation.CAMPING -> stringResource(R.string.accommodation_camping)
    Accommodation.FAMILY -> stringResource(R.string.accommodation_family)
}

/**
 * "Zašto je ovo ovde?" za stavku putovanja: rečenica uz grupu iz koje je stavka došla.
 * `ruleId` aktivnosti nosi seed ključ ili UUID aktivnosti, pa se naziv čita živ.
 */
@Composable
fun ruleSentence(ruleId: String?, activities: List<ActivityEntity>): String = when {
    ruleId == null -> stringResource(R.string.why_manual)
    ruleId == DefaultContent.RULE_CORE -> stringResource(R.string.rule_core)
    ruleId == DefaultContent.RULE_NIGHTS_GTE5 -> stringResource(R.string.rule_nights_gte5)
    ruleId == DefaultContent.RULE_NIGHTS_GTE14 -> stringResource(R.string.rule_nights_gte14)
    ruleId.startsWith("accommodation.") -> {
        val accommodation = Accommodation.entries.firstOrNull { "accommodation." + it.name.lowercase() == ruleId }
        if (accommodation != null) {
            stringResource(R.string.rule_accommodation, accommodationLabel(accommodation))
        } else {
            stringResource(R.string.why_defaults)
        }
    }
    ruleId.startsWith(DefaultContent.RULE_ACTIVITY_PREFIX) -> {
        val key = ruleId.removePrefix(DefaultContent.RULE_ACTIVITY_PREFIX)
        val activity = activities.firstOrNull { it.seedKey == key || it.uuid == key }
        if (activity != null) {
            stringResource(R.string.rule_activity, activity.name)
        } else {
            stringResource(R.string.why_defaults)
        }
    }
    else -> stringResource(R.string.why_defaults)
}
