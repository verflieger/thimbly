# Thimbly known bugs

Open bugs, awkward steps and code that needs upkeep, each checked against the code (last on 2026-12-22). New features
and ideas go to [ROADMAP.md](ROADMAP.md) instead. The commit that fixes an entry removes it.

Most important first within each group. Size: S = a few lines, M = several places or a SPEC change, L = a feature of
its own. **Decision** marks behaviour that follows [SPEC.md](SPEC.md) today: not a bug, but worth deciding again;
changing it starts with the SPEC text.

## Wrong results or data

- **A failed restore spoils "Undo last restore".** Restore the wrong backup, then try another one that fails while its
  photos are unpacked (storage full): the copy with the data from before the first restore is already replaced.
  `BackupRepository.kt`, `importData`. Fix: replace the old safety export only after the photos are unpacked (needs
  more storage meanwhile). A backup that is only rejected while the tables are replaced would still replace it. S,
  reproduced.
- **Saving unchanged measurements can store a wrong new set.** Enter 74.25 cm; the form later shows 74.2. Tap Save on
  another day without a change: 74.2 is stored as measured that day, though SPEC 4.2 says unchanged values store
  nothing. `MeasurementsView.kt`, `formatCm`; `LibraryDetails.kt`, `PersonScreen`. Fix: fill the form with the exact
  value, round only what the page shows. S, reproduced.
- **A second purchase overwrites the first.** 2 m for €24 in March, 1 m more for €12 in June: a fabric has one price
  and date, so the year's expenses lose €24 unless the second one is logged by hand. `FabricRepository.kt`,
  `setBought`. Fix: offer "Bought more", which adds a second expense. M, reproduced. **Decision** (SPEC 4.4). See
  "Buying history" in ROADMAP.md.
- **Planned fabric counts as used.** Plan a dress with all 2 m of a jersey: the uncut fabric moves to "Used up" and
  the project says "2 m used". More frequent since a pick asks for the amount, also on a Planned project. `Daos.kt`,
  `UsedTotalCm`. Fix: count amounts of Planned projects separately, as "planned". M, reproduced. **Decision** (SPEC
  4.4). See "Planned, then used" in ROADMAP.md.
- **Deleting a finished project gives its fabric back.** 3 m bought, 1.2 m sewn into a Done project: delete the
  project and the stash says 3 m left. `Daos.kt`, `UsedTotalCm`. Fix: say so in the delete question; keeping the
  amount used would be M. S, reproduced. **Decision** (SPEC 4.4). See "Bigger redesigns" in ROADMAP.md.
- **"Measured on" covers values not measured then.** Change only the waist today, and last year's height also reads
  "Measured on" today. `PersonRepository.kt`, `saveMeasurements`. Fix: a date for each value. M, reproduced.
  **Decision** (SPEC 4.2). See "A date for each value" in ROADMAP.md.
- **Exporting over an older, larger backup may leave its end in the file.** Some zip programs then refuse it.
  `BackupSection.kt`, `exportLauncher`. Fix: open the file with mode `"wt"`; check once that Google Drive accepts it.
  S, found by reading.
- **The question about a forgotten timer can get lost.** Stop a long timer in the app and Android ends Thimbly before
  the question is stored: it is never asked, against SPEC 3.3. The gap is very short. `ProjectRepository.kt`,
  `longStops`; `SewFarRoot.kt`, `ShellViewModel`. Fix: store it right at the stop, as the notification's Stop does,
  and drop the channel and the `ask` option. S, found by reading.
- **A good automatic backup can be reported as failed.** The new file is complete, but the folder refuses to delete an
  old one: Settings shows an error. `AutoBackup.kt`, `run`. Fix: ignore a failed `prune`; the next run tries again. S,
  reproduced.
- **Search matches across fields.** "box 1" finds a fabric in "Box 3" made of "100 % cotton", because the 1 is found
  in 100. `SearchText.kt`, `matches`. Fix: a word of digits only matches a whole number. S, reproduced.
- **A setting changed just before leaving Settings may not be saved.** The switches and the currency are written in
  the screen's scope, which ends with it. `SettingsScreen.kt`, `SettingsScreen`. Fix: write in `container.appScope`.
  S, found by reading.
- **A failed share leaves its unfinished file in the cache.** Share a backup while the storage is nearly full: the
  partial zip stays until something is shared at least a day later. `ShareFile.kt`, `shareFile`. Fix: delete the file
  when writing fails. S, reproduced.

## Dead ends

- **A typo in older measurements stays for good.** Height 12 instead of 122, noticed the next day: the correction
  becomes a new set, and projects finished on the first day keep 12. `PersonRepository.kt`, `saveMeasurements`. Fix:
  let older sets be opened and corrected. M, reproduced. **Decision** (SPEC 4.2). See "Measurements to look back on"
  in ROADMAP.md.
- **A measuring can't be dated.** A dress finished last week, measurements entered today: the project shows none and
  doesn't say why. `PersonRepository.kt`, `saveMeasurements`. Fix: a date field in the measuring form, today by
  default. M, reproduced. **Decision** (SPEC 4.2). See "Measurements to look back on" in ROADMAP.md.
- **A stash search can look empty.** If only used-up fabrics match, the page shows just a collapsed "Used up (1)";
  home opens its collapsed sections while searching. `Fabrics.kt`, `FabricGrid`. Fix: show them open while the search
  is not empty. S, reproduced.
- **A shop without a price can't be saved.** In "Bought", type only the shop: Save is grey and back does nothing,
  without a reason; only ✕ leaves, and it discards. `Fabrics.kt`, `BoughtDialog`. Fix: a hint under the price ("Needed
  to save"). S, reproduced. **Decision** (SPEC 2, 4.4).
- **Saved numbers can't be edited on phones with Arabic digits.** The form fills in "١٫٥" for 1.5 m and doesn't accept
  it, so Save stays grey until it is typed again. Prices and measurements are filled in the same way. `Formatting.kt`,
  `metresInput`; `Money.kt`, `toInput`; `MeasurementsView.kt`, `formatCm`. Fix: fill forms with plain digits and a dot
  or comma. S, reproduced for lengths, the rest found by reading.

## Wording and small steps

- **The store text promises more than the app shows.** "With their measurements over time", but older sets can't be
  opened. `full_description.txt` (English and German), `README.md`. Fix: "with their measurements". S, found by
  reading. See "Measurements to look back on" in ROADMAP.md.
- **"Amount" doesn't say that it means bought in total.** 12 buttons, 4 used, 10 counted in the box: typing 10 shows
  "6 pcs left". `Fabrics.kt`, `AmountDialog`; string `fabric_amount`. Fix: a hint below the field ("In total,
  including what projects used"). S, found by reading. **Decision** (SPEC 4.4). See "I counted 10" in ROADMAP.md.
- **The project's stash picker hides useful facts.** Used-up fabrics are mixed in with the others, and one without a
  photo shows the same icon instead of its colour. `ProjectSections.kt`, `FabricSection`. Fix: list used-up ones last
  and show the colour as in the grid. S, found by reading.
- **Thread asks for an amount it then wants left empty.** The row says "Add amount", its dialog "Leave empty until a
  spool is used up". `ProjectSections.kt`, `FabricSection`. Fix: another text on the row for thread. S, reproduced.
  **Decision** (SPEC 3.2, 4.5). See "How full is the spool?" in ROADMAP.md.
- **Interfacing is hard to find.** Someone looking for it under Notions finds nothing and no pointer; it is a fabric
  type. `Fabrics.kt`, `NotionKindItems`. Fix: a line in the kind menu that points to Fabrics. S, found by reading.
  **Decision** (SPEC 4.4). See "Bigger redesigns" in ROADMAP.md.
- **"Snaps · Other".** Beside a name the kind Other adds nothing; the label without a name already leaves it out. The
  same goes for the fabric type Other. `Fabrics.kt`, `linkedFabricTitle` and `tileLine`. Fix: leave it out there too.
  S, reproduced. **Decision** (SPEC 3.2, 4.4, 4.5).
- **A full storage may show only the general error.** Forcing a file to storage reports a full storage in another way
  than writing does, so a backup or restore that fails there may not say why. `BackupRepository.kt`, `isStorageFull`;
  `FileSync.kt`, `syncToStorage`. Fix: check it on a full phone first, then recognise that error too. S, found by
  reading.
- **A zoomed photo can be dragged off the screen.** `PhotoViewerScreen.kt`, `ZoomablePhoto`. Fix: limit the offset to
  the photo's edges. S, found by reading.
- **A portrait cover looks slightly soft.** The size asked for means the photo's long side, but the project page
  passes the frame's height, so a portrait photo is stretched by about a third. `ProjectDetailScreen.kt`,
  `ProjectDetailScreen`. Fix: ask for 4/3 of the frame's width. S, found by reading.

## Code upkeep

- **Every deletion must remember to count as project activity.** Each remove function calls `touch` itself; merging
  labels once forgot it. `ProjectRepository.kt`, `PhotoRepository.kt`. Fix: `SoftDeleter.delete` touches the project
  when the deleted row is one of its children. S, found by reading.
- **A fabric's words are put together in several places.** The search words are listed in the stash, the picker and
  home, "1.8 m left" in four places, so a new searchable field is easily forgotten in one. `Fabrics.kt`,
  `ProjectSections.kt`, `ProjectListViewModel.kt`. Fix: plain functions beside `fabricLabel`; home keeps its shorter
  list (SPEC 3.1). S, found by reading.
- **The project page still holds most sections' dialogs.** Only fabrics and notions own theirs; pattern, person,
  setting and label dialogs share one long `when`. `ProjectDetailScreen.kt`, `Picking`. Fix: move the pattern dialogs
  into their own section first, when that code is next changed. M, found by reading.
- **Two libraries for previews are unused.** Nothing uses `@Preview`. `app/build.gradle.kts`,
  `gradle/libs.versions.toml` (`compose-ui-tooling`, `compose-ui-tooling-preview`). Fix: delete both, keep
  `ui-test-manifest`. S, found by reading.
- **Small repeats.** A machine's number of settings travels as text and is turned back into a number; pattern and
  fabric covers have two thin wrappers; "New pattern" and "New fabric" repeat the rules for a chosen photo.
  `LibraryScreen.kt`, `PhotoRepository.kt`, `LibraryDetails.kt`, `Fabrics.kt`. Fix: one of each, when that code is
  next changed. S, found by reading.
