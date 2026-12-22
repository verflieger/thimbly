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

1. **Notions in the stash** (rejected 2026-12-01, reopened 2026-12-15, decided and reviewed 2026-12-22; becomes SPEC
   4.5, with additions to SPEC 2, 3.1, 3.2, 3.6, 4.3, 4.4, 7 and 8.1). Buttons, zippers, elastic and the like: what is
   in the drawer, how much is left, which projects used it. A notion is stored as a fabric with a kind and works like a
   fabric (SPEC 4.4) wherever nothing else is said here.
   - **Kinds** ("Kind" / "Art"): a fixed list; the kind sets the unit. The kind menu is grouped by unit and shows a
     hint under a name, so it answers "where does this go?" before anything is chosen:

     | Group | Kind (EN / DE) | Stored as | Hint in the menu (EN / DE) |
     |---|---|---|---|
     | **By the piece** / "Stückware" | Buttons / Knöpfe | `BUTTONS` | – |
     | | Zipper / Reißverschluss | `ZIPPER` | – |
     | | Thread / Garn | `THREAD` | "Counted in spools" / "In Spulen gezählt" |
     | | Other / Sonstiges | `OTHER` | – |
     | **By the metre** / "Meterware" | Elastic / Gummiband | `ELASTIC` | – |
     | | Endless zipper / Endlosreißverschluss | `ENDLESS_ZIPPER` | "Cut to length" / "Zum Zuschneiden" |
     | | Hook-and-loop tape / Klettband | `HOOK_AND_LOOP` | – |
     | | Bias tape & ribbon / Schrägband & Bänder | `TAPE` | "Also webbing, cord, lace" / "Auch Gurtband, Kordel, Spitze" |

     A zipper is kept by the piece or by the metre, so it is in both groups: picking Zipper or Endless zipper is the one
     choice of its unit, with no unit field, extra column or question. Everywhere else the kind alone still tells the
     unit. Searching "zipper" / "Reißverschluss" finds both.
     Pieces are whole numbers, "8 pcs" / "8 Stk." ("1 pc" / "1 Stk."); metres are entered and shown as for fabric.
   - **No kinds of the user's own:** each would need a unit and a place to rename and delete it, which is a settings
     screen for a rare case. "Other" with a name ("Snaps") covers it. A kind many people miss is added to the list
     later (a new backup format, no migration).
   - **Changing the kind:** a tap on it on the page opens a `ChoiceDialog` with the kinds of the same unit only (Buttons,
     Zipper, Thread, Other; or Elastic, Endless zipper, Hook-and-loop tape, Bias tape & ribbon), so "8 pcs" never
     becomes 8 cm, here or in a project that used it. It can't be cleared. A notion with the wrong unit is deleted and
     created again.
   - **Size** / "Größe": one optional line of free text for every kind ("20 cm", "11.5 mm", "No. 80").
   - **Stash screen:** the Sewing room row "Fabrics" becomes **Fabrics & notions** / "Stoffe & Kurzwaren" (under
     Material): "12 fabrics · 23.5 m · 8 notions" / "12 Stoffe · 23,5 m · 8 Kurzwaren", counting what is not used up; a
     type without records is left out, "None yet" when both are empty. The metres are the fabrics' only: a sum that
     includes elastic and bias tape says nothing. The row opens one screen of the same name with two tabs, **Fabrics |
     Notions** / "Stoffe | Kurzwaren", on Fabrics first; coming back from a record keeps the tab. "+" adds to the open
     tab. The search filters the open tab, and switching tabs keeps its text. The other lists have no tabs.
   - **Notions tab:** the same grid as fabrics: newest first, "Used up (n)" collapsed at the end, tiles with cover (or
     colour, or icon), label and "8 pcs left · Buttons". Filter chips "Kind ▾" and "Colour ▾". Search finds name, kind,
     size, colour and storage location. Empty: "No notions yet. Add buttons, zippers or elastic with a photo; each
     project shows what it used and the stash what is left." / "Noch keine Kurzwaren. Lege Knöpfe, Reißverschlüsse oder
     Gummiband mit einem Foto an; jedes Projekt zeigt, was es verbraucht hat, und der Vorrat, was noch da ist."
   - **New notion** / "Neue Kurzware" (full-screen form): photo tile, kind (required, the only thing Save waits for; a
     field that opens the grouped menu, like "Fabric type"), size and amount side by side (the amount once a kind is
     chosen, with its unit; a kind of the other unit empties it), colour swatches, "Name (optional)" with the label as
     placeholder, then "Add details" with price, storage location and notes. No width, composition, weight or pattern;
     brand, colour number or "invisible" go into the name.
   - **Label** without a name: kind · size · colour ("Zipper · 20 cm · Blue" / "Reißverschluss · 20 cm · Blau"); the
     kind Other is left out, and with nothing else set it reads "Notion" / "Kurzware".
   - **Page:** as for a fabric: photos, "8 pcs left" large with "of 12 pcs" beside it (a tap edits the amount), the
     filled details (bought, kind, size, colour, storage location, notes), "Add details" for the empty ones, "Used in"
     with "Done · 4 pcs".
   - **Price:** the fabric's "Bought" form and rules (SPEC 4.4); the expense it creates has the category Notions, and
     its page shows the row "Notion" / "Kurzware" instead of "Fabric".
   - **Amounts** exactly like fabric: the amount is optional, each project link has an optional "used", left = amount
     minus what all projects used whatever their status, used up at 0 or less. Computed, never stored or subtracted.
     For thread, leave "used" empty unless a whole spool is gone; an empty one counts 0.
   - **Project page:** a section **Notions** / "Kurzwaren" below Fabric, with the same rows ("Name · Kind" or the label,
     below it "4 pcs used · 8 pcs left" or "Add amount", × with Undo) and "+ Notion" / "+ Kurzware". Hidden until filled;
     its chip follows "Fabric" in "Add details", so the page grows only for those who use it. A tap opens the same
     dialog: "Used (pcs)" / "Verbraucht (Stk.)" or "Used (m)", the hint "Leaves 8 pcs of 12 pcs" / "Danach übrig: 8 Stk.
     von 12 Stk." or, in the error colour, "2 pcs more than you have", then "Open notion" / "Kurzware öffnen". The picker
     ("Choose notion" / "Kurzware wählen") finds by the same words as the tab; "Create “…”" opens "New notion" with the
     name filled in. Empty picker: "No notions yet – type a name above. The stash shows how much of each is left." /
     "Noch keine Kurzwaren – tippe einen Namen ein, um eine anzulegen. Der Vorrat zeigt, wie viel jeweils übrig ist."
     The search on home also finds linked notions by name, kind, size and colour.
   - **PDF project sheet:** a section Notions after Fabric: "**Name** · Kind" or the label, right-aligned "4 pcs used",
     below a name the size and colour ("20 cm · Blue"). Not the price, where bought, location or notes, as for fabric.
   - **Interfacing** gets its own fabric type, "Interfacing" / "Vlieseline" (`INTERFACING`), in the ungrouped end of the
     type menu before Softshell: it is sold like fabric, by the metre with a width.
   - **Storage (schema 10):** no new tables. Two new columns on `fabric`, both filled by their defaults, so the migration
     is two `ALTER TABLE` and every existing row stays a fabric:
     - `notionKind` (text, null = a fabric), the kind's name.
     - `size` (text, `@ColumnInfo(defaultValue = "")`); empty for fabrics.
     - `amountCm` and `project_fabric.usedCm` keep their names and hold whole pieces for kinds by the piece.
     - Reused as they are: `project_fabric`, the photo owner `FABRIC`, delete, cascade, Undo and purge (SPEC 6).
       `FabricRepository` only gains the two fields and picks the expense category from the kind.
     - The queries keep returning both; Kotlin splits them by `notionKind` into the two tabs, the two project sections,
       the two pickers and the two PDF sections.
   - **One function formats an amount by its unit** (metres or pieces, from `notionKind`) and is used wherever
     `formatMetres` shows a fabric's or link's amount today: tile, page, "Used in", project row, "Used" dialog, picker,
     PDF. One matching function parses the input. Nothing else decides about units.
   - **Backup format 12:** no new table, but new columns and new enum names (`notionKind`, `INTERFACING`), so an app that
     knows only format 11 must reject the backup: it would show notions as fabrics and pieces as centimetres, and crash
     on `INTERFACING`. Formats 1–11 still restore; their fabrics stay fabrics (the column defaults).
   - **Tests:** notions stay out of the fabric list, the fabric picker, the fabric count and the metre total, and fabrics
     out of the notions; amounts format and parse in pieces and in metres; the kind dialog offers only the same unit;
     migration 9 → 10 keeps every fabric a fabric; fixture `format12.zip`, formats 1–11 still restore; UI flow: create a
     notion from a project, enter "used", see what is left in the stash, switch tabs with a search typed. Add notions to
     the demo data, and schema 10 and format 12 to the frozen formats in CLAUDE.md once released.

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
