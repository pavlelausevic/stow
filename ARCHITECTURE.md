# Architecture

## Three layers, and why the split is the point

```
CATALOGUE ──referenced by──> DEFAULT CONTENTS ──deep-copied into──> TRIPS
(what you own)               (what goes when)                       (snapshots)
```

**Catalogue** — `CatalogItemEntity`. The single source of truth for a thing you own: its
name, default bag, default quantity rule, suggested section, photo, and the counters
`timesUsed` / `timesLeftBehind`. Items are archived, never hard-deleted, because trips
reference them.

**Default contents** — `ActivityEntity` / `DefaultEntryEntity`. A group is a situation —
always, an accommodation, 5+ or 14+ nights, an activity — and each entry *points at* a
catalogue row. The link is live: rename something in the catalogue and every group shows
the new name immediately. The user edits the groups in Settings, picks from the whole
catalogue (including items they added), and can add and rename activities.

**Trips** — `TripEntity` / `TripSectionEntity` / `TripItemEntity`. A trip is a **snapshot**.
At creation the chosen groups are deep-copied and denormalised: `TripItem.title` is a copy of the
catalogue name, not a foreign key to it. `catalogItemId` survives only for provenance and
statistics, and is nullable with `ON DELETE SET NULL`, so archiving a catalogue item can
never take a trip row down with it.

A snapshot is a snapshot of *content*, not of language. `TripSection.seedKey` and
`TripItem.seedKey` carry the seed key across the deep copy, and switching the app language
rewrites exactly those rows — a hundred and forty seeded items are the same object under
two names and were never the user's words. A row they typed has no key and is never
rewritten; there is no translator here, only two lists.

Editing a catalogue item does **not** clear its seed key: the key is the item's identity for
the next seed version and for an import from a phone in the other language. Instead the item
is marked `userEdited`; from then on its name is not relocalised, and trips receive it
without a key. Before schema 3 an edit cleared the key; the seed finds such items by name in
either language and gives the key back.

The reason for the split is that a packing list is a historical record as much as a plan.
If you rename "Punjač za telefon" to "GaN punjač" in March, the trip you took in January
should still say what you actually packed.

## `packStatus` and `isReturned` are separate axes

They are two fields, not one state machine, and merging them was never on the table.

Packing and returning are different journeys over the same list. `packStatus` moves
`TO_BUY → TO_PACK → PACKED` on the way out; `isReturned` is a fresh boolean on the way
home. If they were one enum, the question *"what did I fail to bring home?"* would be
unanswerable — a `PACKED` item that never came back and a `PACKED` item that did would be
the same value.

`TO_BUY` exists for the same reason. Sunscreen used up, plasters expired, no adapter yet:
that is a pre-trip errand, not an unpacked item, and conflating the two is why people keep
a second list in another app. Trip progress therefore counts only `TO_PACK` and `PACKED`;
`TO_BUY` items are surfaced separately and never folded into the denominator.

### What the return list contains

The specification said the return list "starts fully unchecked" but not what fills it.
Filling it with everything is wrong: an item still marked `TO_BUY` was never bought, and
one still `TO_PACK` was never packed. **You cannot leave behind what you never brought.**

`ReturnList.build` therefore includes:

- everything from `RETURN`-phase sections (these are prompts like "cables behind the TV",
  which are never packed in the first place), and
- from `PACKING` / `BOTH` sections, only items with `packStatus == PACKED`, with tasks
  excluded — "water the plants" is not something you carry home.

Anything left over goes into a dimmed "not taken" group: visible, so nothing disappears
without explanation, but outside the denominator.

## The quantity rule engine

```kotlin
sealed interface QuantityRule {
    data class Fixed(val count: Int)
    data class PerNights(val perNights: Int, val plus: Int = 0, val cap: Int? = null)
    data object Unspecified
}
```

Rules are stored as four discrete columns (`ruleType`, `rulePer`, `rulePlus`, `ruleCap`),
not as a JSON blob: the set is closed and tiny, Room migrations over a JSON string are
painful, and columns allow the query *"every item with a per-night rule"*.

A rule is resolved against trip length **once**, at creation, and frozen into
`TripItem.quantityCount`. Socks are `PerNights(1, plus = 1, cap = 10)`; a passport is
`Fixed(1)`; salt is `Unspecified`. With no trip dates a `PerNights` rule resolves to
`null`, and the row shows its textual form instead of a number.

**The textual form is never stored.** The rule columns are frozen on the trip item and the
sentence is assembled from string resources at display time. Writing "1 per night, +1" into
the database would freeze the language too, so it would stay Serbian after the app was
switched to English. The same reasoning applies to `TripItem.ruleId`, which holds a stable
machine identifier such as `nights.gte5.rotation` rather than a human sentence.

## The wizard is rules, not a model

`DefaultContent.groupsFor(answers)` maps accommodation, nights and activities onto an
ordered list of groups, and `DefaultContent.select` turns them into items: each catalogue
item once, credited to the first group that names it. The same functions feed both the
preview shown *before* generation and the generation itself — a preview that was a second
implementation would eventually describe rules that do not run. The rules are tabled in
[RULES.md](RULES.md), one test per row.

The groups replaced two built-in templates and a hard-coded rule list. Seed version 3
writes the groups so that the wizard's output did not change: a property test runs every
accommodation, every length up to 30 nights and every subset of the original six
activities against the old rules, copied into the test as an oracle. The seed fills a
group only once, and only while it is empty, so an update never refills a group the user
emptied.

Each trip item records the group as a stable id (`activity.ski`, `nights.gte5.rotation`);
"why is this here?" turns it into a sentence at display time. A custom activity has no
seed key, so its id is its UUID and survives renaming.

## Trips after creation

A trip can be edited — name, destination, dates — without regenerating the list, which
would throw away what was packed or added by hand. When the new dates change any per-night
count, the app asks first and then changes only those counts (`TripEdit`).

Archiving and the trash are columns on the trip (`isArchived`, `deletedAt`), and every
query that feeds the active list, the shopping list and the widget excludes both. The
trash empties itself after 30 days. Deleting forever leaves a tombstone, a row of just the
UUID, which travels in the backup.

## Identity: `uuid` on every row

Every table carries `uuid` and `updatedAt` from version 1 of the schema, before there was
any import code to use them. An auto-increment `id` is local and means something different
after an import on another device, so additive import needs a stable row identity, and
retrofitting one later would mean a migration through every table.

Import matches by UUID first, then by natural key: for catalogue items, travellers and
activities the seed key, then the name; for a default entry its group and catalogue item. When a row matches by
natural key but the UUIDs differ, the local row **adopts the UUID from the backup** and the
two are the same row from then on. Content follows the newer `updatedAt`, except usage and
left-behind counters, which take the larger value. Seeded rows are written with
`updatedAt = 0`, so a backup restored onto a freshly installed phone always wins over them.
All of it runs in one transaction, and **import never deletes**: a tombstone from the
other phone moves the local trip to the trash, and a trip with a local tombstone is not
brought back.

## Migrations

The schema is at version 4. Version 4 replaces the template tables with activities and
default entries, adds `trip.deletedAt` and the tombstone table, and drops
`trip.sourceTemplateId` by rebuilding the trip table (Room turns foreign keys on only after
migrating, so the rebuild does not cascade into trip sections). Version 3 added
`catalog_item.userEdited` and `traveller.seedKey` (see above). `MigrationTest` runs
1 → 4 and 3 → 4 with data against the exported schemas. Version 1 shipped everything except the seed key on trip rows,
so the migration adds two nullable columns and backfills what it can: a trip item finds its
key through `catalogItemId`, since the catalogue row already carries it. Trip sections could
not be done in SQL — the migration tried matching their titles against the template of the time, but it
had already been relocalised, so nothing matched. That backfill lives in
`SeedRepository.relocalise` instead, where the seed file is in hand and a title can be
recognised in either language. Every schema file is committed and the schema test asserts
the newest one against the database the code creates.

Since `allowBackup=false` and `dataExtractionRules` excludes everything, this JSON export
is the only backup that exists.

## The `:pdf` module

A separate pure-Kotlin JVM module with no dependencies and no Android types. That isolation
is deliberate: the writer emits bytes, so its tests parse the emitted bytes back and assert
field count, field names, page count and font embedding, without an emulator and without
being able to reach for an Android API by accident.

Checkboxes are real `/Widget` annotations with `/FT /Btn` and an explicit appearance
dictionary `/AP /N << /Off … /Yes … >>`. `/NeedAppearances` is set as well, but it is a
patch rather than the mechanism — PDFium, which backs Chrome and most Android readers,
ignores it. The font is embedded as `CIDFontType2` with `Identity-H` encoding because
WinAnsi cannot represent `č ć š ž đ`.

## No dependency injection framework

`AppContainer` constructs one database, one DataStore and a handful of repositories. Repositories
take DAOs through their constructors, so tests build them directly against an in-memory
database without touching `Application`. Hilt would add a KSP round and a layer of
annotations around a graph that fits on one screen.
