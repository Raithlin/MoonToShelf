# Third-party notices and inventory

This inventory covers the Android development foundation plus historical local
references. A debug APK exists; this is not a finished release dependency audit.
Re-audit exact release dependencies, assets and toolchain before submission.

## Android development foundation

- Original Kotlin/Go application code: GPL-3.0-or-later, full text in COPYING.
- Kotlin standard library, Kotlin coroutines, AndroidX Activity/Core/Lifecycle,
  Compose/Material and AndroidX native graphics path: Apache-2.0. Full text is
  retained in LICENSES/Apache-2.0.txt. Preserve upstream notices on redistribution.
- Go runtime/standard library: BSD-3-Clause; full original text retained at
  LICENSES/Go-runtime-BSD-3-Clause.txt.
- Linked Go modules, confirmed from ARM64 shared-library build information:
  x/net v0.65.0 and x/mobile v0.0.0-20261210021432-8278c22f72ca, BSD-3-Clause.
  Original licence texts are under native/receiver/LICENSES/.
- The Gradle wrapper is an Apache-2.0 build tool. Android SDK/NDK and JDK are
  build tools, not proprietary SDK dependencies packaged in the application.
- Test-only AndroidX/JUnit/Espresso/UI Automator dependencies are not application
  runtime components. Debug Compose tooling is not a release dependency audit.

Gradle bundles the project and retained third-party texts under assets/licenses.
Settings → Licences and privacy opens those texts offline. No ReadSync fixtures,
Ruby gems, Calibre code or shell probe executable is included in the APK.

## Historical local-only reference fixtures (not in the APK/source checkout)

`archive/ruby-prototype/test/fixtures/readsync/*.po`: nine upstream reference files from
JediRhymeTrix/readsync, commit ead8521b5944f5d15aaf14a5e459476f8d03b85e.
Copyright (c) 2026 Vedant Vohra; MIT licence. The full upstream licence and
provenance are retained alongside the fixtures. They are not Steve's captures.
No ReadSync implementation or Calibre Goodreads Sync code has been copied.

## Archived Ruby prototype — declared gem licence metadata

Read from the installed, Bundler-resolved gem specifications. This is a metadata
inventory, not a substitute for retaining the actual licence texts when
redistributing dependencies. These gems are not an Android build plan.

| Component | Version | Declared licence(s) |
|---|---|---|
| bigdecimal | 4.1.4 | Ruby, BSD-2-Clause |
| bundler | 4.0.6 | MIT |
| csv | 3.4.0 | Ruby, BSD-2-Clause |
| drb | 2.3.2 | Ruby, BSD-2-Clause |
| minitest | 6.1.0 | MIT |
| prism | 2.3.0 | MIT |
| rake | 13.4.2 | MIT |
| rexml | 3.5.3 | BSD-2-Clause |
| rubyzip | 3.10.2 | BSD-2-Clause |
| sqlite3 (Ruby wrapper) | 2.12.0 | BSD-3-Clause |
| webrick | 1.9.2 | Ruby, BSD-2-Clause |

## On-device WebDAV diagnostic

The Go diagnostic resolves `golang.org/x/net v0.65.0`, using its established
WebDAV implementation. Its BSD-3-Clause licence was inspected in the downloaded
module and retained unchanged at LICENSES/Go-x-net-BSD-3-Clause.txt.
Preserve that licence, copyright and required notices in any release
that redistributes it; the project GPL grant does not replace those notices.
The module graph also lists x/crypto, x/sys, x/term and x/text. Inclusion in the
module graph is not evidence that every module is linked into a particular
binary. Audit actual linked components before packaging the native app.

The current ADB executable is an experiment, not a distributable Android app.
Do not copy it into an APK as an opaque prebuilt dependency. Any native component
for the app must be built from its published source using the release recipe.
