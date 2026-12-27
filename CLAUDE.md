# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Thimbly (same name in English and German) is a private, fully offline Android sewing project tracker (Kotlin, Jetpack Compose,
Room, DataStore). The package `at.mtr.sewfar` and class names (`SewFarApp` …) keep the
working title SewFar; user-visible texts say Thimbly.
**`SPEC.md` is the source of truth** for behaviour, data model, backup format and wording; code comments cite it as
"SPEC 3.2" etc. Update SPEC.md alongside behaviour changes.
New features: ideas live in ROADMAP.md; when one is picked, settle open questions (AskUserQuestion), write the
dated SPEC text first for the user to review, then code and tests, and remove the item from ROADMAP.md in the same commit.
Known bugs live in KNOWN_BUGS.md; the commit that fixes one removes its entry.

**Keep it simple:** no feature or field that wasn't asked for, everything a project needs is reachable from the
project page. Prefer one screen over two and keep the data model generic enough for later additions (ROADMAP.md).

Code, identifiers and SPEC are English. The UI is **English** (default, `res/values/`) and **standard German**
(`res/values-de/`); every string needs both (`StringsCompletenessTest` enforces it).

## Commands

Gradle needs a JDK 17+ (e.g. Android Studio's bundled JBR via `JAVA_HOME`):

```sh
./gradlew assembleDebug                      # debug APK
./gradlew installDebug                       # install on attached phone / emulator
./gradlew testDebugUnitTest                  # all unit tests (JVM + Robolectric)
./gradlew lintDebug                          # Android Lint, must report 0 errors
./gradlew testDebugUnitTest --tests 'at.mtr.sewfar.ui.NavigationTest'   # one class
```

There are no instrumented (`androidTest`) tests; UI tests use Compose test + Robolectric under `app/src/test`.
`check<Variant>Permissions` runs before every assemble and unit-test task and fails if the merged manifest declares
`INTERNET` or `CAMERA` (SPEC 1).

## Architecture

- **Manual DI**: `SewFarApp` creates one `AppContainer`; screens get dependencies from
  `(application as SewFarApp).container`. No Hilt.
- **Layers**: `data/` (Room entities/DAOs in `data/db`, repositories, DataStore `SettingsRepository`),
  `domain/` (pure Kotlin, no Android deps), `ui/` (`projects/` = home list + project page, `library/` = patterns,
  people, machines, settings ("setups"), purchases; `settings/` = Settings screen; navigation in `ui/SewFarRoot.kt`, theme in `ui/theme/Theme.kt`).
- Navigation: no bottom bar; the project list is home; the Sewing room (user-visible name of the Library; dress-form top-bar icon) and Settings (top-bar icon) open from it, "New project" is the one FAB. Keep the short slide
  transitions in `SewFarRoot` (the 700 ms default fades made the app feel laggy).
- **Notions are fabrics with a `notionKind`** (SPEC 4.5): same table, links, photos, repository, page and form. The queries
  return both; `Stash` (`ui/library/Fabrics.kt`) splits them and holds the texts that differ. `amountCm`/`usedCm` hold
  pieces for kinds counted by the piece: show them with `formatAmount`, read them with `Lengths.parseAmount`.
- **Lengths** (SPEC 9) are always stored in cm; `LengthUnits` (metric, or inches and yards) decides how they are read, shown and rounded, `ui/common/Formatting.kt`
  has the texts. Composables take it from `LocalUnits`, everything else as a parameter; never write "cm" or "m" into a string. A length field passes the
  `stored` value to `rememberField`, so an untouched one keeps it exactly, and gets `FractionChips` below it.
- **Data rules** (SPEC 1, 6, 7): UUID string keys. Delete through `SoftDeleter`, which stamps `deletedAt` on the row
  and its cascade (SPEC 6) and returns a `DeletionToken`; `container.saving.delete` shows the Undo bar for it
  and undoes through `AppContainer.undo` (repositories have no `undo` for deletions). After the 60 s Undo window
  `SoftDeleter.purge` removes the rows for good and logs each in `deletion_log` (for a future sync); the app runs it
  on start and after each deletion. A deletion must never contain a running time entry (SPEC 3.3). Add any new table
  to `AllTables` (parents first) and each of its foreign keys to `Cascade` or `Detach`; `TableRegistryTest` checks
  this against the schema. Re-adding a removed link/value within the Undo window revives its row (unique indexes
  span deleted rows). Child-row changes must call `ProjectDao.touch` (`lastActivityAt`); `SoftDeleter.delete` does it for deletions. Status changes only via
  `ProjectRepository.setStatus`, or `abandon` (with Undo) for Abandoned; `ProjectStatus.ended` = Done or Abandoned.
- **Creating and editing** (SPEC 2): "+" opens one "New …" dialog with the most important fields, only some required (`TextDialog` for a name alone; `FormDialog` + `ChipChoice` for a pattern, machine or purchase), creates the row, opens the page (from a project's picker: links it, the project stays open). Every record is edited
  on its page; delete is the trash icon in the page's top bar. Texts are shown read-only and edited in a `TextDialog`
  (library pages: `EditableText`/`EditableValue`/`EditableChoice`, rename via ✎ in `RecordScreen`). Single
  fields are edited alone; only a group of values (measurements, a setting's values, a fabric's "Bought") opens one
  full-screen `FormDialog` (back saves via `backSaves`). A form lists its fields (`rememberField`: required, how it is read, why it is wrong) in the order shown; Save, its reasons, back, Next/Done
  and saving only once follow from that (`ui/common/Form.kt`), so never check them in the caller. Show them with `FormField`/`FormChoice`; a button that saves and does more calls `save { … }`; state changes (status, timer, links, photos) are written at once.
- **Frozen formats** (SPEC 7, 8): database schemas 1–10 and backup formats 1–12 are released (v0.1, v0.1.3, v0.2.0, v0.3.0,
  v0.4.0, v0.6.0, v0.7.0, v0.8.0, v0.9.0, v0.13.0; testers use real data); schema 11 (amounts with decimals) and format 13 (status Abandoned, decimals, `units`) come with the next release. A schema change needs a new `SewFarDatabase.VERSION`, a migration in `SewFarDatabase.MIGRATIONS` and
  a case in `MigrationTest` (`SchemaFreezeTest` pins the v1 hash and requires an exported schema and a migration for
  every step); never edit a released schema or drop the database. A backup format change needs a new `BackupRepository.FORMAT`, reading
  of all older formats, and a new fixture. A new enum entry (stored by name) is a backup format change too: an
  older app would accept the backup and then crash reading the unknown name. An entry may only be removed if the
  migration and every restore replace its stored name, like `SORT_FABRIC_TYPES` (SPEC 7).
- **Releases:** raise `versionCode` and `versionName` in `app/build.gradle.kts`, add
  `fastlane/metadata/android/{en-US,de-DE}/changelogs/<versionCode>.txt`, tag `v<versionName>`. The release key lives
  outside the repository (`~/.config/sewfar/keystore.properties`). Versions follow semver (from 0.1.3 on): before 1.0,
  new features or a schema/backup format change raise the minor (0.2.0), fixes only the patch (0.2.1); from 1.0, the
  major only rises when an update loses or breaks something for users (a data-keeping migration is a minor).
  Google Play: `./gradlew bundleRelease` → upload `app/build/outputs/bundle/release/app-release.aab` in the Play
  Console with the changelog as release notes (≤ 500 characters). Play App Signing uses this same release key, so
  Play builds and the GitHub APKs update each other; never let Play generate its own key.
  F-Droid (metadata `at.mtr.sewfar.yml` in fdroiddata) rebuilds each new `v*` tag and publishes it with our
  signature only if it matches the GitHub APK byte for byte: attach `thimbly-<versionName>.apk`, built by
  `assembleRelease` from the clean tagged commit, unchanged; keep the build reproducible (no timestamps, no
  build-machine paths in the APK). Build the release APK and AAB together in a fresh clone of the tagged commit, never
  in a git worktree: the build tool can't read the commit there, so `META-INF/version-control-info.textproto` differs
  from a clean build and the match with F-Droid breaks. A behaviour change that
  touches data handling (network, permissions, what leaves the device) must update `PRIVACY.md` (it is the Play
  privacy policy) and the Play Console's Data safety form.
- **Old Android** (minSdk 26 = Android 8.0): old phones are supported while it is cheap, but Android versions
  older than about 6 years never block a new feature or architecture. A feature needing a newer API gets a
  version check and is left out on older phones (like dynamic colour, SPEC 1), or minSdk is raised, at most to the
  version from about 6 years ago (mention it in the changelog). Lint's `NewApi` catches missing checks; photos,
  notifications, files and keyboard input get one check on the Android 9 emulator (`Thimbly_API28`) before a release,
  not after every change (2026-12-23). Small fixes need the unit tests and lint, no emulator.
- Raw SQL writes (`openHelper.writableDatabase.execSQL`) only inside `db.withTransaction`, so they run off the main
  thread and Room observers are notified.
- **Photos** (SPEC 3.5): `PhotoRepository` stores the processed file first (`PhotoFiles`, `ImageProcessor`: EXIF
  orientation, ≤ 2048 px or 4096 px with "Fine photos", JPEG 85, no EXIF), forces it and its folder to storage (`syncToStorage`), then inserts the
  row; any file the database comes to depend on (also in a restore) is synced first. Files are immutable; replacing = new row.
  The purge removes a deleted photo's row; `purgeFiles` then removes files without a row older than the Undo window.
  Adding photos goes through `PhotoIntake` (`addTo` a record, `prepare` for a form) and always ends in a `PhotoResult`: the good ones, how many
  failed, storage full; forms hold theirs in `rememberFormPhotos`, which survives recreation. Show `problem(res)`, never drop a failure (`AppContainer` shows it for a new record's photo).
  UI: `rememberTakePhoto` (TakePicture → cache temp file via FileProvider, no CAMERA permission),
  `rememberPickPhotos` (Photo Picker), `PhotoImage` (via `LocalPhotoLoader`), `PhotoStrip`, `PhotoViewerRoute`; sharing (photos, backups) goes through `shareFile`.
  Photo tests need `@GraphicsMode(NATIVE)`.
- **UI conventions**: ViewModels are created with `viewModel { XViewModel(container) }`; every write goes through
  `container.saving` (`ui/common/Saving.kt`): `save { … }`, `delete(deletedText) { … }`, `withUndo(…)` for other changes with Undo.
  It finishes when the page is left, reports a storage or database error and shows Undo, so never launch a write or show
  an Undo bar yourself. Call it directly in the tap; `await()` the result (null = not stored) only for what the open page does next.
  Backup, restore and `PhotoIntake` report on their own.
  Text inputs use `FormField` in a form, else `LabeledTextField` (label fixed above the field; tests find fields by tag, not label).
  Other snackbars go through `LocalMessages` (`container.messages`, which lives as long as the app). Pickers are `EntityPicker` (search + "Create …" from the typed
  name; for a pattern, person or machine it opens the "New …" dialog with the name filled in); show only one dialog at a time (except a field's dialog on top of its form, SPEC 2). After a suspend call, navigate inside `withContext(Dispatchers.Main)`.
- Tests use `TestDb` (in-memory Room + `FakeTime`) under Robolectric. UI flow tests keep Robolectric's default screen
  (a larger `w…dp-h…dp` qualifier made dialogs with text fields never go idle) and reach off-screen controls with
  `performScrollTo()`.
