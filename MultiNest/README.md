# MultiNest

MultiNest is an Android application experiment for creating independent installable copies of apps, without root access.

## Project status

The initial APK analysis layer is now in place. It inspects ZIP/APK structure, locates the manifest and DEX files, inventories native ABIs and assets, and reports structural warnings. Android PackageManager is used separately to read package metadata and signer certificate SHA-256 fingerprints. Repackaging, compatibility verdicts, signing, and installation workflows are not implemented yet.

## Technical baseline

- Language: Kotlin
- UI: Jetpack Compose
- Android Gradle Plugin: 8.7.3
- Kotlin: 2.0.21
- Compile SDK: 35
- Target SDK: 35
- Minimum SDK: 26
- Application ID: `ir.behnamghafari.multinest`

## Build

Run Gradle from the repository root, targeting this standalone project. GitHub Actions also runs the unit tests and debug APK build when MultiNest files change on the `multinest` branch:

```bash
gradle -p MultiNest --no-daemon :app:testDebugUnitTest
gradle -p MultiNest --no-daemon :app:assembleDebug
```

The MultiNest project has its own settings and build files. It does not modify the repository's existing Developer Keyboard Gradle project.

## Important boundaries

- The original NoteNest repository is a read-only source for future compatibility experiments.
- MultiNest work stays in this directory and on the `multinest` branch.
- APK cloning cannot be guaranteed for every app. Package references, native libraries, signing checks, anti-tamper protections, OAuth configuration, and Android platform restrictions must be evaluated per APK.
