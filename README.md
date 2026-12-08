# Thimbly

**Your sewing notebook for the phone.** Thimbly keeps a record of each project: the machine settings that worked,
the pattern and size, the fabric, the time it took, and the measurements of the person you sewed it for. When you
sew the pattern again, everything is on one page.

Thimbly is a private Android app that works fully offline, in English and German. It follows the phone's language
or Android's per-app language setting. The full specification is in [SPEC.md](SPEC.md), plans for later versions
are in [ROADMAP.md](ROADMAP.md).

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="260" alt="Project list">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="260" alt="Project page">
  <br>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="260" alt="Machine setting">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="260" alt="Person with measurements">
</p>

## Features

- **One page for each project:** status (planned, in progress, done), a timer, time you add or correct later,
  photos, patterns with size and fabric, who it is for with their measurements at that time, machine settings,
  labels and notes.
- **Find your settings again:** found the right tension for that slippery jersey? Save it as a setting and link it
  to the project. Each setting has the fields of its machine: sewing machine, overlocker, coverstitch or
  embroidery machine.
- **Quick to start:** "New project" opens the project at once. Add a pattern, a person or a machine on the project
  page by typing its name.
- **Your sewing room** (dress-form icon on the project list): all your patterns, with photos of everything you
  sewed from them. The people you sew for, with their measurements over time. Your machines and their settings.
  And an expenses log that shows what the hobby costs each year.
- **Search** in names, people, patterns, labels, size, fabric and notes.
- **Backup:** save or share a backup at any time, or let Thimbly make one each week in a folder you choose.
  Updates keep your data and read all older backups.

## Privacy

Thimbly has no network access. The `INTERNET` permission is not in the manifest, and a build check fails if it
gets in. There are no analytics, no crash reports, no account and no Android cloud backup. The camera and the
gallery work without any permission. Your data stays on your phone until you export it yourself.
Full privacy policy: [PRIVACY.md](PRIVACY.md).

## Install

Get Thimbly from Google Play, from [GitHub Releases](https://github.com/verflieger/thimbly/releases) or from
F-Droid. Play and GitHub share one signing key and update each other; F-Droid signs its builds with its own key.
To switch between F-Droid and the others, save a backup, uninstall, install the other version and restore the
backup.

## Building

You need the Android SDK (compileSdk 37) and JDK 17 or later, for example the JBR that comes with Android Studio.

```sh
./gradlew assembleDebug        # debug APK
./gradlew testDebugUnitTest    # unit and UI tests (JVM + Robolectric)
./gradlew assembleRelease      # release APK, signed if ~/.config/sewfar/keystore.properties exists
```

The store texts and screenshots in English and German are in `fastlane/metadata/android/`.

## Licence

GNU General Public License v3.0, see [LICENSE](LICENSE).
