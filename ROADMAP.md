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

Nothing picked right now; choose from the ideas below.

## Ideas, unordered

- **Sew again** (builds on what only Thimbly records: settings, size and measurements per project). A Done
  project's page offers "Sew again": asks for the name (pre-filled), creates a Planned project with the same
  patterns (with their size and adjustments), size, fabric text, person, machine settings and labels (not photos,
  time or notes) and opens it.
  Size hint: wherever a project links a pattern and a person, the Size section shows the last Done project of that
  pattern for that person ("Last time: 122, height 118 cm (March 2026); now 127 cm") with a link to it. It is
  computed from existing links and measurements, so it needs no schema or backup change. It only shows the
  numbers and does not suggest a size (that is "Size suggestion" below).
  With it, a Done project without patterns or settings shows one hint above the "Add details" row ("Add the pattern
  and settings you used, so you can sew it again"; decided 2026-11-29).
- **Many similar projects** (brainstormed 2026-12-12: several shirts from one pattern, and people who sew a lot or for
  a living). Suggested order; each part works alone, and none should need a schema change:
  1. Optional project names: "New project" asks for pattern, fabric and person, the name is optional. Without one the
     title is built from pattern and fabric ("T-shirt Basic · Striped jersey") and follows later changes. Existing
     names stay. Open: the title of a project with neither name, pattern nor fabric.
  2. Fabric on the project card: its photo stands in until the project has its own, its name joins pattern and person.
  3. Richer "Used in" on the pattern page, to compare projects: size, fabric, time and finish month, adjustments below.
  4. Pattern summary on the pattern page: "Sewn 12 times · usually 2:40 h · 1.2 m fabric".
  5. Stacks by pattern on home: planned projects of one pattern become one card ("T-shirt Basic · 4 planned") that
     opens in place; Done projects become one tile with the newest photo ("T-shirt Basic · 12 sewn") that opens the
     pattern page. In progress stays unstacked (timers); projects without a pattern keep their own card or tile.
     Chosen over year headings. No "2 of 5 done": the app can't tell a batch from an older project of the same pattern.
- Split a time entry across projects (cutting several at once). Until then: correct the entry to its share and add the
  rest to the others by hand.
- Bulk add for fabrics and notions (2026-12-22): pick several photos at once, each one creates its own record, to get
  an existing stash into the app quickly. Details are filled in later, one by one. Open: where it starts, how a notion
  gets its kind (required; perhaps one kind for the whole batch), and how several photos of one fabric are handled.
- "Add to stash" on an expense: pre-fills a "New fabric" from it and links them (left out of stash step 2 on
  2026-12-02: fabric is entered fabric-first, and a price on the fabric creates its expense).
- Costs per project (wanted 2026-12-12, also as a basis for a price when sewing for others).
- Status Abandoned and maybe On hold (both left out of the captions release on 2026-12-01; On hold
  is probably not needed, since In progress is sorted by last activity). UI expert's design:
  the three status buttons stay; "Abandon project" in a ⋮ menu of the project's top bar (Undo snackbar, no dialog);
  while abandoned, a line "Abandoned on <date>" with "Resume" replaces the buttons (back to In progress, or Planned
  without a start date); home gets a collapsed "Abandoned" section after Done (cards, not the gallery); stops the
  timer and hides Start like Done; the date is stored as the finish date.
- Deadlines, checklists or step lists on projects; risk: they crowd the project page.
- Statistics: time and projects per month/year, most-sewn patterns (wanted 2026-12-12, to follow the work over years).
- "Sew again" mark on patterns (replaces the project rating dropped on 2026-11-25); the pattern list can filter by it.
- Share as text (idea, 2026-12-13; a tester asked to share projects): a share icon on a page sends a short plain
  text via the Android share sheet, readable without Thimbly. No file format, no import, nothing stored; one helper
  (`shareFile` plus an optional `EXTRA_TEXT`). Parts, each alone:
  1. Measurements (person page), e.g. for someone who sews for you: "Anna – measured 1 Dec 2026: height 168 cm,
     bust 92 cm, …". The receiver types them in. Only if that turns out to be annoying: a Thimbly file the receiver
     imports as a new dated measurement set for a person they pick (needs a frozen file format).
  2. Project (project page): name, patterns and size, fabric, finish date, with the cover photo attached (messengers
     show the text as its caption, email as the body; some apps drop the text). Not the measurements or notes.
     The quick message; the PDF project sheet (SPEC 3.6) stays the full record to keep or print.
  3. Machine setting (setting page): its values ("Jersey hem: stretch stitch, length 3.0, …").
  4. Pattern (pattern page): name, designer, link.
  5. Fabric (fabric page): name, type, composition, weight, width, where bought.
  Sharing between Thimbly users (importing a project) is not planned: it needs a merge import, like Sync.
- Pattern PDFs stored in the app (separate, optional backup part because of size).
- Measurement hints: each measurement shows a short hint and a simple drawing of where and how to measure (ⓘ next
  to the field). Static texts and vector drawings (EN/DE), no new data.
- Size suggestion from measurements: patterns get a size chart (size → body measurements), the project page suggests
  a size from the person's newest measurements. Needs a new table and rules for between-size cases; the Size field
  stays free text.
- Tablet screenshots for the Play listing (the tablet layout itself is done, SPEC 1).
- More measurements (2026-12-15): the seven are too few for serious projects. Suggested (2026-12-22): a longer built-in
  list in body order, top to bottom (see freesewing.eu/docs/measurements); a person's page shows only the filled ones.
  Stash Hub users ask for the same: more fields (one keeps 22), the same fields for every person without retyping, and
  a sensible order. Alternatives: an "expert mode" that reveals more fields, or the user's own measurements. New keys
  need no schema change (`measurement_value.key`); ask the tester first which ones they use.
- Measurements of a favourite garment, to compare with a pattern's finished measurements (2026-12-22, wanted by Stash
  Hub users). Until then: a note.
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
- "Which setting worked for this fabric?" (2026-12-02): with several fabrics and settings per project it can't be
  derived cleanly, a clean link costs a choice per setting, and setting names already say the fabric ("Jersey hem").
- Subtracting the used fabric amount when a project is finished (2026-12-01; computed instead).

## Distribution

- Google Play: closed test with 0.10.x (fixes only), then the first public release as 1.0.0. GitHub Releases
  (APKs signed with the same key) and F-Droid (reproducible, same signature) stay alongside.
