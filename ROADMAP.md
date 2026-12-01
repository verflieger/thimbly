# Thimbly roadmap

The current app is specified in [SPEC.md](SPEC.md). This file collects what may come after, in priority order; there
are no version targets (hobby project, used by family). Every addition must keep the project page simple (SPEC,
guiding rule).

## Principles

- Built for the developer first, easy to personalize; open source (GPLv3).
- Offline by default. Any online feature must be an explicit opt-in and must not be needed for the core diary.
- Data guarantee: every update migrates the database and reads all older backups.
- No ads, no shop content, no "premium".

## Next, in order

1. **Sewing room overview page** (decided 2026-11-28, UI/UX review; needed before fabrics, a further tab won't fit
   in German): groups "Stash" (Patterns, Fabrics), "People & Machines", "Spending" (Purchases, later Shopping list),
   each row with a count ("2026: €312") opening today's list with its "+" and search. No tabs inside groups; home
   stays the project list.
2. **Fabric stash** (decided 2026-12-01):
   - "New fabric" dialog: photo first (camera / gallery), then name (required), amount (m), width (cm). "Add
     details" (like the project page): type, composition, weight (g/m²), colour, print, storage location, where
     bought, price, notes. Where bought and price are stored on a linked purchase (see Purchases below).
   - Type is a fixed enum, stored by name, append only (e.g. JERSEY, SWEAT, RIBBING, FRENCH_TERRY, WOVEN_COTTON,
     LINEN, DENIM, OTHER); missing types get appended later.
   - Projects link fabrics (like patterns) with an optional used amount. Remaining = amount − used amounts of Done
     projects; computed, never written, so Done opens no dialog (SPEC 3.4), Undo keeps working and nothing needs
     merging in a later sync. The project's free-text Fabric field stays for extras; nothing is converted.
   - List: photo grid like the Done gallery with the remaining amount on each tile; used-up fabrics under a collapsed
     "Used up" heading; search with type chips as filters.
   - Purchases: "Add to stash" on a purchase pre-fills a fabric; a fabric with a price creates its purchase, so
     totals stay in one table.
   - "Which setting worked for this fabric?" is derived from projects that link both a fabric and machine settings;
     no link table between settings and fabrics.
   - Data sketch: `fabric` (id, name, type?, composition, weightGsm?, widthCm?, amountM?, colour, print, location,
     notes, coverPhotoId?, purchaseId?, timestamps, deletedAt), `project_fabric` (id, projectId, fabricId, usedM?,
     sortOrder, timestamps, deletedAt), `PhotoOwner.FABRIC` (appended).
3. **Sew again** (builds on what only Thimbly records: settings, size and measurements per project). A Done
   project's page offers "Sew again": asks for the name (pre-filled), creates a Planned project with the same
   patterns (with their size and adjustments), size, fabric text, person, machine settings and labels (not photos,
   time or notes) and opens it.
   Size hint: wherever a project links a pattern and a person, the Size section shows the last Done project of that
   pattern for that person ("Last time: 122, height 118 cm (March 2026); now 127 cm") with a link to it. It is
   computed from existing links and measurements, so it needs no schema or backup change. It only shows the
   numbers and does not suggest a size (that is "Size suggestion" below).
   With it, a Done project without patterns or settings shows one hint above the "Add details" row ("Add the pattern
   and settings you used, so you can sew it again"; decided 2026-11-29).

## Ideas, unordered

- Costs per project.
- Status Abandoned and maybe On hold (both left out of the captions release on 2026-12-01; On hold
  is probably not needed, since In progress is sorted by last activity). UI expert's design:
  the three status buttons stay; "Abandon project" in a ⋮ menu of the project's top bar (Undo snackbar, no dialog);
  while abandoned, a line "Abandoned on <date>" with "Resume" replaces the buttons (back to In progress, or Planned
  without a start date); home gets a collapsed "Abandoned" section after Done (cards, not the gallery); stops the
  timer and hides Start like Done; the date is stored as the finish date.
- Deadlines, checklists or step lists on projects; risk: they crowd the project page.
- Statistics: time and projects per month/year, most-sewn patterns.
- "Sew again" mark on patterns (replaces the project rating dropped on 2026-11-25); the pattern list can filter by it.
- Share a project as a PDF ("project sheet", from the project page): name, status and dates, photos (cover large),
  patterns, size, fabric, machine settings and notes on one or two A4 pages, via the Android share sheet or printed.
  Android's `PdfDocument`, no new dependency or permission, nothing stored. Leaves out the person's measurements.
- Pattern PDFs stored in the app (separate, optional backup part because of size).
- Measurement hints: each measurement shows a short hint and a simple drawing of where and how to measure (ⓘ next
  to the field). Static texts and vector drawings (EN/DE), no new data.
- Size suggestion from measurements: patterns get a size chart (size → body measurements), the project page suggests
  a size from the person's newest measurements. Needs a new table and rules for between-size cases; the Size field
  stays free text.
- Shopping list (could become planned purchases).
- Phone transfer: `allowBackup=false` also blocks Android's device-to-device transfer. Allow it while keeping cloud
  backup off (`dataExtractionRules`). Not needed for now (2026-11-28); the backup reminder (SPEC 8.2) covers the
  worst case.
- Sync (opt-in): merge import by UUID + `updatedAt` (UUIDs, timestamps, tombstones and immutable photo files are in
  place). Last-writer-wins on device clocks is fragile; consider a hybrid logical clock or per-field merge first.
  Optional WebDAV/Nextcloud sync (needs the INTERNET permission, off by default). Optional pattern info lookup from
  a shop URL.
- Community features or a shared pattern database: only as an opt-in online feature, if ever.

## Decided against

- Keeping camera originals or "Fine photos" by default; 2048 px is enough for garment photos (2026-11-28).
- Notions as stash items (2026-12-01).
- Subtracting the used fabric amount when a project is finished (2026-12-01; computed instead).

## Distribution

- GitHub Releases first; F-Droid later (fastlane metadata en-US/de-DE prepared).
