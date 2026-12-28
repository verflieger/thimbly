# Thimbly — Specification

Thimbly is a private, offline Android tracker for sewing projects: what you are sewing, how long it takes, which
pattern and machine settings you used, and how it turned out.

**Guiding rule: keep it simple.** One home screen, one page per project, everything a project needs can be added
from the project itself. New features must not crowd the project page;
the data model stays generic so they can be added later (see [ROADMAP.md](ROADMAP.md)).

First designed on 2026-11-23; radically simplified on 2026-11-24 after using the first prototype (it had too many
screens, fields and tabs).

## 1. Platform & constraints

- Kotlin, Jetpack Compose + Material 3, Room, DataStore, WorkManager (auto-backup), kotlinx.serialization.
- `applicationId = "at.mtr.sewfar"`, minSdk 26 (Android 8.0), targetSdk/compileSdk 37. Licence GPLv3.
- Languages: English (`values`) and standard German (`values-de`), following the system or (Android 13 and later)
  Android's per-app language setting. Dates follow the locale.
- **Offline:** no `INTERNET` permission, no analytics, no crash reporting, `allowBackup=false`. Data leaves the
  device only when the user exports or shares it: a backup (§8), a photo (§3.5) or a project sheet (§3.6).
- **One runtime permission, optional:** notifications, asked for when a timer is started (§3.3; Android 13 and later,
  older Android allows them without asking); everything works without it. Camera via `TakePicture` (works without
  `CAMERA` only while the merged manifest does not declare it), gallery via the Photo Picker (on older phones without
  it, the system file chooser). A build check fails if the merged manifest contains `INTERNET` or `CAMERA`.
- **Sync-ready data:** UUID string keys; `createdAt`, `updatedAt`, `deletedAt` on every row. Deleted data is really
  removed after the Undo window; `deletion_log` remembers which rows were removed, so a future sync can pass
  deletions on (§6). Photo files are immutable.
- Theme: Material 3 with an own calm, textile-inspired colour scheme, light/dark following the system; a setting
  switches to dynamic colour (Android 12 and later; older phones do not show the setting).
- Screen changes use short (250 ms) slide transitions, also for the predictive back gesture; the default 700 ms fades
  feel sluggish.
- **Tablets (2026-12-22):** the phone layout with limits, no second layout: the content of pages, lists and full-screen
  forms is at most 640 dp wide and centred (so the 4:3 cover of §3.2 fits a landscape tablet too), and photo grids
  show as many columns of at least 160 dp as fit, but always at least two, so phones have two. The project list is
  640 dp wide as a whole, so its Done gallery lines up with the cards; the fabrics grid uses the full width.

## 2. Navigation

- **Home = project list** (§3.1). No bottom bar.
- Top bar: search, **Sewing room** (a dress form; a long press shows its name), **Tools** (§11, since 2026-11-30) and **Settings** icons. At the bottom right one **+ New project** button, which shrinks to "+" once the
  list is scrolled down (2026-11-28).
- **Sewing room** ("Nähzimmer"; "Library" until 2026-11-28, renamed because it also holds people and
  expenses): an overview page (2026-12-02; before, one screen with four tabs, which had no room for a fifth) titled
  "Sewing room", with the back arrow to home. It lists the record types in groups under small headings, each a row
  with an icon and one line below its name; a tap opens that type's list as its own screen:
  - **Material** / "Material": Patterns ("12 patterns" / "12 Schnittmuster"), Fabrics (§4.4; "12 fabrics · 23.5 m" /
    "12 Stoffe · 23,5 m": the fabrics not used up and the metres left of them, without metres while none has an
    amount), Notions / "Kurzwaren" (§4.5; "8 notions" / "8 Kurzwaren", those not used up).
  - **People & machines** / "Personen & Maschinen": People ("3 people" / "3 Personen"), Machines ("2 machines ·
    5 settings" / "2 Maschinen · 5 Einstellungen"; without settings just "2 machines").
  - **Costs** / "Kosten": Expenses, with the sum of the current calendar year ("2026: €312"; "2026: €0" before the
    first expense of the year).
  A type without records shows "None yet" / "Noch keine" as its line; rows never move or disappear. The overview has
  no "+" and no search. Later types join their group (Fabrics under Material, a shopping list under Costs).
- **Sewing room lists:** each list screen is titled with its type (Patterns, Fabrics, Notions, People, Machines, Expenses), has a "+"
  button and a search icon in the top bar (2026-11-28) that turns the title into a field, as on home, and filters the
  list: patterns by name, designer and type, people, machines and expenses by name (the totals follow the search, like
  the category chips), fabrics and notions as in §4.4 and §4.5; back closes the search, then returns to the overview. Patterns, machines, settings and people can also be created right from a project, so for them the Sewing room
  is only needed to edit or delete them; expenses live only in the Sewing room.
- **Searching (one rule for every list since 2026-12-23):** hits where every typed word begins a word come first, then
  the others, each in the list's usual order ("Wolle" shows wool before "Baumwolle", and "jersey" still finds
  "Baumwolljersey"). Groups keep their place, with the best hits first inside each: patterns by type (§4.1), used-up
  fabrics and notions last in their own lists (§4.4; in pickers see §3.2). Projects stay sorted by activity (§3.1) and expenses by date (§4.3). Each change of
  the search text, also clearing it, starts the list at the top; coming back from a record or turning the phone keeps
  the position. No match shows "Nothing found."; a picker offers "Create “…”" instead, where it can create
  (not for a name already linked to the project, 2026-12-24). A tapped suggestion (§3.1) leaves the cursor at the end of the text (2026-12-24).
- **Creating (one rule since 2026-11-28):** "+" (and "Create “…”" in a picker) opens one "New …" dialog with the
  record's most important fields (several fields: full screen, §2 Editing); only some of them are required, and Save asks for those (§2 Editing). Today: projects: the
  name (required); people: the name (required), then measurements and notes under "Add details" (2026-12-03; before
  only the name, so measurements needed a second step on the page); pattern: photo, name (required), type (optional chips) and designer, then link and notes under "Add details" (2026-12-02); machine: name and type (both
  required, the type never changes), notes under "Add details" (not in a machine created inside "New setting", which
  gets its notes on its page); setting: name and machine (required) and the values of the machine's type
  (optional; 2026-11-29, §5.2), notes under "Add details"; purchase: name, price, category and date (all required,
  category and date pre-filled), where bought and notes under "Add details"; fabric: photo, type, material, colours, pattern,
  amount, width and name (all optional, §4.4; several gallery photos create one fabric or notion each, 2026-12-23), price, composition, weight, location and notes under "Add details"; notion: photo, kind
  (required), size, amount, colours and name, then price, location and notes under "Add details" (§4.5)
  (2026-12-02: "Add details" in every "New …" form with more than a name). From "+", the new record's page opens; from a project's
  picker the new record is linked and the project stays open; a setting created on its machine's page leaves that
  page open. Every record is edited on its page, the same way everywhere.
  The one exception is "Sew again" on a Done project (§3.2): it creates the project at once, without a dialog.
- **Values on a record's page (2026-12-02):** the label with its ✎ and the value below are one tap target, so a tap
  anywhere on it edits it (not only on the text or ✎). **Every page shows only what is filled (2026-12-02):** its empty optional
  fields are chips in one "Add details" row below the filled ones (a tap opens the field's dialog; once filled it
  becomes a row), the same row as in its "New …" form. A pattern's photos come first, as on a fabric and in "New
  pattern". Required values (an expense's price, category, date; a machine's type) and groups with their own empty
  text (a person's measurements, a setting's values) always show.
- **Empty states say what a record is good for (2026-11-29),** so new users learn what Thimbly remembers. An empty
  list (and "Nothing found.") shows its text centred under a large icon: the type's icon from the Sewing room overview,
  a garment on home, a crossed-out magnifier for no match (2026-12-02).
  - Pickers on a project (when nothing exists yet; other pickers keep "None yet – type a name above." /
    "Noch keine – tippe einen Namen ein."):
    - Pattern: "No patterns yet – type a name above. A linked pattern shows every project you sewed from it." /
      "Noch keine Schnittmuster – tippe einen Namen ein, um eins anzulegen. Ein verknüpftes Schnittmuster zeigt alle Projekte, die du
      daraus genäht hast."
    - Person: "No people yet – type a name above. With their measurements, each project keeps the measurements it was
      sewn for." / "Noch keine Personen – tippe einen Namen ein, um eine anzulegen. Mit ihren Maßen behält jedes Projekt die Maße,
      für die es genäht wurde."
    - Machine setting: "No settings yet – type a name above, e.g. “Jersey hem”. Save stitch, tension and foot to set
      up the machine the same way next time." / "Noch keine Einstellungen – tippe einen Namen ein, z. B.
      „Jersey-Saum“, um eine anzulegen. Speichere Stich, Spannung und Fuß, um die Maschine nächstes Mal gleich einzustellen."
  - Sewing room lists:
    - Patterns: "No patterns yet. Add a pattern with a photo of its envelope; it shows every project sewn from it." /
      "Noch keine Schnittmuster. Lege ein Schnittmuster mit einem Foto der Hülle an; es zeigt alle Projekte, die daraus
      genäht wurden."
    - People: "No people yet. Add the people you sew for with their measurements; each project keeps the measurements
      it was sewn for." / "Noch keine Personen. Lege an, für wen du nähst, mit Maßen; jedes Projekt behält die Maße,
      für die es genäht wurde."
    - Machines: "No machines yet. Add your machines and save the settings that worked (stitch, tension, foot) to reuse
      them in projects." / "Noch keine Maschinen. Lege deine Maschinen an und speichere Einstellungen, die gepasst haben
      (Stich, Spannung, Fuß), um sie in Projekten wiederzuverwenden."
- **Deleting** a record: always the trash icon in its page's top bar, which asks "Delete “<name>”?" (Cancel /
  Delete; 2026-11-29, the icon sits next to ✎ and a project went with one tap), followed by the Undo snackbar (§6).
  A project that isn't Planned and has an amount used adds one line (2026-12-22): "Fabric and notions it used
  stay used." / "Verbrauchte Stoffe und Kurzwaren bleiben verbraucht." (§4.4).
  A person's measurements are deleted with the trash icon in their form (2026-12-23, §4.2), which asks the same question
  with their date as the name.
  Photos (viewer), links, tags and time entries are removed where they are shown, with Undo only.
- **What can't be stored is said (2026-12-24; before, a full storage ended the app):** if a change, a new record, a
  deletion or an Undo can't be stored, nothing of it is kept, and the snackbar says "That could not be saved" / "Das konnte
  nicht gespeichert werden", "That could not be removed" / "Das konnte nicht entfernt werden" or "That could not be undone" /
  "Das konnte nicht rückgängig gemacht werden", with §8.2's message about the storage space below it if that was full. It
  appears also if the page was left meanwhile, or once Thimbly is open again. Dialogs close as always, a page whose record
  could not be deleted stays open, and no page opens for a new record that could not be stored. Photos (§3.5) and
  backups (§8.2) have their own messages.
- **Editing (2026-11-24, one way everywhere since 2026-11-25):** texts are edited in a dialog with Save; state
  changes apply at once.
  - **One rule: a tap saves, typing needs Save (2026-12-02; before, some typed values opened without a cursor and
    Save of long forms hid behind the keyboard).** A choice (status, a type, colour, pattern, a link, any pick from a
    list) is saved the moment it is tapped, and its menu or dialog closes
    (a dialog that picks several, like labels or colours, stays open until Done). A typed value (text or number) opens a
    dialog with the cursor in its first field and the keyboard open (numbers get the number keyboard), Save and
    Cancel; back saves (a "New …" form discards, see below), and the keyboard's Done key on the last field saves too (in a form: see “What a form needs” below). A dialog for one value (or a pair
    such as size and adjustments) is a small dialog; **creating or editing a record's several
    fields** ("New pattern", "New person" (2026-12-03), "New fabric", "New notion", "New machine", "New setting", "New expense", and a group of values:
    a person's measurements, a setting's values, a fabric's "Bought") opens **full screen**, like a long text: ✕ (discards) and the title on the left, Save on the right of
    the top bar, so Save is never behind the keyboard; the fields scroll. A form that starts with taps ("New fabric")
    focuses nothing, so the keyboard only opens when a field is tapped. **(2026-12-02)** A "New …" form focuses its
    first typed field only when that one is required (the name of a pattern, person, machine, setting or expense; not when it
    was filled in from a picker); a photo tile above it doesn't count. It shows the same field rows and widgets as
    the record's page, a photo tile on top when the record has photos; fields it doesn't show as inputs are in an
    "Add details" row as on the page: a chip opens the field's own dialog on top of the form (2026-12-12;
    before, in place of it, and the form lost its scroll position), and once filled the value is a row in the form
    that a tap edits. Back in the form, the keyboard stays closed until a field is tapped. Cancel also drops a chosen
    photo.
  - Texts (names, notes, size, fabric, a pattern's designer) are shown read-only. Tapping one or its ✎ opens a text
    dialog; ✎ in the top bar renames. **Two ways to edit (2026-12-03):** a single field (name, notes, a type) is
    edited alone, on every page; only a group of values (a person's measurements, a setting's values, a fabric's
    "Bought") opens one full-screen form, which a tap on the group or its ✎ opens.
  - **Long texts (2026-12-01; before, they used the small text dialog and long notes were cramped):** the notes of
    projects, patterns, people and purchases and a project's fabric open a full-screen text editor instead: a top
    bar with ✕ (discards), the text's name as title and Save; the text sits borderless on the page (the name as
    placeholder while empty), fills the screen above the keyboard and scrolls; the cursor starts at the end. It follows the text dialog's rules below (back saves changed text). Names, size and a pattern's designer
    keep the small dialog. Machine and setting notes use the same editor (2026-12-03).
  - **A setting's values (2026-11-30; before, each value was edited one by one, which was slow, and empty values
    were hidden):** one full-screen form "Values" with all fields of the machine's type, empty ones too; a tap on the
    values opens it. Back saves, like in a text dialog; ✕ discards. A machine's and a setting's name (✎ in the top bar)
    and notes are edited alone like on every page (2026-12-03).
  - **Dates in a form (2026-12-03):** a date looks like a
    field: its label above ("Date", "Bought on" …), the date in an outlined box with a calendar icon; a tap opens
    the date picker. On a page a date is a value row like any other (label with ✎, a tap opens the picker).
    The picker offers no day after today, in forms and on pages (2026-12-23). A date already in the future stays until another day is picked.
  - Nothing asks "Discard changes?", with one exception (2026-12-23): ✕ or back in a "New fabric" or "New notion" form with
    several photos asks "Discard 8 fabrics?" (§4.4), because many photos and amounts would be lost at once. Otherwise a tap
    outside a dialog does nothing and Cancel discards. Back in a text dialog
    that edits existing text saves, like back in a form (2026-11-29, long notes got lost); back in a "New …" dialog
    discards, so nothing is created by accident. In a form ✕ discards and back saves. While a text dialog
    can't be saved (an emptied name), its Save is grey and back does nothing; one left unchanged closes, like a form; only a space typed is no change.
  - **What a form needs (2026-12-23; before, Save was grey without a reason and back did nothing):** Save can always be
    tapped. If a required field is empty or a value is wrong, nothing is saved: the form scrolls to the first such field,
    focuses it, and the field says what it needs. Back in a form that saves on back does the same if something was changed.
    - A required empty field says "Needed to save" / "Zum Speichern nötig" below it, only after such a tap, until it is
      filled. Where one of several is enough it names them: "Needed to save: a photo, a type, a material or a name" /
      "Zum Speichern nötig: Foto, Stoffart, Material oder Name" (below the type, §4.4), "Needed to save: at least one
      measurement" / "Zum Speichern nötig: mindestens ein Maß" (below the first one, §4.2).
    - A wrong value is red and says why at once, while typing: "A number with at most two decimals" / "Zahl mit höchstens
      zwei Nachkommastellen" (a price, metres), "A number like 1 5/8 or 1.625" / "Zahl wie 1 5/8 oder 1,625" (yards and
      inches, 2026-12-27), "Whole numbers only" / "Nur ganze Zahlen" (pieces, width, weight), "Too
      large: at most 999,999" / "Zu groß: höchstens 999.999" (more digits than fit; 9,999,999 for a price or metres), "1 to
      300 cm" / "1 bis 300 cm" (a measurement; "1 to 118 in" / "1 bis 118 Inch", §9); a duration keeps its examples (§3.3).
    - A length nobody touched keeps exactly what is stored (2026-12-27), also where the field shows it rounded or it is over a
      limit (300 cm is 118 1/8 in): correcting one measurement never changes the others.
    - **Fractions (2026-12-27):** in inches and yards (§9), while a field for an amount, a measurement or a tool's length is
      being typed in, chips from 1/8 to 7/8 show below it (below the row, where two fields share one), in rows of
      four and three; the number keypad has no "/". One adds its fraction to the number ("1" → "1 5/8") or replaces the fraction or
      the decimals there ("1.6" → "1 5/8"); a tap on the ticked one removes it. The same in dialogs, forms, pages and tools; none in metric.
    - However often Save or Done is tapped, a form or text dialog saves once. Only while photos are being prepared Save is grey (§3.5).
    - The keyboard's Next goes to the form's next text field, past chips and menus. Done on the last one saves. Only in a
      full-screen form where a choice or date comes after it (New expense, "Bought") Done just closes the keyboard, so
      nothing is saved unseen; a small dialog (time) shows everything at once. In a text of several lines (adjustments) the key starts a new line.
  - An open dialog or form keeps what was typed when the phone is rotated (2026-12-03), also a "New …" form opened
    from a project's picker. "New setting" also keeps it when Android closes Thimbly in the background, on a machine's
    page as on a project (2026-12-23).
  - Status, timer, photos, linking or unlinking patterns, person, settings and tags, and a machine's or pattern's
    type (on its page) apply immediately. **A fixed list looks the same everywhere (2026-12-02):** chips (colours: swatches) in the form, and the
    same chips in a small dialog when the value is tapped on the page, the chosen one ticked; a tap picks and saves.
    **Colours (2026-12-23):** any number, for fabrics and notions; a tap adds one or removes a ticked one and
    is saved at once, and the dialog on the page stays open until Done.
    Where the value may be empty (a pattern's type, a fabric's type, material, colours and pattern), a tap on the ticked one clears it,
    in the form and on the page; there is no "Remove" button.
  - Every text field has its label fixed above it (as on the read-only page), never floating inside, so fields
    keep their size when focused. A pre-filled field opens with the cursor at the end (2026-12-01); a number is filled in exactly, with plain digits and a dot or comma, also where the phone writes other digits (2026-12-22). Search fields have only a placeholder.
- Pickers (pattern, person, machine setting, machine, tag) have a search field and a "Create “…”" row that creates the
  item from the typed name, or opens its "New …" dialog (§2) with the name filled in when it has more fields (pattern,
  person since 2026-12-03, machine, machine setting). The keyboard starts the search with a capital, as in the name fields (2026-12-23). A tap picks and closes; the tag picker picks several (checkboxes, Done).
  Typing finds a pattern, fabric or notion by the same words as its list in the Sewing room, e.g. its type (2026-12-12), a machine setting by its name and machine; a fabric's "1.5 m left" isn't searched (2026-12-22).
- Back: the system back gesture or the arrow in the top bar.
  Links between pages keep the way back short (2026-12-02; costs → fabric → project needed five backs to get home):
  opening a project from anywhere leaves only home below it, so one back returns to the project list; opening any
  other record already on the way back returns to it instead of opening it a second time, so going back and forth
  between a project and its fabric never piles up. There is no Home button (Google apps don't have one).

## 3. Projects

### 3.1 List and creation

- Sections **In progress, Planned, Done, Abandoned** (collapsible; Done and Abandoned start collapsed, then each section
  stays as the user left it). Abandoned / "Abgebrochen" (2026-12-26, §3.2) shows only while there is such a project, as cards. Inside a section the project with a running timer comes first, then by last activity (any change to the
  project or its links, time or photos).
- A card shows the cover photo, name, first pattern and person, total time, and a start/stop timer button.
- **Done as a gallery (2026-11-28):** Done projects show as a grid of tiles (two columns on a phone, §1) instead of cards: the cover
  photo (square, cropped; a garment icon without one), below it the name and "person · finish month" (e.g.
  "Anna · Mar 2026"). A tap opens the project; tiles have no timer. Also while searching.
- Search matches name, person, pattern names, tags, size (also each pattern's), adjustments, linked fabrics (name, type, material, colours, print), linked notions (name, kind, size, colours) and notes. While the search field is empty it shows
  the tags and people of the projects as chips ("Labels", "People"); a tap searches for one, so filtering is the search
  (no separate filter row, 2026-11-27). No match shows "Nothing found."; back closes the search.
- "New project" asks for the name, creates a Planned project and opens it.
- "Sew again" on a Done project's page creates a Planned one from it (§3.2).
- "New project" on a fabric's page does the same as here and links the fabric (§4.4).

### 3.2 Project page

One scrolling page. The top bar shows the name with ✎ (rename dialog), share as PDF (§3.6) and delete (with Undo), and while
In progress a ⋮ menu ("More options" / "Weitere Optionen") with "Abandon project" / "Projekt abbrechen" (below).

Above the sections, the cover photo (§3.5) fills the content width at 4:3 (cropped) once the project has a photo
(2026-11-28); a tap opens it in the viewer. A project without photos starts with the status.

1. Status: Planned · In progress · Done (segmented buttons). While Done, close below it a chip **"+ Sew again" /
   "+ Nochmal nähen"** (2026-12-24; before, an outlined button, which looked lost between the status and Time).
   While Abandoned, a line "Abandoned on <finish date>" / "Abgebrochen am …" with **"Resume" / "Fortsetzen"** replaces the buttons.
2. Time (§3.3).
3. Photos (§3.5).
4. Patterns, one row each (2026-12-01): "Pattern · Type" (§4.1) with × (removes, with Undo) and below
   it the pattern's **Size** and **Adjustments** (German "Änderungen") for this project, e.g. "Size 122 · FBA 2 cm, lengthened 3 cm"
   ("Add size and adjustments" while both are empty). A tap on the row opens a dialog titled with the pattern's name:
   Size (one line, e.g. "122", "M", "38/40"), Adjustments (several lines), and "Open pattern" (saves, then opens the
   pattern), Cancel and Save; back saves. "+ Pattern" below the rows picks or creates one. A project without patterns
   keeps one **Size** line for the whole project (repairs, alterations); linking a pattern to a project that has none
   yet pre-fills that pattern's size with it. The project's Size line is shown like notes: "Add size" or ✎ opens a
   text dialog.
   **Fabric** (2026-12-02), below the patterns: the fabrics linked from the stash (§4.4), one row each: "Name ·
   Type · Material", of the last two what is set (2026-12-23), or the fabric's label without a name (§4.4), with × (removes, with Undo) and below it "1.2 m used · 1.8 m
   left" (without "left" while the fabric has no amount; "Add amount" while empty; 2026-12-05). **In a Planned project (2026-12-22) it reads "1 m planned" /
   "1 m geplant"**, without "left". A tap on the row opens a dialog titled with the fabric's label: "Used (m)", in a
   Planned project "Planned (m)" / "Geplant (m)" (numbers with comma or dot, at most two decimals; empty = not known).
   Below it a hint follows the typing (2026-12-05): "Leaves 1.8 m" / "Danach übrig: 1,8 m", what would be left (§4.4)
   with this field's value in place of the saved one, the same number as on the row and the fabric's page. In a Planned
   project everything planned is taken off too, so it shows whether the fabric is enough for all plans. Below 0 it reads
   "0.5 m too little" / "0,5 m zu wenig" in the error colour; Save still works, as a stash record can be wrong. There is
   no hint while the fabric has no amount. Then "Open fabric" (saves, then opens
   the fabric), Cancel and Save; back saves. "+ Fabric"
   below the rows picks or creates one (§2). Fabric that isn't in the stash goes into the notes: the separate free-text
   "Fabric" field was dropped (2026-12-02, redundant with the notes); its text is appended to the notes on start and
   when restoring a backup that still has it, like "What I learned" (§3.4).
   **Amount right after the pick (2026-12-22):** picking an existing fabric or
   notion links it at once and then opens this dialog by itself, whatever the project's status and with or without a
   stock amount. Here "Skip" / "Überspringen" stands in place of Cancel: it drops what was typed; "Open fabric" /
   "Open notion" is left out. No way of closing the dialog removes the link; without an amount the row shows "Add
   amount". A re-added one that comes back with its old amount (§6) shows it in the field, and Skip keeps it. Thread
   (§4.5) and one just created with "Create “…”" don't ask. The picker lists used-up ones last; while
   searching, the better hits come first (§2), and used-up ones last among them and among the other hits. Without a
   photo, its thumbnail shows the colours, as in the grid (2026-12-23).
   **Notions** / "Kurzwaren" (2026-12-22), below Fabric: the notions linked from the stash (§4.5), with the same rows
   ("Name · Kind" or the label, below it "4 pcs used · 8 pcs left" or "Add amount", × with Undo), the same dialog
   ("Used (pcs)" / "Verbraucht (Stk.)" or "Used (m)", "Leaves 8 pcs" / "Danach übrig: 8 Stk." or "2 pcs too little" /
   "2 Stk. zu wenig"; in a Planned project "1 pc planned" / "1 Stk. geplant" and "Planned (pcs)" / "Geplant (Stk.)"),
   "Open notion" / "Kurzware öffnen") and "+ Notion" / "+ Kurzware" below the rows, which
   picks ("Choose notion" / "Kurzware wählen") or creates one. Empty picker: "No notions yet – type a name above. The
   stash shows how much of each is left." / "Noch keine Kurzwaren – tippe einen Namen ein, um eine anzulegen. Der Vorrat
   zeigt, wie viel jeweils übrig ist." A thread without an amount has no second line (2026-12-23; before, "Add amount",
   which its dialog then advised against, §4.5); a tap on the row still opens the dialog.
5. Sewn for (one person, same chip pattern). Below it, read-only, the person's measurements (§4.2) under a heading
   "Measurements from <date> (<count>)": the newest ones, or once Done or Abandoned, the newest ones measured on or before the
   finish date (none if there are none). They start collapsed on every visit (2026-12-01, they crowded the page); a tap
   on the heading shows or hides them, a tap on them opens the person. Corrected, redated or deleted measurements (§4.2)
   show here at once; a project stores no copy.
6. Machine settings (chips "Setting · Machine"; tap opens it, × unlinks, "+ Machine setting" picks or creates one,
   §5.2).
7. Tags, shown as "Labels" (chips; × removes with Undo; "+ Label" opens the picker in its several-at-once mode: the
   labels in use and the starter suggestions Repair, Upcycling, Alteration, Gift, Costume, Toile, Quick sew,
   each with a checkbox. The ticked labels come first, then a line, then the others, both alphabetical (ticking moves
   a label above the line); every row has the same height. The search field
   says "Search or new label"; a label in use has ✎, which opens "Rename label" (in place of the picker, back to it
   after Save) and renames it on every project, merging with an existing label of that name; a tap ticks or unticks at once (no Undo: tick again), typing offers "Create “…”", Done closes; a tap
   on a chip does nothing). Tags have no list of
   their own: the names in use on any project are the tags, so an unused one disappears.
8. Notes (shown as text; "Add notes" or ✎ opens a text dialog).
9. Started / finished dates; a tap opens the date picker (2026-11-29, e.g. for a project entered afterwards). It
   offers no day after today, no start after the finish and no finish before the start. They are value rows like
   the others ("Started", "Finished", side by side; 2026-12-03, before small grey text that didn't look tappable).
   While Abandoned, the finish date is labelled "Abandoned" / "Abgebrochen".

Sections 4–8 show only once filled (2026-11-25): empty ones fold into one row of chips below them (pattern,
size (only without patterns), fabric, notion, person, machine setting, tag, notes), so a new project shows little more than status and photos. The row
is headed "Add details" / "Details hinzufügen" (2026-11-29; before "Add", which read like optional extras). A filled
section keeps its own add chip where more can be linked (patterns, settings, tags).

Removing a link, the person, a tag or a time entry offers Undo.

**Status effects:** In progress or Done sets the start date if missing; Done sets the finish date if missing (today)
and stops a running timer. Leaving Done keeps the finish date (2026-11-29; it used to be cleared without Undo): it is
hidden and unused (measurements, gallery) until the project is Done again, which brings it back, unless the start
was moved after it in the meantime (then today).

**Abandoned (2026-12-26):** for a project that won't be finished but should be kept, e.g. a T-shirt whose pattern fitted badly.
- Only an In progress project can be abandoned: a Planned one was never cut and can be deleted, a Done one is finished.
- "Abandon project" asks nothing, no reason either (it goes into the notes), and shows "Project abandoned" / "Projekt abgebrochen"
  with Undo. Undo restores the status and the finish date as they were; a timer that was stopped stays stopped, and a second
  timer can't come back (§3.3). It does nothing if the project was resumed meanwhile.
- The finish date becomes today, also if an older one from Done was kept (Undo restores that one). It can be changed below
  like Done's. "Resume" sets the project to In progress and clears the date, so a later Done gets its own day. No Undo for
  "Resume": the project can be abandoned again.
- Otherwise it follows Done: a running timer stops and a long one asks (§3.3), there is no Start, the measurements are those of the finish date, and its fabric and
  notions stay used (§4.4), also once it is deleted (§6).
- Only for Done, as they mean a finished garment: the gallery (§3.1) and "Sew again".

**Sew again (2026-12-24):** creates a Planned project from this Done one and opens it (§2: one back returns home). Nothing
is asked.
- Copied: name, size, person, and the links to patterns (with size and adjustments), machine settings and labels, in
  their order. Links that were removed are not.
- Not copied: fabrics and notions with their amounts, photos and cover, time, notes, start and finish date. So the stash
  doesn't change; picking a fabric asks for its amount as always. The person's measurements aren't stored with a project.
- The Done project doesn't change, nor does its place in the list.
- All rows are stored in one transaction. If that fails, the page stays open with §2's message.
- The chip does nothing while the new project is being stored and opened, so a double tap creates one.
- Once it is stored, the new page shows the message "New project created" / "Neues Projekt angelegt", as it looks much like
  the old one; an Undo bar still on screen stays, and the message follows it (§6). "New project" shows none.
- No Undo bar, as for "New project"; the new project is deleted like any other (§6).

### 3.3 Time tracking

- **Time tracking** can be switched off in Settings (§9; on by default). Off hides the Time section and the cards'
  timer button and total; a running timer still shows its Stop. Recorded entries stay (and stay in backups).
- Start/stop on the project page and on the list card; a Done or Abandoned project shows no Start (time can still be added by
  hand). Only one timer runs at a time: starting one stops the other.
  Starting the timer moves a Planned project to In progress. Deleting a project stops its timer first, so
  Undo never brings back a second running timer.
- "+" adds time by hand: duration (`45`, `1:30`, `1.5h`, `1,5 h`, `20 min`) and a day (stored as starting at noon).
  The time dialog follows the rules of §2 (2026-12-03): the day is a date field labelled "Date", the button says Save, Done on the duration saves; back in "Add
  time" discards like a "New …" dialog, back in a correction saves.
- Total = all entries, the running one counted up to now. "Show entries" lists them (day, duration) for deletion;
  the running entry has no remove button (stop the timer first), for the same Undo reason.
- **Correcting (2026-11-26):** tapping a finished entry opens the same dialog as "+", pre-filled (`h:mm`, its day);
  Save replaces duration and day. The entry keeps its start time on the same day, otherwise it starts at noon of the
  new day.
- **Forgotten timer:** a timer that stopped after running 4 h or more, however it stopped (Stop, starting another
  timer, Done, Abandoned), opens that dialog on the current screen, titled "<project> – really <duration>?"
  and pre-filled with the measured time. Save corrects it, Cancel keeps it. The question is
  remembered until it is answered (2026-12-12; before, it was lost if Android closed Thimbly while it showed) and
  asked the next time the app is open, also after a Stop from the notification; several are asked one after another.
  An answer that can't be stored (§2) closes the dialog too, and the question comes back the next time (2026-12-24).
- **Notification (2026-11-30):** while a timer runs, also with Thimbly in the background, an ongoing silent
  notification shows the project's name and the time counting up, with a **Stop** button; a tap opens Thimbly. On
  Android 16 it also shows as a chip in the status bar. Swiped away, it comes back when Thimbly is opened or another
  timer starts; after a restart of the phone, too. Starting a timer asks to allow notifications while they are
  not allowed (Android stops asking after the second "Don't allow"); without them there is no notification and
  nothing else changes. It always shows what is stored: if a Stop can't be stored (§2), timer and notification run on.

### 3.4 Completion

Setting a project to Done only changes the status: no dialog, no extra fields; what went well or wrong goes into the
notes (2026-11-25). The former rating and "What I learned" are no longer shown; text left in "What I learned" (also
from an imported older backup) is appended to the notes.

### 3.5 Photos

- Projects and patterns have any number of photos. The photo row and the viewer show the newest photo first (the order they were added) and the row starts with one "Add
  photo" tile (2026-12-03; before it ended with it, out of sight once there were a few photos), which offers "Take photo" or "From gallery" (the Photo Picker, several photos at once). The system
  camera returns one photo per launch (no CAMERA permission, §1), so after a camera photo is stored the snackbar says
  "Photo added" with the action "Another photo", which opens the camera again (2026-11-28); a failed photo shows the
  message below instead. Tap opens the full-screen viewer (swipe, pinch zoom; a zoomed photo can be dragged up to its edges, 2026-12-22), whose top bar has "Use as cover"
  (projects and patterns; the star is filled while the shown photo is the pinned cover, tap again to choose automatically) and
  delete (with Undo); long-press in the row offers the same as a shortcut.
- **Photos that can't be added (2026-12-23):** wherever photos are added (the photo row, the "New …" forms, several at
  once), the good ones are kept and the app says how many failed: "2 photos could not be added" / "2 Fotos konnten nicht
  hinzugefügt werden", with §8.2's message about the storage space below it if that was full. The photo row says it in the
  snackbar; a form says it below its photo tile until the next photo is chosen. "Take photo" on a phone without a camera app
  counts as one failed photo (2026-12-24).
  - A form keeps a photo that is still being prepared when the phone is rotated, from the gallery and the camera; Save
    waits for it. A photo that can no longer be read after Android closed the app counts as not added.
  - A form's photo is prepared once, in its final size, and only moved into place on Save; "Fine photos" (§9) counts when it
    is chosen (2026-12-24).
  - If only the photo can't be stored when a new record is saved, the record is saved with everything typed and the
    snackbar says so. (Several at once: no record without its photo, §4.4.)
- **Rotate and crop (2026-12-09):** the viewer's top bar has "Edit photo" wherever it has delete. It opens a
  full-screen editor showing the whole photo with a crop frame around it: drag a corner to resize the frame (any
  shape, at least a tenth of each side), drag inside it to move it; outside the frame the photo is dimmed. "Rotate"
  turns the photo and the frame 90° clockwise (a camera held flat over the table often guesses the orientation
  wrong). "Done" saves, ✕ or back discards; "Done" without a change just closes. Adding a photo still asks for
  nothing.
  Saving cuts and turns the stored JPEG and re-encodes it as JPEG 85 (no downscale; files stay immutable): the edited
  photo is a new photo that takes the original's place, with its caption, day, position and cover pin, and the
  original is deleted. The snackbar says "Photo edited" with Undo (60 s), which brings the original back, pin
  included, and deletes the edited one. A failed edit says "Photo could not be edited", with
  §8.2's message if the storage was full (2026-12-24), and keeps the original. A photo deleted while its edit is still
  being stored stays deleted: the edit fails, and Undo of the deletion brings the original back.
- Share (2026-11-26): the viewer's top bar also has share (every viewer, also "From projects", §4.1). A copy of the
  stored JPEG (`thimbly-<id prefix>.jpg`, at most 2048/4096 px, no EXIF) goes to the Android share sheet via the cache's
  share folder, like a shared backup (§8.2); no permission needed.
- **Captions (2026-12-01):** every photo can have a short caption ("cut out", "first fitting"), so the photos read as
  a progress log. The row shows only the photos (caption and day under each thumbnail cluttered it, 2026-12-01).
  The viewer shows caption and the day it was added ("12 Mar", "12. März"; with the year when it is not the current
  one) over the bottom of the photo ("Add caption" while it has none; hidden while
  zoomed in); a tap opens a text dialog "Caption" (one line, may be empty). Adding a photo asks for nothing.
- Cover: the pinned photo, otherwise the newest one. A pattern's cover is the pinned photo, otherwise its oldest one,
  usually the envelope taken first (2026-11-26); it shows as a thumbnail in the Sewing room's pattern list and the pattern
  picker.
- Pipeline: decode, apply EXIF orientation, downscale to at most 2048 px on the long edge (4096 px
  with the "Fine photos" setting, §9; photos already stored keep their size), flatten transparency onto white, re-encode as JPEG 85 (drops
  all EXIF, including location), store as `filesDir/photos/<photoId>.jpg`. The row is inserted after the file is
  written and forced to storage (fsync of the file and its folder, 2026-11-26: without it a crash or power loss
  seconds later left the row with an empty or missing file). A deleted photo's file is removed with its row after the 60 s Undo window (§6); files without a row
  (e.g. after a crash) are removed once older than that window. A batch (§4.4) stores all its files first, then all rows in one transaction.

### 3.6 Share as PDF (2026-12-13)

A project can be shared as a one- or few-page A4 PDF, a "project sheet" to send to someone or print (a tester asked
to share projects). Nothing is stored; there is no import.

- **Entry:** the share icon in the project page's top bar, left of delete ("Share as PDF" / "Als PDF teilen"). One
  tap, no dialog (simplicity over options): the sheet shows what the project page shows except the person's
  measurements, which stay on the phone (sharing them is a separate idea, ROADMAP).
- **While it is built** the icon shows a spinner and does nothing more; then the Android share sheet opens with the
  PDF (via the cache's share folder, like a shared backup, §8.2); messengers, email and PDF viewers (which also
  print) take it. A failure says "Couldn't create the PDF" / "PDF konnte nicht erstellt werden".
- **File name:** "<project name>.pdf"; `/ \ : * ? " < > |` and control characters become "_", whitespace is
  collapsed, at most 80 characters before ".pdf".
- **Layout** (A4, 18 mm margins, system sans-serif, black text, the only colour is in the photos; texts in the app's
  language, dates as in the app):
  - Header: on the left the name (20 pt bold), below it (10 pt) the status with started – finished and the total time
    ("Done · 3 Mar 2026 – 14 Mar 2026 · 6 h 40 min"; one date when both are the same day; dates and time only when set,
    time only while time tracking is on, §3.3), "Sewn for <person>", and the labels ("Gift · Costume", 8.5 pt grey). On
    the right, the cover photo (§3.5) 70 × 52.5 mm, a third of the width of A4 (4:3, cropped like the page's cover);
    without photos the text uses the full width.
  - Then the filled sections, each with an 11 pt bold heading above a thin grey line, body 10 pt, secondary text 8.5 pt
    grey: **Patterns** ("**Twirl dress Frieda** by Keine Naht · Dress" / "… von Keine Naht · Kleid", only the name bold;
    below it "Size 122 · <adjustments>", then the link (grey, without "https://" and "www.", never cut off, so it can be
    typed from paper); a project without patterns shows its "Size" line instead), **Fabric** ("**Name** · Type · Material",
    of the last two what is set (2026-12-23), or the label without a name (§4.4), right-aligned "1.2 m used"; below it what is set of "95% cotton, 5% elastane · 220 g/m² · 150 cm wide" / "… · 150 cm
    breit"; not the price, where bought, location or the fabric's notes), **Notions** ("**Name** · Kind", without the kind Other (2026-12-23), or the label,
    right-aligned "4 pcs used"; a Planned project's fabrics and notions say "1 m planned" instead (2026-12-22); below a name the size and colours, "20 cm · Blue/White"; not the price, where bought, location or notes), **Machine
    settings** ("Setting · Machine" bold, below it the values "Stitch length: 2.5 · Needle tension: 4 · …", then the
    setting's notes), **Notes** and, last, **Photos**: the other photos in their page order, 3 per row, about 55 × 41 mm
    (4:3, cropped), below each its caption (8 pt, at most 2 lines) and day (grey).
  - A photo tile or a pattern, fabric, notion or setting never splits across pages (a pattern's details, a fabric's details and
    a setting's values and notes show at most 6 lines each, ending in "…"); long notes continue on the next page.
  - Footer on every page, 7.5 pt grey: "Thimbly · <today>" on the left, "<page> / <pages>" on the right.
  - Photos are scaled down for print (about 150 dpi), so a sheet with many photos stays a few MB. A photo whose file is
    missing is left out.

## 4. Sewing room: patterns, people, expenses, fabrics, notions

### 4.1 Patterns

Name, type, designer, link, notes, photos, and "Used in" (projects linking it; each with its cover thumbnail since
2026-11-30, as on people and settings). A photo chosen in "New pattern" (the envelope) becomes its first photo; if it can't be added, see §3.5. Deleting a pattern removes it from its
projects (with Undo).

**Type (2026-11-27):** what the pattern sews, one of dress, skirt, T-shirt, hoodie & sweater, blouse & shirt ("Top" until
2026-11-28, so older patterns typed that way may be other tops), trousers, jacket (also coats), bag (also
accessories), other; who it is for comes from the person. Optional: the "New pattern" dialog (from "+" and
from a project's "Create “…”") shows the type chips under the name, none preselected, a second tap deselects
(2026-11-28); without one it is a chip in the page's "Add details". Shown read-only, a tap or ✎ opens the choice dialog
"What is it?"; it can be changed any time, and a tap on the ticked type clears it (2026-12-02). The Sewing room's pattern list is grouped by
type like the home list by status ("Dress (3)", not collapsible) once any pattern has a type; patterns without one come
last under "No type". A project shows it in its pattern chip.

**Link (2026-12-02):** a web address of the pattern ("Link" / "Link": the shop page, the designer's site, a
sew-along), stored as typed (trimmed, nothing rejected) and typed with the address keyboard. The page shows it on one
line, cut off with "…"; a tap edits it like any text, the ↗ icon beside it opens it in the browser ("https://" is
added when it has no scheme; "No app can open this link." / "Keine App kann diesen Link öffnen." when none can).

**From projects (2026-11-26):** below its own photos, the pattern page shows a read-only row of all photos of the
projects linking it, newest first ("how did it turn out last time, and on whom?"). A tap opens them in the viewer
without cover or delete; the shown photo's project name sits at the bottom and opens that project.

### 4.2 People

Name, measurements, notes, "Used in". A deleted person no longer shows on projects.

**Measurements (2026-11-25):** a fixed set: height, bust / chest, waist, hips, back length, arm length, inside leg;
in cm, numbers only (comma or dot), the field shows "cm"; or in inches to the nearest 1/8 (§9). The page shows the newest ones, only the filled values, two per
row under "Measured on <date>", or "Not measured yet".
**A tap on them or ✎ corrects them (2026-12-23; before, it stored changed values as today's measuring, and older ones
stayed hidden):** a full-screen form titled "Correct measurements" / "Maße korrigieren" with the date on top ("Measured
on" / "Gemessen am"; the picker offers no day after today) and all fields. Save needs at least one value, each a number
between 1 and 300 cm (§2). Unchanged, it stores nothing. The trash icon beside Save asks "Delete “<date>”?" and
closes the form; the snackbar "Measurements deleted" / "Maße gelöscht" offers Undo (§6).
**"+ Measure again" / "+ Neu messen"** below the values, once there are any, opens the same form titled "Measurements",
without the trash icon, dated today and filled in with the newest values. Save always adds a measuring, also with
unchanged values (measured again, nothing changed); back without a change adds nothing. While nothing is measured yet, a
tap on "Not measured yet" opens this form empty.
**"Earlier measurements (2)" / "Frühere Maße (2)"** below that, only if there are any: a heading that starts collapsed on
every visit, below it one row per older measuring with its date, newest first. A tap opens it in the form to correct it.
Several measurings may have the same date; the one added last counts as the newer one. Finished projects show the newest
one measured on or before the finish date (§3.2), so a correction, another date or a deletion shows there too.
In "New person" (§2, 2026-12-03) "+ Measurements" opens the form for new ones on top of it (Save there keeps the values
and the date in "New person", and may leave all empty); once filled they show as on the page, a tap edits them, and Save
in "New person" stores them with the person.

### 4.3 Expenses

**(2026-11-28)** A log of what sewing costs ("what does my hobby roughly cost?"): fabric, notions, patterns, tools,
machines. Not linked to projects. Shown as "Expenses" / "Ausgaben" since 2026-11-29; one entry is "an expense" / "eine Ausgabe", its name is asked as "What for?" / "Wofür?" and
its price is labelled "Amount" / "Betrag". Code, database (`purchase`) and backup keep the name purchase.

- A purchase has a name ("Jersey 2 m"), a price, a category, a date, notes (optional, 2026-11-28, schema 5) and
  where it was bought ("Where bought" / "Wo gekauft", optional, one line, e.g. a shop or market; 2026-12-02, schema 8).
  Categories are a fixed list: Fabric, Notions, Patterns, Tools, Machines, Other.
- "+" opens one dialog with the required fields: name, price (numbers with comma or dot, at most two decimals; the field shows
  the currency), category (chips, Fabric preselected) and date (today, a tap opens the date picker). Save opens the new purchase's page; tapping a purchase in the
  list opens it too, like any Sewing room record: price, category, date, where bought and notes read-only (where bought and notes
  under "Add details" while empty), a tap edits one (price dialog, category choice, date picker, notes dialog), ✎ renames, the trash icon
  deletes (Undo, §6).
- The list shows the total on top, then the purchases by year, newest first, each year with its sum. Category chips
  above the list filter the list and all sums (a tap picks one category, a second tap shows all again).
  A category without expenses shows below the total "No expenses in this category yet." / "Noch keine Ausgaben in
  dieser Kategorie.", centred under the expenses icon like other empty states (§2, 2026-12-23); a search without a hit shows "Nothing found." there.
- One currency for all purchases, chosen in Settings (§9); the default is the currency of the phone's region, stored
  when a purchase is first saved or edited, so a later region change doesn't relabel the amounts. Changing it
  changes only how amounts are shown, not the amounts. Prices are stored in hundredths, shown in the locale's format with up to two decimals
  (also for currencies without cents).
- A fabric's price is an expense too (§4.4, 2026-12-02), so totals stay in this one table: one record seen from the
  money side. Its page shows a read-only row "Fabric" with the fabric's thumbnail and label; a tap opens the fabric.
  The same goes for a notion's price (§4.5): category Notions, row "Notion" / "Kurzware".
  Deleting it leaves the fabric in the stash without a price; changing its category keeps the link.

### 4.4 Fabrics

**(2026-12-02, step 1)** A stash of fabrics: what is on the shelf, how much is left, and which projects used it.
**(2026-12-02, step 2)** Price and where bought, stored on a linked expense (§4.3).

- **New fabric** ("+" in the list, or "Create “…”" in a project's fabric picker, which fills in the name): a
  full-screen form (§2; 2026-12-02, taps first and typing last, so it stays quick) with an "Add photo" tile on top (a
  tap offers "Take photo" or "From gallery", the chosen photo then shows in the tile with ×), the type field ("Fabric
  type" / "Stoffart") and the material field ("Material") side by side, both empty until chosen (2026-12-23), the colour swatches (any number) and the pattern chips (none chosen; a second tap
  clears), amount (m, numbers with comma or dot, at most two decimals) and width (cm, whole numbers) side by side (in yards and whole inches: §9),
  a "+ Price" chip (step 2, in "Add details") that opens the same "Bought" form as the page (below) on top of this one, and once
  filled shows "€24.90 · Stoffkiste · 3 Mar 2026" (a tap edits it, "Remove price" clears it), then the name ("Name (optional)"), showing the label of what is chosen as its placeholder, and last
  "Add details" with composition, weight, location and notes (2026-12-02). All are optional, but Save needs
  a photo, a type, a material or a name, so no empty tile lands in the stash; then the fabric's page opens (from a project:
  the fabric is linked, the project stays open). The photo becomes the fabric's first photo (if it can't be added: §3.5); a price creates the
  fabric's expense (below).
- **Several photos at once (2026-12-23),** to get an existing stash into the app quickly: in the form opened with "+" in the list,
  "From gallery" takes up to 30 photos, and each becomes its own fabric. Beside the empty photo tile stands "Several gallery
  photos: each becomes its own fabric." / "Mehrere Fotos aus der Galerie: Jedes wird ein eigener Stoff." One photo is used as
  always. If the phone's file chooser returns more than 30, "Only the first 30 were taken." / "Nur die ersten 30 wurden übernommen."
  A form opened from a project's picker takes one photo and has no hint.
  - With two or more photos the form becomes the **batch form** "Add 8 fabrics" / "8 Stoffe hinzufügen": on top one type for
    all, "Fabric type for all 8 (optional)" / "Stoffart für alle 8 (optional)" (a type chosen before stays), below it one row
    per photo with "Amount (optional)" / "Menge (optional)" and × to remove it. The keyboard's Next goes to the next amount.
    Nothing checks for duplicates, and no photos can be added.
  - The photos are prepared one after the other; Save waits: "Preparing photo 3 of 8" / "Foto 3 von 8 wird vorbereitet". Those
    that can't be read are skipped and counted (§3.5). Rotating keeps photos, amounts and progress.
  - What was typed before (name, colours, an amount …) is hidden, not used, and never blocks Save; only if there is any, the
    form says "Your other entries are not used for several photos." / "Deine anderen Angaben gelten nicht für mehrere Fotos."
    Once a single photo is left, the normal form is back with those entries, and the row's amount, if any, in its amount field.
  - ✕ or back asks "Discard 8 fabrics?" / "8 Stoffe verwerfen?", "Nothing has been saved yet." / "Es wurde noch nichts
    gespeichert.", with "Keep editing" / "Weiter bearbeiten" and "Discard" / "Verwerfen" (§2).
  - Save creates one fabric per photo with its photo, the type and its amount, the first photo's on top of the list, and shows
    the list from the top without search and filters: "8 fabrics added" / "8 Stoffe hinzugefügt" with Undo, which removes them
    all (§6). A photo that can't be stored creates no fabric; the snackbar counts it.
- **Price and where bought (2026-12-02, step 2):** kept on an expense of category Fabric linked from the fabric
  (`fabric.purchaseId`), never twice. On the page a "Bought" detail: "€24.90 · Stoffkiste · 3 Mar 2026" (where bought
  only if set); without an expense it is the "+ Price" chip in "Add details". A tap opens one full-screen form
  "Bought" / "Gekauft" (§2): price (required), where bought, date (today, a tap opens the date picker). Saving the
  first time creates the expense, named like the fabric (its name, or its label without one; renaming the fabric
  later leaves the expense's name), and links it; later saves change that expense. "Remove price" at the bottom of
  the form (only once there is one) deletes the expense (Undo, §6); a new price within the Undo window brings that expense back, so Undo can't count it twice. The word "expense" isn't needed on the fabric
  page. Deleting the fabric keeps its expense (the money was spent). There is one expense per fabric: the price of a
  later purchase is a normal expense (§4.3; 2026-12-22).
- **Name optional (2026-12-02):** a stash is mostly "the blue striped jersey", recognised by its photo. Wherever a
  name would show (tile, project row, picker, page title), a fabric without one shows its **label**: type · material ·
  colours · pattern from what is set, several colours joined by a slash ("Jersey · Cotton · Blue/White · Stripes", "Linen"; the patterns "Plain" and "Other" are
  left out), or "Fabric" / "Stoff" with none of them. ✎ on its page sets or clears the name.
- **Type and material (2026-12-23; before, one list mixed the two):** two fixed lists, both optional.
  **Type** says how the fabric is made: jersey, sweat, ribbing, French terry, velour, fleece | woven, denim, corduroy,
  canvas, jacquard, muslin / double gauze, boiled wool / loden | interfacing, softshell ("Jersey", "Sweat", "Bündchen",
  "French Terry", "Nicki", "Fleece" | "Webware", "Denim", "Cord", "Canvas", "Jacquard", "Musselin", "Walk / Loden" |
  "Einlage (Vlieseline)", "Softshell"). Interfacing is a fabric and not a notion because it is sold by the metre with a width.
  **Material** is the one main material: cotton, linen, viscose, wool, silk, polyester ("Baumwolle", "Leinen", "Viskose",
  "Wolle", "Seide", "Polyester"). The exact mix, and any other material, goes into the composition.
  Each is picked from a menu: an exposed dropdown field in "New fabric" (a long value wraps onto a second line), the same
  menu anchored to the value on the page. The type menu splits its three groups (| above) with dividers, without headings.
  The chosen one has a check; a tap on it clears it (§2). Neither list has "Other": it stays empty.
- **Fabrics from before 2026-12-23** are converted by the schema 10 migration and after every restore (§7, §8.1). Nothing
  is derived from the name or the composition:

  | Stored type before | Type | Material |
  |---|---|---|
  | `WOVEN_COTTON` | `WOVEN` | `COTTON` |
  | `LINEN` | `WOVEN` | `LINEN` |
  | `VISCOSE`, `SILK`, `WOOL` | none | the same name |
  | `OTHER` | none | none |
  | every other | unchanged | none |

  A material that is already set stays. A stored type or material the app doesn't know reads as none.

- **Colour and pattern (2026-12-02)** are fixed choices, not text, so they label and filter the stash (the exact shade
  is in the photo; anything else goes into the notes). Colours, any number (2026-12-23), picked
  from round swatches with their names ("Which colours?" / "Welche Farben?"): white, beige, brown, grey, black, blue, green, yellow, orange, red, pink, purple, multicolour
  ("Weiß", "Beige", "Braun", "Grau", "Schwarz", "Blau", "Grün", "Gelb", "Orange", "Rot", "Rosa", "Lila", "Bunt").
  A tap adds one, a tap on a chosen one removes it; no tap changes another. They are listed in the order tapped. Where a
  swatch or a tile stands for the fabric, it shows equal vertical stripes in that order, or the rainbow if multicolour is
  among them.
  Pattern ("Which pattern?" / "Welches Muster?"): plain, melange, stripes, dots, stars, floral, motif, panel,
  geometric, other ("Uni", "Meliert", "Streifen", "Punkte", "Sterne", "Floral", "Motiv", "Panel", "Geometrisch",
  "Sonstiges"). Both are chosen on the page and can be changed or removed (a tap on the chosen one, §2). Stored by name:
  the colours in `fabric.colour`, in the order tapped and joined by commas ("BLUE,WHITE"; one name before 2026-12-23), the
  pattern in `fabric.print`. Unknown names are skipped.
- **Page:** top bar with the name (✎ renames) and delete (with Undo; the fabric also leaves its projects). Photos
  (§3.5) first. Below them the amount left, large: "1.8 m left", and under it "1 m planned" / "1 m geplant", the sum of its
  Planned projects, only if there is any. **A tap on it or its ✎ (at the right edge, like width and colours) asks
  "How much is left now?" / "Wie viel ist jetzt noch da?" (2026-12-22):** one number, filled in with what is
  left. The same question serves counting and buying more. Empty = not known. Without an amount "+ Amount" leads the
  "Add details" chips and asks the same. Then the filled details read-only, a tap or ✎ edits one: width (cm, whole
  numbers, or whole inches, §9; a detail of its own since 2026-12-22), bought (above), type, material, composition ("95 % cotton, 5 % elastane"), weight (g/m², whole numbers), colours (with their
  swatch), pattern, storage location, notes; empty ones fold into an "Add details" chip row, like the project page (§3.2). Then
  "Used in": the projects linking it, newest activity first, each with its cover thumbnail, status and amount used
  ("Done · 1.2 m", "Abandoned · 1.2 m"), and below them a chip **"+ New project" / "+ Neues Projekt"** (2026-12-24), also on a used-up fabric.
  A fabric without projects shows the heading with only this chip.
- **New project from a fabric (2026-12-24):** the chip opens home's "New project" dialog (§3.1) with an empty name. Save
  creates a Planned project with this fabric linked and opens it (§2: one back returns home). Cancel and back create
  nothing.
  - The amount isn't asked, unlike after a pick in a project (§3.2): the fabric's row there shows "Add amount".
  - Project and link are stored in one transaction. If that fails, the fabric's page stays open with §2's message.
- **Left (2026-12-22):** the amount minus what its projects used. An amount
  counts as **used** while its project is In progress, Done or Abandoned, and as **planned** while it is Planned; links without an
  amount count 0. So setting the status or starting the timer (§3.3) is what uses the fabric, and going back to Planned
  frees it. Left is computed, never stored, so finishing a project opens no dialog (§3.4) and a later sync has nothing
  to merge. Typing what is left stores that number plus what is used, so exactly the typed number shows; the projects
  keep their amounts. A result below 0 shows as 0.
  **Deleting a project** that isn't Planned leaves its fabric used (it was cut; §6); deleting a Planned one
  frees it. × on a project's fabric row gives the amount back.
  A fabric is **used up** once 0 or less is left; up to 0.5 cm more or less than nothing counts as 0, also in the
  hints (2026-12-27), as all of 1.5 m typed as "1.64 yd" (§9) leaves 0.04 cm; planned fabric is not used up. Without an amount it never is.
- **List** (Sewing room → Fabrics): a grid of tiles like the Done gallery (§3.1; two columns on a phone, more on a tablet, §1): the cover (square,
  cropped; without a photo just the fabric's colours, or a fabric icon on a plain background without one), below it the
  label (wrapping onto up to three lines, so the pattern stays readable) and "1.5 m left · Jersey · Cotton" (only
  type and material while no amount is known; both only beside a name, as an unnamed fabric's label already says them; the line stays, also
  empty, so tiles keep one height). Newest first. Used-up
  fabrics come last under a heading "Used up (n)", collapsed on every visit; a tap opens them. While a search
  text or a filter is set they are shown open (2026-12-23), as on home (§3.1). Above the grid, one row
  of filter chips "Fabric type ▾", "Colour ▾", "Pattern ▾" (2026-12-02, like Gmail's search filters): each opens a
  menu of the values in use (colours with their swatch; one finds everything that has it, 2026-12-23); a chosen one shows on the selected chip, and "All" at the top
  of its menu removes it. The
  search icon filters by name, type, material, colours, pattern, composition and storage location, like the other lists (§2).
  While searching, the best hits come first (§2).
  There is no filter chip for the material (2026-12-23): the search finds it, also together with a type ("cotton jersey"). No fabric yet: "No fabrics yet. Add
  the fabrics on your shelf with a photo; each project shows what it used and the stash what is left." / "Noch keine
  Stoffe. Lege die Stoffe aus deinem Regal mit einem Foto an; jedes Projekt zeigt, was es verbraucht hat, und der
  Vorrat, was noch da ist."
- Cover: the pinned photo, otherwise the oldest one (usually the one from the "New fabric" dialog), like a pattern.

### 4.5 Notions

**(2026-12-22)** Buttons, zippers, elastic and the like ("Kurzwaren"): what is in the drawer, how much is left, and which
projects used it. A notion is stored as a fabric with a kind (§7) and works like a fabric (§4.4) wherever nothing else
is said here.

- **Kind** / "Art": a fixed list; the kind sets the unit. The kind menu is grouped by unit and shows a hint under some
  names, so it answers "where does this go?" before anything is chosen:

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

  A zipper is kept by the piece or by the metre, so it is in both groups; there is no unit field. Pieces are whole
  numbers, "8 pcs" / "8 Stk." ("1 pc" / "1 Stk."); metres (or yards, §9: "By the yard" / "Meterware") are entered and shown as for fabric. There are no kinds of the
  user's own: "Other" with a name ("Snaps") covers a missing one.
- **Changing the kind:** a tap on it on the page opens a choice dialog (§2) with chips. While the notion has no amount
  and no project says how much it used, it offers every kind, grouped by unit as in the form, so a wrong pick is easily
  corrected. As soon as either exists, it offers only the kinds of the same unit, so "8 pcs" never becomes 8 cm, here or
  in a project that used it; a removed link or a deleted project counts too as long as it can come back (Undo, §6). The
  kind can't be cleared.
- **Size** / "Größe": one optional line of free text for every kind ("20 cm", "11.5 mm", "No. 80").
- **List** (Sewing room → Notions, its own list below Fabrics; "+" opens "New notion"): the same grid as fabrics (§4.4): newest first, "Used up (n)" collapsed at the end, tiles with cover (or
  colours, or icon), label and "8 pcs left · Buttons" (the kind only beside a name, like a fabric's type, and not the kind Other, 2026-12-23). Filter chips
  "Kind ▾" and "Colour ▾". The search finds name, kind, size, colours and storage location. No notion yet: "No notions yet.
  Add buttons, zippers or elastic with a photo; each project shows what it used and the stash what is left." / "Noch keine
  Kurzwaren. Lege Knöpfe, Reißverschlüsse oder Gummiband mit einem Foto an; jedes Projekt zeigt, was es verbraucht hat,
  und der Vorrat, was noch da ist."
- **New notion** / "Neue Kurzware" (full-screen form, §2): photo tile (§3.5), kind (required, the only thing Save needs; a
  field that opens the grouped menu, like "Fabric type"), size and amount side by side (the amount once a kind is
  chosen, with its unit; a kind of the other unit empties it), colour swatches (any number, §4.4), "Name (optional)" with the label as
  placeholder, then "Add details" with price, storage location and notes. No width, material, composition, weight or pattern; brand,
  colour number or "invisible" go into the name.
- **Several photos at once (2026-12-23)** as for fabrics (§4.4): "… each becomes its own notion." / "… Jedes wird eine eigene
  Kurzware.", "Add 8 notions" / "8 Kurzwaren hinzufügen", "Discard 8 notions?" / "8 Kurzwaren verwerfen?", "8 notions added" /
  "8 Kurzwaren hinzugefügt". On top "Kind for all 8" / "Art für alle 8", which Save needs; the amounts appear once it is
  chosen, and a kind of the other unit empties them.
- **Label** without a name: kind · size · colours ("Zipper · 20 cm · Blue" / "Reißverschluss · 20 cm · Blau"); the kind
  Other is left out, and with nothing else set it reads "Notion" / "Kurzware".
- **Page:** as for a fabric: photos, "8 pcs left" large, "4 pcs planned" under it (a tap or ✎ asks what is left), the filled
  details (bought, kind, size, colours, storage location, notes), "Add details" for the empty ones, "Used in" with
  "Done · 4 pcs". No "New project" chip (2026-12-24), so without projects no "Used in" either.
- **Price:** the fabric's "Bought" form and rules (§4.4); the expense it creates has the category Notions.
- **Amounts** exactly like fabric: optional, planned or used by the project's status, the same question for what is
  left, used up at 0 or less. For thread, "used" stays empty unless a whole spool is gone (an empty one counts 0),
  so its "Used" dialog (§3.2) says "Leave empty until a spool is used up" / "Leer lassen, bis eine Spule aufgebraucht ist"
  while the field is empty; once a value is typed, the usual hint ("Leaves 3 pcs") takes its place. For the same
  reason picking a thread for a project doesn't open the dialog by itself, as other picks do (§3.2).

## 5. Machines and machine settings

### 5.1 Machines

Name, type (sewing machine, overlocker, coverstitch, embroidery, other; chosen with chips in the "New machine" dialog
next to the name, none preselected, required; shown read-only after: a machine never
changes kind), notes ("New machine" offers them under "Add details", §2; on the page ✎ in the top bar renames and
the notes open the long-text editor, 2026-12-03), and the
list of its settings with "+ New setting" (opens the "New setting" dialog for this machine, §5.2; the machine page
stays open). Deleting a machine deletes its settings and their project links (with Undo).

### 5.2 Machine settings ("setups")

- A reusable, named setting of one machine, linked to any number of projects. Editing it changes it everywhere (no
  per-project copies).
- Fields come from the machine type (keys in `MachineTemplates`, stored in `setup_value.key`):
  - sewing machine: stitch, stitch length, stitch width, needle tension, foot, presser foot pressure, needle, upper thread,
    bobbin thread
  - overlocker: threads, tension left/right needle, tension upper/lower looper, differential feed, stitch length,
    cutting width, presser foot pressure, needle, thread left/right needle, thread upper/lower looper
  - coverstitch: needle, needle tension, looper tension, looper tension lever, differential feed, stitch length,
    presser foot pressure, needle thread, looper thread
    (the lever since 2026-11-29: "Looper tension lever" / "Greiferspannungshebel", free text like all values, for
    two-position levers such as Janome CoverPro's SOFT/TIGHT or FINE/STD.)
  Presser foot pressure since 2026-11-30: "Presser foot pressure" / "Nähfußdruck" (key `presser_foot_pressure`).
  - embroidery: hoop, needle, upper thread, bobbin thread, stabilizer
  - other: none (notes only)
  Needle and thread fields since 2026-12-15 (a tester: tension values are useless without the thread's make and
  product). "Needle" is new for overlocker and coverstitch; one Needle field per setting is enough, since all needles
  of a machine are the same kind. One thread field per thread position, like the tensions: "Upper thread" /
  "Oberfaden" (`upper_thread`), "Bobbin thread" / "Unterfaden" (`bobbin_thread`), "Thread left/right needle" /
  "Faden linke/rechte Nadel" (`thread_left_needle`, `thread_right_needle`), "Thread upper/lower looper" / "Faden
  oberer/unterer Greifer" (`thread_upper_looper`, `thread_lower_looper`), "Needle thread" / "Nadelfaden"
  (`needle_thread`, all coverstitch needles), "Looper thread" / "Greiferfaden" (`looper_thread`). Free text for make,
  system, size and product ("Schmetz 130/705 H-S 80", "Gütermann Mara 120").
  The coverstitch's "Needles used" is renamed "Needle" (key `needles_used` kept): the needle tension already shows
  which needles are in ("4/-/4" for the two outer ones).
  Values are free text; a blank value is removed. Values of fields the current type doesn't list are kept, not shown.
- The setting page shows its machine as "Name · Type" (tap opens the machine). The type belongs to the machine and is
  changed only on the machine page.
- Plus notes and "Used in".
- **"New setting" dialog (2026-11-29):** name, machine and the values in one dialog.
  - Name (required). From a project's picker ("+ Machine setting" → type a name → "New setting “…”") it is filled in;
    from the machine page it is empty and focused.
  - Machine (required), "Which machine?": chips of all machines plus "+ New machine"; preselected only when there is
    exactly one machine, none otherwise. From the machine page the machine is fixed and shown as a line
    ("Machine: CoverPro · Coverstitch") instead of chips.
  - "+ New machine" opens the "New machine" dialog (§5.1, name empty) in place of this one; its Save returns with the
    new machine as a selected chip, ✕ returns unchanged. The machine is created only when the setting is saved,
    so cancelling the setting leaves no machine behind.
  - Below, the fields of the chosen machine's type, two per row (none for type "other").
    Switching the machine keeps what was typed per field (fields both types have keep their value; the others come
    back when switching back); Save stores only the shown, non-blank values.
  - Notes under "Add details" (§2, 2026-12-02); a machine created here gets its notes on its own page.
  - Save needs the name and a machine; values are optional. ✕ and back discard everything.
  - After Save the dialog closes and you stay where you were: on a project the setting is linked; on the machine page
    it appears in its list. Later changes are made on its page (§2, 2026-12-03): ✎ in the top bar renames,
    a tap on the values opens the "Values" form (the machine's fields only), the notes open the long-text editor.

## 6. Delete and undo

- Delete = soft delete with cascade; a record's page asks first (§2); the snackbar offers Undo, which restores
  exactly the rows of that deletion.
  The Undo snackbar shows for 6 s (longer with an accessibility timeout, at most 50 s, before the purge); a new one
  replaces the one on screen instead of queueing behind it. It stands above Android's navigation buttons and above "+" on
  the project list and the Sewing room's lists (2026-12-23), and above the keyboard while that is open (2026-12-27). It also appears if the phone is turned
  or the page left while the deletion is being stored (2026-12-24). Other messages wait until it is gone, and one already on
  screen or waiting is not repeated, so failed saves (§2) never hide it (2026-12-24). "Photo added" (§3.5) is left out while it shows (2026-12-24). If the deletion fails there is no Undo, only the message (§2).
  The Undo after adding several fabrics or notions at once (§4.4) deletes all of them the same way.
  A deletion never contains a running timer (§3.3), so Undo needs no further checks.
- **Purge (2026-11-25):** 60 s after a deletion (and on every start) rows deleted longer ago are removed for good,
  children first, together with any row that still refers to them through the cascade. Each removed row is recorded
  in `deletion_log` (table, row ID, deletion time; never pruned). A deleted person's projects stay and lose the
  person. Re-adding a removed link or value within the window revives its row.
- **A deleted project's fabric (2026-12-22):** a link deleted together with its project, so with the same `deletedAt`,
  still counts as used if the project isn't Planned (§4.4). When the purge removes such links, it subtracts their amounts
  from `fabric.amountCm` in the same transaction, so what is left doesn't change. Undo needs nothing extra.
- Cascade: person → measurements → their values; project → pattern links, tags, setting links, time entries, photos;
  pattern → its project links and photos; fabric → its project links and photos;
  machine → settings; setting → values and project links.

## 7. Data model (Room)

Every table: `id` (UUID text), `createdAt`, `updatedAt`, `deletedAt`. Unique indexes span deleted rows (revival).
Exception: `deletion_log` (rowId, tableName, deletedAt), see §6.

- `person` (name, notes)
- `measurement` (personId, measuredOn) and `measurement_value` (measurementId, key, valueCm; unique pair)
- `pattern` (name, designer, notes, coverPhotoId? — schema 2, 2026-11-26; garmentType? — schema 3; url — schema 9)
- `project` (name, status, personId?, size, fabric (unused since 2026-12-02, §3.2), notes, startedOn?, finishedOn?, rating? and learned (both unused since
  2026-11-25, §3.4), coverPhotoId?, lastActivityAt)
- `project_pattern` (projectId, patternId, sortOrder, size, adjustments — schema 6; unique pair)
- `project_tag` (projectId, name, sortOrder; unique pair — schema 3)
- `time_entry` (projectId, startedAt, endedAt? — null = running)
- `photo` (ownerType PROJECT|PATTERN|FABRIC — FABRIC since schema 7, ownerId, sortOrder, caption — schema 6)
- `machine` (name, type, notes)
- `setup` (machineId, title, notes)
- `setup_value` (setupId, key, value; unique pair)
- `project_setup` (projectId, setupId, sortOrder; unique pair)
- `purchase` (name, category, priceCents, boughtOn — schema 4; notes — schema 5; shop — schema 8)
- `fabric` (name, type?, material? — schema 10, composition, weightGsm?, widthCm?, amountCm?, colour, print, location, notes, coverPhotoId?,
  purchaseId? — the fabric's expense, §4.4; schema 7; notionKind? — null = a fabric, else a notion of that kind, §4.5,
  and size, empty for fabrics — schema 10). `amountCm` is what there was before the live projects took theirs (left + used, §4.4), no
  longer the total bought. Amounts are stored in centimetres, with decimals since schema 11 (2026-12-27; before, whole centimetres, which can't
  hold 1/8 yd), whatever the units (§9); for a notion counted by the piece, `amountCm` and `project_fabric.usedCm` hold whole pieces. What is left
  is rounded to 0.01 cm in one place, and up to 0.5 cm around nothing is 0 (`Lengths.left`, §4.4), so "used up", the hints and the totals agree.
- `project_fabric` (projectId, fabricId, sortOrder, usedCm? — decimals since schema 11; unique pair — schema 7)

The database file is `sewfar2.db` and never renamed (`sewfar.db` was the incompatible first prototype's).
Enums are stored by name; never rename an entry. An entry may be removed only if the migration and every restore replace
its stored name in the same transaction (2026-12-23: the six fabric types in §4.4). A new entry raises the backup format (§8.1), so an
older app rejects a backup that holds it instead of crashing on the unknown name (2026-12-02). Schema version 1 is frozen since v0.1
(`SchemaFreezeTest`); every change needs a new version, a migration and a migration test (`MigrationTest`).

**A damaged database (2026-12-24):** when SQLite reports the file as damaged, nothing is deleted. The database and the files beside it
(`-wal`, `-shm`, `-journal`) are renamed to `sewfar2.db.damaged-<time>…`, and the app goes on with a new, empty `sewfar2.db`. A second
damage gets its own name and overwrites nothing. While any such file exists:

- Photo files without a row stay (§3.5, §6), also those of an unfinished photo swap (§8.2).
- While the app is still empty, each start says "The database was damaged. Please restore your last backup." / "Die Datenbank war
  beschädigt. Bitte die letzte Sicherung wiederherstellen." Once anything is entered, the user has gone on and the message stops.
- While the app is still empty, the automatic backup makes none, so the last one is never an empty one, and Settings gives the reason
  "the database was damaged" / "die Datenbank war beschädigt". After that it runs as usual, but never deletes backups from before the damage.

A restore that worked, also "Undo last restore", ends this: the damaged files go, and with the replaced data the old photos. Without a
restore they stay for good.

## 8. Backup

### 8.1 Format

A zip with `backup.json` (`{ "format": 13, "appVersion", "exportedAt", "tables": { "<table>": [rows] }, "settings": {…} }`, read in
one transaction) and `photos/<photoId>.jpg` for every live photo. Tables hold live rows only (rows inside the Undo
window are left out, references to them cleared) plus `deletion_log`; importing an older backup drops its deleted
rows the same way. A backup made within the Undo window leaves out a deleted project's links, so it subtracts their
amounts from `fabric.amountCm` in the same way as the purge (§6, 2026-12-22).

**Settings (2026-11-28, format 6):** `settings` holds every choice of §9 and the collapsed home sections (§3.1):
`dynamicColor`, `currency` (null while it is "the phone's"), `trackTime`, `finePhotos`, `collapsedSections`
(status names). Not included: the automatic backup's folder and its last run or error, because Android's permission
for that folder belongs to the phone. Restoring a backup takes its settings, so a new phone looks like the old one;
a missing or unreadable value keeps the phone's current one, and a backup without `settings` (formats 1–5, or a phone whose
settings could not be read) leaves all settings as they are, except the units (format 13, below). A restore interrupted after the data was replaced may
keep the previous settings. Format 1 is frozen since v0.1, format 2 adds `pattern.coverPhotoId`
(a format 1 backup restores without pinned pattern covers), format 3 `pattern.garmentType` and `project_tag` (older
backups restore without types and tags), format 4 `purchase` (older backups restore without purchases), format 5 `purchase.notes` (older
backups restore purchases without notes), format 6 `settings` (older backups keep the current settings), format 7 `photo.caption`, `project_pattern.size` and
`.adjustments` (older backups restore with empty captions and adjustments and each project's size on its pattern links, like the migration), format 8 `fabric`, `project_fabric` and fabric photos (older backups restore without fabrics), format 9 `purchase.shop`
(older backups restore expenses without where bought), format 10 `pattern.url` (older backups restore patterns without a link), format 11 the fabric types silk and
boiled wool / loden (only so an older app rejects the backup instead of crashing on them), format 12 `fabric.notionKind`, `fabric.size`,
`fabric.material` and the fabric types interfacing and woven (older backups restore their fabrics as fabrics; an older app rejects the backup, as it would show notions as
fabrics and pieces as centimetres), format 13 the project status Abandoned (2026-12-26; older backups restore with that
home section collapsed; an older app rejects the backup instead of crashing on it), decimals in `fabric.amountCm` and `project_fabric.usedCm`
(older backups hold whole numbers, which stay the same) and the setting `units` (null = by the phone's region; 2026-12-27; older backups come
from an app that was metric only, so they set metric, unless units were already chosen on this phone); `fabric.colour` may hold several names (§4.4; one in older backups). After every restore, whatever its format, the old fabric types are converted (§4.4) in
the same transaction; it changes nothing in a backup that has none;
every app version reads every older format; each format has a fixture in
`src/test/resources/backup/format<n>.zip`. Backups of the discarded first prototype (also "format 1", but other tables)
are rejected with their own message.

### 8.2 Export, import, automatic backup

- **Export:** save via the system dialog (`thimbly-backup-YYYY-MM-DD-HHmmss.zip`) or share. The copy made for sharing is
  deleted after a day, on the next start or share (2026-12-24).
- **Import replaces all data:** reject newer formats; only flat `photos/<id>.jpg` entries are
  extracted, other entries are ignored (no zip slip); validate one `backup.json`; confirm with counts;
  write a safety export (restorable via "Undo last restore"); extract photos to `photos.new`; replace all tables in
  one transaction once the safety export, the extracted photos and the marker are forced to storage; swap the photo folders, guarded by a marker file so an interrupted swap is completed or rolled back
  on the next start, or before the next export or restore, which stops with an error if that fails (2026-12-22): every photo in the database gets its file, photos added meanwhile stay. A restore that fails before the tables are replaced (e.g. storage full) deletes its half-written files; the previous safety export is replaced only once the tables are, so "Undo last restore" still works after any failed restore; if the app is killed in between, the next start keeps the one that belongs to the data (2026-12-23). The previous safety export and the old photos go only once the replaced tables are forced to storage; if that isn't possible yet, the restore still counts and the rest is done later; while that swap is unfinished, the purge (§6) leaves the photo files alone (2026-12-23). The app's copy of the picked
  file goes when copying fails, the file is rejected, the user cancels or the restore ends; what a killed restore left (that copy, a
  half-written safety export, `photos.new` without a marker) goes on the next start, never while a backup job runs (2026-12-22). If saving, sharing or restoring a
  backup fails because the storage is full, the message says so (2026-12-22); the automatic backup says so in Settings. A backup counts as
  saved only once its file is forced to storage, as Android may notice a full storage only then (2026-12-23). A failed save deletes its
  cut-off file only if the save certainly created it (it was empty and last changed after the tap on "Save backup"), never a replaced one (2026-12-23). If Android
  closed the app during "Save backup", the next start says once "The last backup was not finished. Please save it again." /
  "Die letzte Sicherung wurde nicht fertig. Bitte noch einmal sichern."; the phone notes it like an automatic backup (below), and the note
  is not in the backup (2026-12-24). Photo rows without a file are accepted. After the tables, the backup's settings are applied
  (§8.1); the safety export holds the previous settings, so "Undo last restore" brings them back too.
  While a restore runs, a dialog over the whole app ("Restoring backup…", "This may take a minute. Keep Thimbly open.",
  a spinner, no buttons, back does nothing) blocks all editing, since changes made meanwhile would be lost, also from
  the safety export (2026-12-02).
- **Automatic backup:** optional, weekly, into a folder the user picks once (`thimbly-auto-*.zip`, newest 5 kept,
  nothing else touched; an old one that can't be deleted is no error, the next run tries again, 2026-12-22). One that Android
  cut off by killing the app never counts as one of the 5, and the next run deletes it once the new backup is complete: the phone notes a backup's name before writing
  it and clears it once the backup is complete; a note that can't be written doesn't stop the backup (2026-12-23). While it is off, Settings suggests a Google Drive folder or one that a sync app copies to the cloud or a
  computer, so the backups survive losing the phone (2026-12-15). Errors (e.g. folder gone) are shown in Settings with "Choose folder again", which also makes a backup at once, as the new folder has none (2026-12-24). If "Back up now" can't even store its job
  (storage full), a message says so, with the words of the other backup jobs (2026-12-23).
- **One backup job at a time (2026-11-29):** export, share, restore and the automatic backup never run at once (they
  share temp files and the photo folders). Settings shows a progress bar and disables its buttons while one runs, also
  after leaving and reopening Settings; the job finishes after leaving the screen and its result appears as a message.
  A manual job started meanwhile waits for the running one; an automatic backup that meets one tries again shortly.
- **Reminder (2026-11-28):** while the automatic backup is off and there are at least 3 projects, the home list
  starts with a card "Back up automatically? Your projects and photos are only on this phone.", below it the
  folder tip of the automatic backup (2026-12-15), with three buttons:
  "Don't ask again", "Not now" (hides it for 30 days) and "Set up", which opens the folder picker directly; once a
  folder is chosen the backup is on, the card goes and a message says "Automatic backup on (weekly)". Not shown while
  searching. The reminder's state stays on the phone (not in the backup), so a restored phone, whose automatic backup
  is off, asks again.

## 9. Settings

Appearance (dynamic colour), Lengths ("Units", below), Expenses ("Currency", §4.3: a list of common currencies plus the phone's), Time ("Time tracking", §3.3), Photos ("Fine photos": new photos at up to 4096 px, §3.5), Backup (§8.2, plus the note that switching phones needs a manual backup; the backup includes these settings, except the
automatic backup's folder, §8.1), About
(version, licence). A damaged settings file is replaced by the default settings (2026-12-22); projects and photos are not affected.

**Units (2026-12-27):** "Units" / "Einheiten" offers "Metric (m, cm)" / "Metrisch (m, cm)" and "Inches and yards" / "Inch und Yard".
- **Not chosen,** the phone's region decides, like the currency (§4.3): inches and yards in the USA and Liberia, else metric. An app
  that already has data when it updates from before this setting is set to metric once, so an update never changes what
  is shown; restoring a backup from before this setting does the same on a phone where nothing was chosen (§8.1). Nothing asks at the first start.
- **Everything stays stored in centimetres** (§7) and switching changes no stored value. Metric looks as before.
- **Amounts** of fabrics and of notions by the metre are in yards: a fraction if the amount is an exact eighth, i.e. the same to
  two decimals ("1 5/8 yd left"), else with two decimals ("1.64 yd left" for 1.5 m), so nothing looks more or less than it is.
- **Widths** are whole inches ("59 in"); every whole inch comes back exactly.
- **Body measurements** are shown to the nearest 1/8 in ("29 3/8 in"), from 1 to 118 in.
- **Tools** calculate in inches (§11). Pieces, weight (g/m²) and free text such as a notion's size stay as they are.
- **Typing:** "1 5/8", "5/8", "1.625" or "1,625" (up to three decimals), also "1⅝", which keyboards offer on a held digit; not "1-5/8" and not "15/8",
  which may be a forgotten space. Chips give the fractions (§2). What is typed is stored to 0.01 cm.
- The units are "in" and "yd", in German "Inch" and "Yard". The PDF (§3.6) uses the app's units.

## 10. Quality

- Every string exists in both languages (`StringsCompletenessTest`).
- Accessibility (2026-11-25, `AccessibilityTest`): text follows the system font size; at 200 % the "New project"
  button keeps its whole label; a link chip's × is a
  48 dp target; the "Add photo" tile's label grows up to 130 % so "Foto hinzufügen" never breaks mid-word; every icon button has a label for TalkBack.

## 11. Tools

**Tools** ("Werkzeuge", 2026-11-30): standalone helpers that store nothing, opened from the home top bar (Material's
"handyman" icon, a screwdriver and a hammer crossed; a long press shows its name). A list with one row per tool (2026-12-24;
before, all tools were cards on one screen): its name and one line on what it works out. A tap opens the tool on its own
page, titled with its name; back returns to the list. Later tools get a row.
The keyboard's Next goes to the tool's next field, past chips and buttons; Done on the last one closes the keyboard.
**In inches (§9, 2026-12-27)** the fields, results and calculations below are in inches, with fraction chips (§2): the tools calculate in what was
typed, never by way of cm, and round once, to 1/16 in (metric: 0.1 cm). The limits are the metric ones to the nearest inch: 300 cm = 118 in,
200 cm = 79 in, 5 cm = 2 in. The seam allowance starts at 3/8 in.

- **Band calculator** · "Length of a neckband" / **Bündchenrechner** · "Länge des Halsbündchens"
- **Circle skirt** · "Radius for waist and hem" / **Tellerrock** · "Radius für Taille und Saum"
- **Button spacing** · "Gap between buttons" / **Knopfabstand** · "Gleicher Abstand von Knopf zu Knopf"

### 11.1 Band calculator ("Bündchenrechner")

How long to cut a neckband, which is sewn on stretched and so is shorter than the neckline.

- **Neckline circumference** ("Umfang Halsausschnitt"), in cm, empty at the start; below it the hint "Measured
  along the seam line of the garment, not around the neck" / "An der Nahtlinie des Kleidungsstücks gemessen, nicht
  am Hals".
- **Band length** ("Bündchenlänge"), in % of the neckline, 75 at the start, any value from 50 to 100. An ⓘ button
  right of the field opens a short info: "Rib knit 70–75 %, jersey 80–85 %. Stretchier fabric: lower value." /
  "Bündchenware 70–75 %, Jersey 80–85 %. Je dehnbarer, desto weniger."
- **Seam allowance** ("Nahtzugabe"), in cm, 1 at the start; added at both ends, where the band is sewn into a ring.
- Result, updated while typing: "Cut length: 33.5 cm" / "Zuschnittlänge: 33,5 cm", with the calculation below
  ("42 cm × 75 % + 2 × 1 cm"). Length = neckline × percentage + 2 × seam allowance, rounded to 0.1 cm.
- Numbers take a comma or a dot. While the neckline is empty or a value is not a number in range (neckline
  1–300 cm, seam allowance 0–5 cm, percentage 50–100), the result reads "–" and the wrong field is marked.
- Nothing is remembered: every opening starts with the defaults above, also after going back to the list.

### 11.2 Circle skirt ("Tellerrock", 2026-12-24)

The two radii to draw the circles of a circle skirt with. Works like the band calculator (updated while typing, comma
or dot, "–" and a marked field for a wrong value, nothing remembered).

- **Waist** ("Taillenumfang"), in cm, 1–300, empty at the start; below it the hint "Elastic waist:
  enter the hip measurement, as the skirt has to fit over the hips." / "Bei Gummibund den Hüftumfang eingeben, denn der
  Rock muss über die Hüfte passen."
- **Full circle** / **Half circle** ("Ganzer Teller" / "Halber Teller"): two chips, full at the start.
- **Skirt length** ("Rocklänge"), in cm, 1–200, empty at the start.
- Results, each with its calculation below: "Waist radius: 9.5 cm" ("60 cm ÷ (2 × π)", half circle "60 cm ÷ π") and
  "Hem radius: 49.5 cm" ("9.5 cm + 40 cm"); German "Radius Taille" and "Radius Saum", with ":" for "÷". Waist radius =
  waist / 2π, for a half circle waist / π; hem radius = waist radius + length; both rounded to 0.1 cm. The waist radius
  shows as soon as the waist is entered.
- Below the results a small **drawing** of what lies on the table, in fixed proportions and without numbers: a pale
  square, the folded fabric, and in it the quarter ring to cut, the same shape for both choices. A dot marks the top left
  corner, the middle of both arcs. The top edge is always a fold; the left edge is a fold for the full circle and open for
  the half circle. A fold is a thick line, an open edge the thin outline; outside the square stands "Fold" / "Stoffbruch"
  above the top edge and "Fold" / "Stoffbruch" or "Open" / "offen" along the left one, reading upwards as on paper
  patterns. Two lines run from the dot: the waist radius (solid) to the inner arc, the hem radius (dashed, another colour)
  to the outer arc. Each result has a short piece of its line in front of it. TalkBack reads a description of the
  drawing, which also says where the dot is.
- Below the drawing what to do, for the chosen circle: "Fold the fabric twice and draw both arcs from the dot." / "Den
  Stoff zweimal falten und beide Bögen vom Punkt aus zeichnen."; half circle "Fold the fabric once and draw both arcs from
  the dot. The open edges become the seam." / "Den Stoff einmal falten und beide Bögen vom Punkt aus zeichnen. Die offenen
  Kanten werden zur Naht." Then "Seam allowance and hem are not included." / "Nahtzugabe und Saum sind nicht enthalten."

### 11.3 Button spacing ("Knopfabstand", 2026-12-24)

How far apart to place the buttons of a placket. Works like the band calculator.

- **First to last button** ("Erster bis letzter Knopf"), in cm, 1–300, empty at the start; below it the hint
  "Measured between the middles of the two outer buttons" / "Zwischen den Mitten der beiden äußeren Knöpfe gemessen".
- **Number of buttons** ("Anzahl Knöpfe"), a whole number from 2 to 100, empty at the start.
- Result: "Middle to middle: 10 cm" / "Mitte zu Mitte: 10 cm", with the calculation below ("40 cm ÷ (5 − 1)",
  German with ":"). Gap = distance / (number − 1), rounded to 0.1 cm.
