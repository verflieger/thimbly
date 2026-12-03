# Thimbly

**Thimbly records how you sewed a project.** Other sewing apps list what you own. Thimbly keeps the data that
you need to sew a project again:

- the machine settings that you used (stitch, tensions, differential feed …)
- the pattern and the size
- the fabric
- the time that the project took
- the measurements of the person, at the time of the project

When you sew the same pattern again, all of this data is on one page.

Thimbly is a private Android app. It works fully offline. The app is in English and German. It uses the language
of the phone or the per-app language setting of Android. [SPEC.md](SPEC.md) gives the full specification.
[ROADMAP.md](ROADMAP.md) gives the plans for later versions.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="200" alt="Project list">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="200" alt="Project page">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="200" alt="Machine setting">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="200" alt="Person with measurements">
</p>

## Features

- **One page for each project:** The page shows the status (planned, in progress, done), a timer and time that
  you add or correct. It shows photos, patterns with size and fabric, and the person with their measurements at
  that time. It also shows machine settings, labels and notes.
- **Machine settings that you can use again:** Each setting has a name and belongs to one machine. It has the
  fields of the machine type (sewing machine, overlocker, coverstitch, embroidery). The setting shows all projects
  that used it.
- **Fast start:** "New project" opens the new project immediately. To add a pattern, a person, a machine or a
  setting, type its name on the project page.
- **Sewing room:** To open it, tap the dress-form icon in the top bar of the project list. It contains:
  - patterns in groups by type, with their photos and the photos of all projects sewn from them
  - people with dated measurements
  - machines with their settings
  - an expenses log (fabric, notions, tools …) with a total for each year

  Each pattern, person and machine shows the projects that used it.
- **Search:** Thimbly finds text in names, people, patterns, labels, size, fabric and notes.
- **Backup:** You can export and import a zip file. Thimbly can also make a backup each week to a folder that you
  select. Each update keeps your data and can read all older backups.

## Privacy

The app has no network access. The manifest does not contain the `INTERNET` permission. A build check fails if
the permission is in the manifest. The app has no analytics, no crash reports, no account and no Android cloud
backup. The camera and the gallery work without a permission. All data stays on the device until you export a
backup.

## Building

You need the Android SDK (compileSdk 37) and JDK 17 or later, for example the JBR in Android Studio.

```sh
./gradlew assembleDebug        # debug APK
./gradlew testDebugUnitTest    # unit and UI tests (JVM + Robolectric)
./gradlew assembleRelease      # release APK, signed if ~/.config/sewfar/keystore.properties exists
```

The store texts and screenshots in English and German are in `fastlane/metadata/android/`.

## Licence

GNU General Public License v3.0. See [LICENSE](LICENSE).
