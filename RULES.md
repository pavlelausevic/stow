# Rules: default contents, trip editing, calendar, trash

One row per rule: situation, then what must happen. Every row has a test; the test name
starts with the row id. A change to behaviour changes this table in the same commit.

## Default contents (what the wizard puts on a new trip)

Tests: `DefaultContentPropertyTest`, `SeedAndTransferTest`.

| Id | Situation | Expected |
|---|---|---|
| D1 | Any new trip that is not an empty list | Every item in the **Always** group |
| D2 | Accommodation chosen | Plus the items of that accommodation's group (hotel, apartment, camping, family) |
| D3 | 5 nights or more / 14 nights or more | Plus the items of the "5+ nights" group / plus the "14+ nights" group as well. No dates: neither |
| D4 | Activities chosen | Plus the items of each chosen activity, in the order activities are listed in Settings (not the order they were tapped) |
| D4a | Seed 3 on a catalogue that had the old wizard | For every accommodation, 1–30 nights or none, and every subset of the six original activities, the list is item-for-item the one the old wizard made, with the same reason recorded on each item |
| D5 | The same catalogue item in several groups | It appears once, credited to the first group in the order D1–D4 |
| D6 | The same answers twice | The same list |
| D7 | The wizard preview | Counts exactly the items that creating the trip adds; an archived catalogue item is in neither |
| D8 | A custom activity | Adds what the user put in it; an item that is already in Always stays credited to Always |
| D9 | Seed underwear and socks the user has not edited | Days of the trip + 1 (nights + 2), no upper limit, on any length; shown as "1 per day, 1 spare". An edited catalogue item keeps its own rule |
| D10 | "Empty list" switched on | The trip is created with no items |
| D11 | Seed runs again (app update) | Nothing is duplicated; a group the user changed or emptied is not refilled |

Where an item goes on the trip (`TripLayout`, tests `L1`–`L4`):

| Id | Situation | Expected |
|---|---|---|
| L1 | Catalogue section title matches a built-in section in either language | That section |
| L2 | Catalogue section is the user's own | A section with that title |
| L3 | No catalogue section | The item's seed section, else "Everything else" |
| L4 | Section order | Built-in sections in seed order, then the user's in order of appearance, then "Everything else" |

## Adding to a trip

Tests: `DatabaseTest` (`A1`).

| Id | Situation | Expected |
|---|---|---|
| A1 | A catalogue item that is already on the trip is added again (typed or tapped) | Nothing is added; the sheet says it is already on the trip |
| A2 | A typed name that is not in the catalogue | Asked whether it goes into the catalogue too; either way it goes on the trip |
| A3 | A new catalogue item is being named (three letters or more) | Up to three existing items are offered: nearly the same names first, then names containing what was typed. Saving anyway is allowed |

## Editing a trip

Tests: `TripRulesPropertyTest` (`E1`–`E3`), `DatabaseTest`.

| Id | Situation | Expected |
|---|---|---|
| E1 | Name or destination changed | Saved; nothing on the list changes |
| E2 | Dates changed and some per-night quantities would change | Asked first: recalculate or keep (hand-set numbers: Q3). Only items with a per-night rule change; nothing is added or removed. An edit that keeps the number of nights never asks, also after "keep" |
| E3 | Recalculated twice for the same nights | The second pass changes nothing |
| E4 | A trip made with the old underwear and socks rule (per night + 1, at most 10) | Stays as it is. A change of nights offers the new numbers (E2); keeping them changes nothing. A copy of the trip uses the new rule |

## Quantity set by hand

Tests: `TripRulesPropertyTest` (`Q1`–`Q5`), `SeedAndTransferTest` (`Q1`–`Q6`), `MigrationTest`.

| Id | Situation | Expected |
|---|---|---|
| Q1 | "+" or "−" on an item (not a task), on a trip being packed | The number changes by one, between 1 and 99; above the suggested number too; an item with no number starts at 1 |
| Q2 | The number differs from the suggested one | The row says it was set by hand instead of the per-night rule; "Back to suggested" removes it. Equal to the suggested number: not set by hand |
| Q3 | The number of nights changes so the suggestion for a hand-set item changes | Asked: recalculate the others and keep mine, recalculate all, or keep everything. Only hand-set items affected: use suggested, or keep |
| Q4 | Edit that does not change the number of nights | No question about hand-set items |
| Q5 | Dates removed | A hand-set number stays |
| Q6 | Trip copied, or exported and imported | The number and the "by hand" mark go with it |
| Q7 | "−" at one | The number becomes 0: the item stays on the list, dimmed, and is left out of totals, progress, the shopping list, the widget and the PDF; in the return list it is "not taken" |
| Q8 | A new item lands on a trip | It belongs to "Me". "Shared" is chosen by hand; a copy of a trip keeps each item's choice. Items already on trips are not changed |
| W1 | A traveller from the built-in two is shown (screens, PDF) | "Me" or "Ja" by the app language, whatever the stored name is, also after an update or a language change |

## Calendar under the nights field

Tests: `TripRulesPropertyTest` (`K1`–`K3`).

| Id | Situation | Expected |
|---|---|---|
| K1 | A month is shown | Every day once, under its weekday, weeks start on Monday |
| K2 | A start day is tapped with N nights | N + 1 days are marked: departure, the days between, return |
| K3 | Nights field empty | No dates; the trip is saved without dates |
| K4 | Nights typed outside 1–365 | Cannot be saved or go to the next step; dates are never dropped silently |

## Archive and trash

Tests: `TripRulesPropertyTest` (`T1`), `SeedAndTransferTest`, `DatabaseTest`.

| Id | Situation | Expected |
|---|---|---|
| T1 | A trip in the trash | Shows days left, from 30 down to 1, never 0 |
| T2 | 30 days in the trash | Deleted on the next app start |
| T3 | Archived or in the trash | Not in the shopping list, not on the widget, not counted as active |
| T4 | Moved to the trash | "Undo" for 5 seconds restores it |
| T5 | Deleted forever | Only from the trash, after confirmation; leaves a record that goes into the backup |
| T6 | Import | Never deletes. A trip deleted forever on the other phone goes to the trash here; a trip already deleted forever here is not brought back |
| T7 | A trip that came into the trash by import is restored | It is the user's again: the next backup carries it and it is not skipped |
| T8 | Import of a trip item that is as old as the local one | The local item stays (an app update may have completed it); only a newer item in the backup changes it |

## Activity chips

Tests: `TripRulesPropertyTest` (`J1`).

| Id | Situation | Expected |
|---|---|---|
| J1 | Chips of any length | Rows filled in order; a chip is never narrower than its text; every row reaches both margins |

## Long press

| # | Situation | What happens |
|---|---|---|
| I1 | Long press on an item while packing | Menu: mark "to buy" (or remove the mark), assign traveller, change bag (not for tasks), remove. None while returning or reordering |
| I2 | An item is removed | "Undo" for 5 seconds puts the same item back; a line on the bar runs out with the time |
| I3 | Long press on a trip in the list | The same menu as the trip's three dots: edit, copy, archive, trash |

## Widget

| # | Situation | What happens |
|---|---|---|
| V1 | The widget is shown | Title, progress, then every unpacked item; as many rows as the height holds are visible, the rest scroll. A tap opens the app |
