# Thimbly known bugs

Open bugs, awkward steps and code that needs upkeep, each checked against the code (last on 2026-12-22). New features
and ideas go to [ROADMAP.md](ROADMAP.md) instead. The commit that fixes an entry removes it.

Most important first within each group. Size: S = a few lines, M = several places or a SPEC change, L = a feature of
its own. **Decision** marks behaviour that follows [SPEC.md](SPEC.md) today: not a bug, but worth deciding again;
changing it starts with the SPEC text.

## Wrong results or data

- **"Measured on" covers values not measured then.** Change only the waist with "Measure again", and last year's height
  also reads "Measured on" today. `LibraryDetails.kt`, `PersonScreen`. Fix: a date for each value. M, reproduced.
  **Decision** (SPEC 4.2). See "A date for each value" in ROADMAP.md.
- **Saving a backup over an existing file on Google Drive is unchecked.** The file is now opened in a mode that also
  empties it (`"wt"`), which a storage app could refuse; the export would then fail with a message. `BackupSection.kt`,
  `exportLauncher`. To do: replace a backup on Google Drive once. S, not checked.
- **A "Save backup" that fails leaves its cut-off file behind.** On a full storage the message is right, but the broken
  zip stays in the picked folder and takes the last free space; the automatic backup and sharing delete theirs.
  `BackupSection.kt`, `exportLauncher`. Deleting is only safe for a new file, not for one being replaced. S, reproduced.

## Wording and small steps

- **In German, "Wolle" also finds cotton.** The search matches parts of words, and "Baumwolle" contains "Wolle", so every
  cotton fabric shows up too. `SearchText.kt`, `matches`. Whole-word matching was tried and dropped: it breaks finding
  things while typing. S, reproduced. **Decision**.

## Code upkeep

- **"1.8 m left" is put together in four places.** `Fabrics.kt`, `ProjectSections.kt`. Fix: a plain function beside
  `fabricLabel`. S, found by reading.
- **Small repeats.** Pattern and fabric covers have two thin wrappers; "New pattern" and "New fabric" repeat the rules
  for a chosen photo. `PhotoRepository.kt`, `LibraryDetails.kt`, `Fabrics.kt`. Fix: one of each, when that code is
  next changed. S, found by reading.
