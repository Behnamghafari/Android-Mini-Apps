# Android Mini Apps

A public monorepo for small, independent Android applications.

## Projects

| Branch | App | Status |
|---|---|---|
| `keyboard` | Persian/English developer keyboard (Android IME) | Initial scaffold |

## Branch convention

Each app is developed on its own branch from `main`. Keep app-specific source, build configuration, tests, and documentation on that branch. `main` contains repository-wide documentation and shared conventions only.

## Development standards

- Kotlin for native Android apps.
- Keep each app independently buildable.
- Add tests and run validation before publishing APKs.
- Document minimum Android version, permissions, and setup steps in each app branch.
