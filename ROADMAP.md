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

Decided on 2026-12-22, all before 1.0. Testers get them in one update together with the notions, so their data is
migrated once. Every step starts with its SPEC text.

1. **Amounts that match the shelf.** An amount in a Planned project reads "1 m planned" and still counts as left; it
   is used once the project is In progress or its timer starts. A tap on the amount asks "How much is left now?", also
   after buying more; the second price is a normal expense. A deleted project's fabric stays used, and the delete
   question says so. Changes SPEC 3.2, 4.4, 4.5 and 6. M.
2. **Older measurements.** On a person's page the older sets can be opened, dated and corrected. A finished project
   keeps showing the set from its time, so a correction shows there too. Changes SPEC 4.2. M.
3. **Fabric type in two:** how it is made (jersey, woven, sweat …) and, optional, one main material; the exact mix
   stays in Composition. Fabrics filed as Viscose, Silk or Wool keep that as their material; how they are made stays
   open. Changes SPEC 4.4. M.
4. **Two colours per fabric,** and the patterns Melange and Other are no longer offered; fabrics that have them keep
   them (SPEC 7). The weight in g/m² stays. Changes SPEC 4.4. S.
5. **Where is interfacing?** One line in the notions' kind menu points to Fabrics; the two lists stay. Changes SPEC
   4.5. S.
6. **The release,** after a real v0.12.0 database and backup went through the update. S.

Steps 1 and 2 need no schema or backup change. Steps 3 and 4 add their fields to schema 10 and backup format 12, which
are not released yet.

## Ideas, unordered

Size where noted: S = a small change, M = a feature of its own, L = several features.

### Projects and patterns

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
- **How much fabric it took** (2026-12-22). Problem: "is this enough for that pattern?", and nobody wants to type
  fabric tables. Finished projects know it: "Twirl dress in 122 took 1.2 m at 150 cm. You have 1.5 m: enough." For
  another size it shows the nearest one sewn and says so. The first project fills it, each later one adds to it. M.
  Open: projects with several fabrics (outer, lining).
- What a pattern needs (2026-12-22). Problem: the same question before the first project. A pattern gets lines such as
  "size 122: 1.2 m at 140 cm; zipper 20 cm; 4 buttons", and a project compares them with the stash: enough, tight or
  missing. M/L. Open: who types this in? "How much fabric it took" avoids most of it.
- What can I sew tonight? (2026-12-22) Problem: time and fabric are there, the idea is missing. Pick a person and the
  hours you have; Thimbly lists patterns sewn before that fit the stash and usually take no longer. L. Open: is it
  useful before 20 or 30 finished projects?
- Start a project from a fabric (2026-12-22). Problem: many projects begin with "I want to sew this one". "New project
  with this fabric" on its page. S. Open: does the pattern page get the same?
- Split a time entry across projects (cutting several at once). Until then: correct the entry to its share and add the
  rest to the others by hand.
- Status Abandoned and maybe On hold (both left out of the captions release on 2026-12-01; On hold
  is probably not needed, since In progress is sorted by last activity). UI expert's design:
  the three status buttons stay; "Abandon project" in a ⋮ menu of the project's top bar (Undo snackbar, no dialog);
  while abandoned, a line "Abandoned on <date>" with "Resume" replaces the buttons (back to In progress, or Planned
  without a start date); home gets a collapsed "Abandoned" section after Done (cards, not the gallery); stops the
  timer and hides Start like Done; the date is stored as the finish date.
- Deadlines, checklists or step lists on projects; risk: they crowd the project page.
- Statistics: time and projects per month/year, most-sewn patterns (wanted 2026-12-12, to follow the work over years).
- "Sew again" mark on patterns (replaces the project rating dropped on 2026-11-25); the pattern list can filter by it.
- Pattern PDFs stored in the app (separate, optional backup part because of size).

### Fabric, notions and costs

- Real pieces (2026-12-22). Problem: "0.8 m left" may be one piece or three, or only half the width. A fabric can hold
  pieces with length and width; for most people a "Leftover" chip after cutting may be enough. M/L. Open: does it
  crowd the simple case?
- Bulk add for fabrics and notions (2026-12-22): pick several photos at once, each one creates its own record, to get
  an existing stash into the app quickly. Details are filled in later, one by one. Open: where it starts, how a notion
  gets its kind (required; perhaps one kind for the whole batch), and how several photos of one fabric are handled.
  Instead of picking photos, the camera could stay open for the next one; after each photo only type and length are
  asked, and both can be skipped. A chip "To complete (23)" above the grid finds the records still without details. M.
- Filter by length (2026-12-22). Problem: in front of the shelf the length decides first. One more chip "Length ▾"
  with "at least 0.5, 1, 1.5, 2 or 3 m", also in a project's picker. S. Open: what about fabrics without an amount?
- Add a similar one (2026-12-22). Problem: five zippers that differ only in colour. "Add similar" on the page opens
  the "New …" form filled in, without photo and amount. S. Open: a button or a menu?
- Places and shops as chips (2026-12-22). Problem: "Box 3", "box3" and "third box" for the same place. Values used
  before show as chips below the field, and "Place ▾" becomes a filter. S.
- Prewashed and one-way print (2026-12-22). Problem: two facts that spoil a cut when forgotten. Two on/off chips under
  "Add details"; a Planned project shows a small reminder. S. Open: are two enough, or does stretch belong here too?
- How full is the spool? (2026-12-22) Problem: counting whole spools says almost nothing about thread. Thread gets
  Full, Half, Nearly empty or Empty instead of an amount used. S. Changes SPEC 4.5 (thread counted in spools); it
  would also settle the thread entry in KNOWN_BUGS.md. Open: packs of overlock cones.
- Find the matching zipper by colour (2026-12-22). Problem: 13 colour names don't match thread or zipper to a fabric.
  Tap a spot in the fabric's photo, and the notions are sorted by how close their photos' colour is. M/L. Open: light
  changes the colours in photos.
- How this fabric was sewn (2026-12-22). Problem: "how did I sew this jersey last time?" The fabric's page lists
  the machine settings and photos of its projects. S/M. Close to "Which setting worked for this fabric?" (decided
  against, below), but it only shows them and doesn't say which one worked. Open: too much with several fabrics per
  project?
- Labels for boxes (2026-12-22). Problem: which box was it? Thimbly prints QR labels or writes NFC stickers; scanning
  one lists what is inside, and scan plus tap moves a record there. M. Open: scanning without the camera permission
  (SPEC 1).
- Add from a shop page (2026-12-22). Problem: online orders are typed in by hand. Sharing the page from the browser to
  Thimbly hands over its link and text, and a "New fabric" opens with what it recognises; reading a label in a photo
  could work on the phone too. M. Loading the page itself would need the INTERNET permission (SPEC 1). Open: how much
  do shops put into the shared text?
- "Add to stash" on an expense: pre-fills a "New fabric" from it and links them (left out of stash step 2 on
  2026-12-02: fabric is entered fabric-first, and a price on the fabric creates its expense).
- Costs per project (wanted 2026-12-12, also as a basis for a price when sewing for others). Open: where a fabric's
  share comes from; its price per metre isn't known (see "Decided against").
- Shopping list (could become planned purchases). It could fill itself: what a planned project needs and the stash
  lacks is added by itself (needs "What a pattern needs"). Ticking an item off asks for amount and price and creates
  the stash record and its expense in one step. M. Open: can something be added without a project?

### Measurements and sizes

- Marks for changed measurements (2026-12-22): "+5 cm since May" beside a value on the person's page. S.
- More measurements (2026-12-15): the seven are too few for serious projects. Suggested (2026-12-22): a longer
  built-in list in body order, top to bottom; a person's page shows only the filled ones. Wanted too: the same fields
  for every person without retyping, so fields used for one person are offered first for the next. M. Alternatives: an
  "expert mode" that reveals more fields, or the user's own measurements. New keys need no schema change
  (`measurement_value.key`); ask the tester first which ones they use.
- A date for each value (2026-12-22). Problem: one date covers seven values not all measured then (see KNOWN_BUGS.md).
  Each value has its own date, and old ones turn grey ("height, 14 months ago"), sooner for children. M. Changes SPEC
  4.2 (one dated set). Open: how does a finished project pick its values?
- Measurement hints: each measurement shows a short hint and a simple drawing of where and how to measure (ⓘ next
  to the field). Static texts and vector drawings (EN/DE), no new data.
- Size suggestion from measurements: patterns get a size chart (size → body measurements), the project page suggests
  a size from the person's newest measurements. Needs a new table and rules for between-size cases; the Size field
  stays free text.
  The project could show the size for each measurement ("bust 38, waist 40, hips 40") instead of a single one. M/L.
  Open: is one chart per designer enough, so it is typed only once?
- **Still fits?** (2026-12-22) Problem: children outgrow things unnoticed. Thimbly knows the measurements a dress was
  sewn for and today's: the person's page lists "sewn for 116 cm, now 127" and offers "Sew again". M. Open: how much
  growth counts as outgrown?
- Sew for a later date (2026-12-22). Problem: a birthday dress is planned months ahead. Two dated heights give a line:
  "In May Lena will be about 126–130 cm", always a range. M. Open: is a guess welcome in an app that so far only shows
  facts?
- Measurements of a favourite garment, to compare with a pattern's finished measurements (2026-12-22). Until then:
  a note.

### Sharing, backup and the whole app

- Share as text (idea, 2026-12-13; a tester asked to share projects): a share icon on a page sends a short plain
  text via the Android share sheet, readable without Thimbly. No file format, no import, nothing stored; one helper
  (`shareFile` plus an optional `EXTRA_TEXT`). Parts, each alone:
  1. Measurements (person page), e.g. for someone who sews for you: "Anna – measured 1 Dec 2026: height 168 cm,
     bust 92 cm, …". The receiver types them in. Only if that turns out to be annoying: a Thimbly file the receiver
     imports as a new dated measurement set for a person they pick (needs a frozen file format).
     The other way round, for someone who lives far away: "Ask for measurements" sends a text with the wanted
     measurements and how to take them; the pasted answer becomes a dated set. S/M. Open: how freely may it be written?
  2. Project (project page): name, patterns and size, fabric, finish date, with the cover photo attached (messengers
     show the text as its caption, email as the body; some apps drop the text). Not the measurements or notes.
     The quick message; the PDF project sheet (SPEC 3.6) stays the full record to keep or print.
  3. Machine setting (setting page): its values ("Jersey hem: stretch stitch, length 3.0, …").
  4. Pattern (pattern page): name, designer, link.
  5. Fabric (fabric page): name, type, composition, weight, width, where bought.
  Sharing between Thimbly users (importing a project) is not planned: it needs a merge import, like Sync.
- Phone transfer: `allowBackup=false` also blocks Android's device-to-device transfer. Allow it while keeping cloud
  backup off (`dataExtractionRules`). Not needed for now (2026-11-28); the backup reminder (SPEC 8.2) covers the
  worst case.
- Sync (opt-in): merge import by UUID + `updatedAt` (UUIDs, timestamps, tombstones and immutable photo files are in
  place). Last-writer-wins on device clocks is fragile; consider a hybrid logical clock or per-field merge first.
  Optional WebDAV/Nextcloud sync (needs the INTERNET permission, off by default). Optional pattern info lookup from
  a shop URL.
  It would also let two people keep one stash together, through their own cloud or the home network. L. Open: does
  anyone in the family need that?
- Yards and inches (2026-12-22). Problem: the stash and measurements are metric only. One setting changes how lengths
  are shown and typed; they stay stored in centimetres. M. Changes SPEC 4.2 and 4.4 (cm and m). Open: is this wanted
  before 1.0?
- Tablet screenshots for the Play listing (the tablet layout itself is done, SPEC 1).
- Community features or a shared pattern database: only as an opt-in online feature, if ever.

## Decided against

- Keeping camera originals or "Fine photos" by default; 2048 px is enough for garment photos (2026-11-28).
- "Which setting worked for this fabric?" (2026-12-02): with several fabrics and settings per project it can't be
  derived cleanly, a clean link costs a choice per setting, and setting names already say the fabric ("Jersey hem").
- Subtracting the used fabric amount when a project is finished (2026-12-01; computed instead).
- A dated diary of what happens to a fabric (2026-12-22): the right amount left is enough, and nobody has to keep it
  up.
- A list of purchases per fabric with a price per metre (2026-12-22): more to fill in for a number few need. A fabric
  keeps its one expense; a later purchase is a normal expense.
- A copy of the measurements on a finished project (2026-12-22): correcting the older set itself is enough, and each
  value stays in one place.
- One stash instead of the lists Fabrics and Notions (2026-12-22): people usually know which of the two they look for.

## Distribution

- Google Play: closed test, with the steps under "Next, in order" as one update, then the first public release as
  1.0.0. GitHub Releases (APKs signed with the same key) and F-Droid (reproducible, same signature) stay alongside.
