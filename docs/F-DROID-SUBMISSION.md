# F-Droid packaging request — MoonToShelf

Status: Request for Packaging #5222 is submitted and open:
https://gitlab.com/fdroid/rfp/-/work_items/5222
The description and packaging-status caveat were verified publicly after editing.
This is not acceptance, an enabled build recipe or catalogue publication.

## Title

MoonToShelf — private reading journal and manual Goodreads CSV export

## Application

- Name: MoonToShelf
- Summary: From Moon+ Reader to your GoodReads shelf
- Application ID: `za.co.raithlin.moontoshelf`
- Source: https://github.com/Raithlin/MoonToShelf
- Licence: GPL-3.0-or-later; retained third-party notices are in the source.
- Maintainer/publisher: Metcalfe Software.
- Requested version: `0.2.0-beta.2`, version code `10`.
- Source tag: `v0.2.0-beta.2` (verify the remote tag before referring to it).
- Android minimum/target: API 36; ARM64 and x86-64 native libraries.

## What it does

MoonToShelf is a self-contained Android reading journal. It accepts optional
Moon+ Reader position uploads through an authenticated, user-started local WebDAV
receiver. Users explicitly confirm reading statuses and dates; opening a book,
progress percentages and upload times are not treated as reading events.

Users can edit metadata, optionally search Open Library for editions/ISBNs and
export a CSV for manual Goodreads import. Manual journal entries, local CSV
reporting and library backup/restore work without Moon+ or a Goodreads account.
There is no app account, analytics, advertising, billing, proprietary SDK or
application backend. Goodreads login and automatic upload are not implemented.

## Integration and policy review

Goodreads is proprietary; the candidate metadata proposes `NonFreeNet` for its
promotion through CSV/browser integration. Moon+ Reader Pro is proprietary, but
its capture integration is optional; manual journalling remains usable without
it. Please advise whether further anti-feature classification is appropriate.

Source became public on 1 January 2027. The maintainer has used the app and
prepared tester builds; it does not have six months of public development. Please
advise whether the policy's proven-users exception is applicable or whether this
request should wait. We are not claiming an automatic exemption.

## Build and packaging assistance

This is a **Request for Packaging**, not a claim of a worker-tested recipe.
A disabled candidate is included at `fdroid/za.co.raithlin.moontoshelf.yml`.
Its init deliberately fails while dependency provisioning remains unresolved.
Do not enable it unchanged.

The app uses Kotlin/Compose and a Go JNI WebDAV receiver built from source.
Root Gradle settings map `:app` to `android/app` and include `:core`.

Local tested toolchain: Gradle 8.13, AGP 8.13.2, Kotlin 2.2.21, JDK 21,
Android SDK/build-tools 36, NDK 28.2.13676358, Go 1.26.5 and pinned gomobile/gobind.
The Go binding targets native API 35; the application minimum/target remains 36.
Unsigned release output:
`android/app/build/outputs/apk/release/app-release-unsigned.apk`.

The unresolved packaging work is provisioning the source-built Go toolchain,
compatible bootstrap compiler, Go tool/module sources and Gradle dependencies
for the supported clean worker. The local build currently installs pinned Go
tools on demand; cached maintainer builds do not prove worker compatibility.

## Verification and signing

- Local beta/debug lint, core tests and all 103 offline Android regressions passed.
- Nine receiver/backup regressions also passed directly on the non-debuggable beta.
- A subsequent private-snapshot cleanup fix passed core tests, beta lint/build and
  17 focused backup/UI/recreation regressions.
- Local unsigned release assembly passed; no official worker build or independent
  reproducibility verification has been performed.
- `fdroid readmeta` and `fdroid lint` passed with the current fdroiddata definitions.
- Fastlane store text, actual launcher icon and privacy-reviewed real emulator
  screenshots are in the repository.

Existing tester APKs use a development certificate, not a final production key.
The intended official route is ordinary F-Droid signing. Migration support exports
and verifies private library JSON, then restores it into an empty installation;
credentials/settings/ebook files are excluded. A real SAF export/install/restore/
re-export on an isolated emulator using a different disposable signing key produced
byte-identical before/after JSON. No personal library was used for that test.

## Deferred beta improvement

Goodreads CSV export currently includes all eligible books. Tracking the exact
last successfully exported rows and offering changes-only/full export is planned,
but intentionally deferred until after the F-Droid submission work. Saving a CSV
will not be presented as proof of a successful Goodreads import.
