# Thimbly known bugs

Open bugs, awkward steps and code that needs upkeep, each checked against the code (last on 2026-12-22). New features
and ideas go to [ROADMAP.md](ROADMAP.md) instead. The commit that fixes an entry removes it.

Most important first within each group. Size: S = a few lines, M = several places or a SPEC change, L = a feature of
its own. **Decision** marks behaviour that follows [SPEC.md](SPEC.md) today: not a bug, but worth deciding again;
changing it starts with the SPEC text.

## Wrong results or data

- **Saving a backup over an existing file on Google Drive is unchecked.** The file is now opened in a mode that also
  empties it (`"wt"`), which a storage app could refuse; the export would then fail with a message. `BackupSection.kt`,
  `exportLauncher`. To do: replace a backup on Google Drive once. S, not checked.
- **A "Save backup" that fails leaves its cut-off file behind.** On a full storage the message is right, but the broken
  zip stays in the picked folder and takes the last free space; the automatic backup and sharing delete theirs.
  `BackupSection.kt`, `exportLauncher`. Deleting is only safe for a new file, not for one being replaced. S, reproduced.
- **An automatic backup cut off by Android stays and counts.** If Android kills the app while an automatic backup is
  written, the unfinished zip is not deleted and counts as one of the 5 kept, so an older good one can be deleted. The
  newest good one always stays. `AutoBackup.kt`, `run` and `prune`. S, found by reading.
- **"Back up now" can do nothing visible.** With 0 bytes free the job can't be stored, and nothing says so.
  `AutoBackup.kt`, `runNow` ignores the result. S, found by reading.
