# Android foundation

## Architecture

- Kotlin/Jetpack Compose, Material 3; journal/review/export and settings screens.
- Recognised OceanOfPDF.com filename conventions supply editable title, author
  and series hints. Only new captures initialise them automatically; existing
  records require preview/apply. Ambiguous structures are conservative, and
  later uploads never replace edits. No ISBN or reading event is inferred.
- Operation feedback uses auto-dismissing native short toasts rather than
  persistent banners. Inline validation and the required foreground-service
  notification are separate from transient operation feedback.
- Android SQLiteOpenHelper stores books, observations and confirmed decisions.
  Book-version checks reject actions based on stale displayed records. Dates
  require explicit input/confirmation; receipt time is labelled separately.
- Android Keystore AES-GCM protects generated receiver credentials and optional
  upstream password drafts. Passwords are never rendered in the UI. Copying a
  receiver password requires an explicit action and marks the clipboard sensitive.
- User-started `specialUse` foreground service with an ongoing notification and
  stop action. The service survives closing the UI. `START_NOT_STICKY` is
  intentional: process death/reboot requires a user restart, not silent capture.
- JNI AAR built from `native/receiver/bridge` with pinned gomobile/gobind. The
  established `golang.org/x/net/webdav` serves private local storage. No probe
  executable or opaque downloaded AAR is packaged.
- HTTP binds only 127.0.0.1, authenticated Basic, a guarded Host header and bounded
  requests. `.po` receipts are stored durably before acknowledging capture;
  synchronous SQLite callbacks must commit or the receiver reports failure.
  Unknown formats are retained without inventing progress or reading events.
- EPUB inspection uses standard ZIP/XML APIs: 50 MiB input cap, bounded metadata,
  no DTD/entity declarations, private temporary copy deleted after inspection.
  Only metadata is proposed for confirmation; EPUBs are not kept as a library.
- CSV uses Android's user-selected destination. Goodreads export is conservative;
  local export is a library summary, not a full audit export or restore backup.
- Cloud backups and device-transfer copying are explicitly excluded. This does
  not protect against a compromised/rooted OS and is not an encrypted database.

## Build

Tested pins: JDK Temurin 21.0.13.1+2, Go 1.26.5, Gradle 8.13 (wrapper with verified
SHA-256), AGP 8.13.2, Kotlin 2.2.21, Compose BOM 2025.10.01, Android SDK platform
and build-tools 36, NDK 28.2.13676358. Build both arm64-v8a and x86_64.

`JAVA_HOME` must point at a JDK 21 installation, not an incompatible system JDK.
For an existing debug installation, optional ignored `debug-signing.properties`
can set `storeFile` to the original Android debug keystore. This prevents host/
agent default-directory differences from changing the certificate on updates.
The file contains a location only, not release credentials. Never uninstall or
clear a personal library to work around an update-signature mismatch. Production
signing remains a separate, unresolved release decision.
Use the existing Android Studio SDK; install missing packages through its SDK
Manager or the official command-line tools. Do not reinstall Studio or change
its user settings. Set `ANDROID_HOME` to that SDK directory. NDK defaults to
`$ANDROID_HOME/ndk/28.2.13676358`; `ANDROID_NDK_HOME` can override the location.

The native binding uses API 35: NDK r28 cannot compile a native API-36 target.
A native API-35 library works in the minSdk/targetSdk-36 Android app. ARM64 ELF
LOAD alignment was inspected as 0x4000, and APK `zipalign -c -P 16 4` passed.
This is an alignment check, not proof on a physical 16-KiB-page device.

Go mobile tool binaries and AARs are generated under ignored build directories.
First builds need network access to established dependency repositories. Root
`.mise.toml` is optional; installer resolution depends on that shell's mise data
directory. No private credentials are needed for the dependency graph.

## Verification

Native Open Library lookup now shows works and actual editions with optional
covers and publisher/date/format information. ISBN aliases are canonicalised;
distinct ISBNs require explicit choice. Use ISBN atomically updates the audited
local title, available author and chosen ISBN, retaining a known author if absent
from the catalogue. Author names resolve from validated edition references, not
work-level attribution; unavailable or partial resolution preserves the saved
author. Sync filename, series and reading history remain unchanged.
Missing ISBNs have a visible export-blocking cue and initially expanded Actions;
successful edition saves close Actions once, while failures and uploads do not.
An opt-in live Android probe passed real public search, edition retrieval,
cover decoding and metadata persistence on a dedicated synthetic DB, subsequently
deleted. Normal regression runs exclude CatalogueLiveProbeTest; run it separately
with runner argument liveCatalogueProbe=true. Cover redirects are bounded and
limited to Open Library/Internet Archive cover storage, with no credentials.
The journal hides empty review sections and has a pinned, labelled receiver status.

The separate fallback Actions → Search Goodreads in browser opens an editable
title/author query. Explicit Goodreads and DuckDuckGo web options hand
the query to a browser; this fallback does not scrape results or import ISBNs. Missing
browsers leave the dialog editable. A manual emulator UI probe launched Chrome
and reached its first-run screen; live search results were not verified. Direct
automated Goodreads access met an anti-bot challenge, which was not bypassed.

- Thirty-four Kotlin JVM tests passed, including catalogue ISBN choices, search URLs, start-date suggestions, filename hints, correction and export snapshots.
- Eighty-seven offline Android instrumentation tests passed on an isolated Android 17/API-37
  x86-64 emulator using a fresh synthetic library. Covers persistence, unknown
  positions, EPUB candidate handling/DTD rejection, encrypted settings, native
  journal/settings/manual entry and real JNI WebDAV start/stop/restart/port errors.
- Direct title editing preserves sync identity/history; status controls can be
  collapsed manually and close after successful confirmation. Both UI behaviours
  have observed Red→Green regressions. Filename-derived names remain editable
  hints, as requested; no new EPUB identification workflow was introduced.
- Pending REVIEW records have a count, visible confirmation badge and explanation.
  A Red→Green UI regression checks the cues before confirmation and their removal
  afterwards, including that radio selection alone does not clear the review.
- DB v3 adds editable series title/number with tested v1/v2 migrations preserving
  existing rows, dates, mappings and audit. Local CSV adds series columns;
  Goodreads CSV keeps its restricted existing schema. Import enrichment of
  untouched filename hints is covered. Toast tests cover event consumption,
  not native fade-animation timing.
- Review corrections added explicit metadata/ISBN/status/date editors, a tested
  non-destructive SQLite v1→v2 migration and private before/after audit snapshots.
  A→B→A receipts update the latest snapshot without duplicating content records.
  Pending exports retain an immutable private CSV and saved operation ID through
  activity recreation. Missing snapshots produce an explicit failure message.
- Steve's attached phone was confirmed Android 16/API36 ARM64. Installation was
  attempted only after these checks; Android returned INSTALL_FAILED_USER_RESTRICTED
  (install cancelled). No bypass or phone-setting change was attempted. Phone
  installation was subsequently approved: USB install succeeded and MainActivity
  cold-launched with Status: ok. Steve then confirmed native uploads and a journal
  record in the UI. This is user-reported transport evidence, not independent
  payload inspection or background endurance verification.
- Host Go integration/race tests passed; recorded child result: 81.2% coverage.
- Repository hygiene regressions passed and 29 archived source hashes unchanged.
- Native app assembled as a debug APK. No production signing identity exists.
- Lint initially found missing explicit includeSubdomains flags; fixed to false.
  Added explicit modern backup/device-transfer exclusions rather than hiding the
  privacy warning. Upgrade/style warnings are not a completed release audit.
- An endpoint regression first failed on the emulator because the service exposed
  `/dav/`; corrected to `/dav` for Moon+ v11 setup. Transport accepts both forms.
- The initial Android-17 UI test framework crashed on a removed InputManager
  method. Test-only AndroidX runner/JUnit/Espresso alpha04 dependencies fixed that
  compatibility issue; production dependencies remain stable. Test dependencies
  are not packaged into the application APK.

Core and Android adapter tests were written before their implementations, but
initial Red execution was blocked by unavailable Gradle/dependencies. Do not call
that a fully observed behavioural Red–Green cycle. Go's initial Red was a missing
API compile failure. Later endpoint and build/lint regressions have real failures
and successful reruns recorded in the session.

## Limits and release gates

Steve reports real Moon+ uploads and journal creation in the native app; earlier
agent-inspected real uploads were to an ADB-shell probe. Do not equate emulator
HTTP tests with full Moon+ protocol or long-term background integration.
No phone notification/Moon+ sync settings are changed without explicit notice.
Doze, OEM battery restrictions, process death/reboot, storage exhaustion and
long-running endurance need further tests. Continuous foreground service use is
visible and optional; it is not an immortal background process.

Upstream configuration is an inactive draft. No forwarding, remote read-through,
retry queue, reconciliation or receipt replay is implemented. Durable raw receipt
files do not by themselves prove exactly-once delivery or recovery. Retention
limits and user-visible error/recovery tools remain to be designed.

Observations cannot be chronologically ordered as reading events without a
trusted event timestamp. Raw receipts preserve uploads; deduplicated library
snapshots are not proof of what was read most recently. Multiple reading cycles
and complete audit export/restore need further work.
Metadata/status/date corrections are now implemented and audited.

No Goodreads import, rating/review preservation or feed update was tested.
No F-Droid submission, release APK, independent reproducible build or acceptance
exists. Go's generated replacement-module build info still includes the local
source path; trimpath alone does not establish reproducibility. Settle clean
source history and signing before first publication. Keep the Ruby archive local.
