# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.0] — unreleased

First version.

### The app
- Underwear and socks now default to one per day of the trip plus one spare, with no limit of ten; catalogue items you edited keep their rule, and trips already made change only if you accept the recalculation.
- The number of pieces of any item on a trip can be raised or lowered by hand, above the suggested number too. A hand-set number is marked as such and a date change does not overwrite it without asking.
- Catalogue extended from 140 to 164 items after a real trip: peripherals and a phone dock, cold-weather clothing, more pharmacy items, a thermos, prescription glasses, and six more before-leaving tasks. All are opt-in (`core: false`), so default lists are unchanged; `seedVersion` 2 adds them to existing catalogues without touching anything the user edited.
- Personal catalogue of items and tasks, with fuzzy matching on add so near-duplicates do
  not accumulate, usage counters, and a "not used in over a year" sort.
- Trips as deep-copied snapshots, composed by the wizard, copied from a past trip, or
  started as an empty list.
- A deterministic wizard: accommodation, nights and activities compose a list from default
  contents you edit in Settings — what always goes, what goes with each kind of stay, from
  5 and from 14 nights, and with each activity. Every generated item can say which group
  put it there.
- Twelve activities, including skiing, flying, babies and children, photography, cycling
  and festivals, with 28 catalogue items to go with them (192 in all). You can add your own
  activities and rename any of them; the item picker offers the whole catalogue, including
  what you added yourself.
- Nights are picked with a calendar under the field: tap the departure day and the whole
  stay is marked. A trip can still have no dates.
- A trip can be edited after it is created — name, destination, dates — and when new dates
  would change per-night quantities, the app asks before recalculating them.
- Trips can be archived (by hand or after finishing) and moved to a trash with undo; the
  trash empties itself after 30 days, and archive and trash sit collapsed at the bottom of
  the trip list. A closed or archived trip can be copied into a new one.
- Leaving the wizard or a sheet with unsaved input asks whether to save, discard or keep
  editing. Typing an item that is not in the catalogue asks whether to add it there too.
- Quantity rules resolved against trip length once, at creation, and frozen.
- Three item states — to buy, to pack, packed — with to-buy shown as blocking rather than
  folded into progress, and a shopping view across all active trips.
- Tasks alongside items, with their own affordance, no bag and no quantity.
- The trip list groups by section, bag or traveller, items are assigned to a traveller
  from the row itself, and order is changed by dragging a handle in an explicit reorder
  mode — never by a stray touch while packing.
- Items are added to a trip after it exists, from a sheet that stays open across a burst
  of them, offers what you most often carry and is not already on this trip, and matches
  against the catalogue as you type so a near-duplicate does not sneak in.
- Search inside a trip, diacritic-insensitive, so "punjac" finds "punjač".
- Return mode on a separate axis from packing, with a left-behind counter written back to
  the catalogue when a trip is closed.
- Optional photo per catalogue item through the Photo Picker, copied into private storage,
  downscaled, and stripped of EXIF.
- PDF export whose checkboxes are real AcroForm fields, on a narrow page sized for a phone
  screen or on A4 for printing.
- Saving a PDF opens the system document picker and writes the file where you chose;
  sharing hands it to another app. Neither asks for a permission.
- Full JSON export and import; additive, never deleting, matched by UUID. Activities,
  default contents, the archive and the trash are part of it; a trip deleted forever is
  never brought back by an import.
- Home-screen widget and a launcher shortcut.
- Serbian (Latin) and English, with an in-app language override. Labels are in sentence
  case throughout.
- Travellers are "Me" and "Partner"; adding more is shown as coming soon.
- A trip follows the app language for everything the seed put there, in both directions,
  and never touches an item you typed yourself. There is no translator — there are two
  lists, and an item either came from one of them or it is yours.

### Deliberately not built
- Weather, destination databases, accounts, cloud sync, real-time collaboration.
- Per-bag weight estimates. The feature only switches on after roughly ninety hand-entered
  numbers and then shows an estimate with a disclaimer.
- Pre-trip reminder notifications. It was the only thing in the app that would have needed
  a runtime permission.
