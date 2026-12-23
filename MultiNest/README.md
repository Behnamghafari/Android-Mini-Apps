# MultiNest

MultiNest is an Android app-cloning research project. The long-term goal is to create independent app instances with separate package identities and app data, without root access.

## Current milestone — 0.2.0

This build is the APK intake and inspection foundation. It can:

- Select an APK through Android's system document picker.
- Copy the selected APK into MultiNest's private app storage for later processing.
- Inspect ZIP/APK structure, manifest presence, DEX files (including multidex names such as classes10.dex), native ABIs, resources and assets.
- Read package metadata and signer certificate SHA-256 fingerprints through Android PackageManager.
- Report structural warnings without claiming that an APK is installable or cloneable.

**Cloning is not implemented yet.** This version does not rewrite package identities, re-sign APKs, create independent app data, or launch multiple app instances.

## Technical baseline

- Language: Kotlin
- UI: Jetpack Compose
- Android Gradle Plugin: 8.7.3
- Kotlin: 2.0.21
- Compile SDK: 35
- Target SDK: 35
- Minimum SDK: 26
- Application ID: `ir.behnamghafari.multinest`
- Version: `0.2.0` (versionCode 2)

## Build

Run Gradle from the repository root, targeting this standalone project:

```bash
gradle -p MultiNest --no-daemon :app:testDebugUnitTest
gradle -p MultiNest --no-daemon :app:assembleDebug
```

The MultiNest project has its own settings and build files. It does not modify the repository's existing Developer Keyboard Gradle project.

## Next engineering stages

1. Validate APK intake and metadata across real APKs and split-package cases.
2. Build a compatibility assessment that identifies package references, signing constraints, native libraries and Android platform restrictions.
3. Prototype a narrowly scoped package transformation and verify it against controlled sample apps.
4. Evaluate the feasibility of independent runtime/data isolation on modern Android without root.

A generic APK rewriter is not sufficient for reliable cloning. Package references, provider authorities, native libraries, signatures, integrity checks, OAuth configuration, split APKs and platform restrictions can prevent an app from working after transformation. Compatibility must be tested per app.

## Project boundaries

- All MultiNest work stays in this directory and on the `multinest` branch.
- The existing Developer Keyboard project and its files are kept unchanged.
- NoteNest is a read-only reference only; its source must not be modified.
- GitHub Actions runs unit tests and builds a debug APK when MultiNest files change on this branch. The APK is stored as a short-lived Actions artifact, not a GitHub Release.
