# Changelog

All notable changes to this project are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.1.0] — unreleased

### Added
- Set the number of pieces of any item on a trip by hand, above the suggested number too. A hand-set number is marked and a date change does not overwrite it without asking.
- Default contents you edit in Settings (always, per kind of stay, from 5 and 14 nights, per activity), replacing the built-in templates; twelve activities and your own.
- "−" goes down to zero: the item stays on the list and is left out of the totals.
- Long press on an item opens a menu (to buy, traveller, bag, remove with Undo); long press on a trip opens its options.
- A calendar under the nights field; editing, copying and archiving trips; a trash that empties after 30 days.

### Changed
- New items on a trip belong to "Me" instead of "Shared".
- Long press on an item no longer marks it "to buy" directly; it is the first entry of the menu.
- The widget lists every unpacked item and fills its height, with larger rows.
- "Undo" bars show how much time is left.
- Underwear and socks default to one per day of the trip plus one spare, with no limit of ten. Catalogue items you edited keep their rule; trips already made change only if you accept the recalculation.

### Fixed
- The built-in travellers are named in the app language.
- Press highlight covers the whole row, and dates no longer show a rectangular frame.
- Backups and seed updates no longer lose data or duplicate items; dates follow the app language; plural forms in Serbian.

### Known limitations (planned for later)
- Tapping the circle on the widget opens the app; it does not tick the item off.
- On narrow screens the "Add item" button can be shortened to "Add" (in Serbian "Dodaj") when "Tidy up" is shown.

## [1.0] — unreleased

First version.

### The app
- Catalogue extended from 140 to 164 items after a real trip: peripherals and a phone dock, cold-weather clothing, more pharmacy items, a thermos, prescription glasses, and six more before-leaving tasks. All are opt-in (`core: false`), so default lists are unchanged; `seedVersion` 2 adds them to existing catalogues without touching anything the user edited.
- Personal catalogue of items and tasks, with fuzzy matching on add so near-duplicates do
  not accumulate, usage counters, and a "not used in over a year" sort.
- Trips as deep-copied snapshots from two built-in templates, a past trip, or nothing.
- A deterministic wizard: accommodation, nights and activities compose a list from
  inspectable rules, and every generated item can say which rule put it there.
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
- Full JSON export and import; additive, never deleting, matched by UUID.
- Home-screen widget and a launcher shortcut.
- Serbian (Latin) and English, with an in-app language override.
- A trip follows the app language for everything the seed put there, in both directions,
  and never touches an item you typed yourself. There is no translator — there are two
  lists, and an item either came from one of them or it is yours.

### Deliberately not built
- Weather, destination databases, accounts, cloud sync, real-time collaboration.
- Per-bag weight estimates. The feature only switches on after roughly ninety hand-entered
  numbers and then shows an estimate with a disclaimer.
- Pre-trip reminder notifications. It was the only thing in the app that would have needed
  a runtime permission.
