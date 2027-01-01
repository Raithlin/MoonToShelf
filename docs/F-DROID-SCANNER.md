# F-Droid scanner follow-up

## Scanned source versus current source

The bot comment on [RFP #5222](https://gitlab.com/fdroid/rfp/-/work_items/5222)
was produced by job 19463020039 against commit
`3df99cdf7893ab89f3df668e74736df6c4107878`, version code **9**.
That commit has no `fastlane/` tree. Published tag `v0.2.0-beta.2`, commit
`a92545df84e45b604e7f761eb42f120d70075a60`, version code **10**, does contain
`fastlane/metadata/android/en-US/`, including descriptions, icon, screenshots
and the version-code changelog. This was verified from Git trees, not assumed
from uncommitted files. A fresh scanner run is required to replace the old result.
No Fastlane executable or Ruby dependency needs to be added for this metadata.

## Genuine wrapper mismatch

The checked-in wrapper JAR had SHA-256
`497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`,
while wrapper properties declared Gradle **8.13**. The bot identifies that JAR
as 9.6.1. Regenerate the JAR and both launchers using Gradle 8.13's `wrapper`
task, retaining the existing distribution checksum and version.

The expected 8.13 wrapper JAR SHA-256 was fetched directly from
[Gradle's published checksum](https://services.gradle.org/distributions/gradle-8.13-wrapper.jar.sha256):
`81a82aaea5abcc8ff68b3dfcb58b3c3c429378efd98e7433460610fecd7ae45f`.
`test_gradle_wrapper.py` failed on the old JAR and passed after regeneration.
The generator removed newer-only retry properties. See the official
[wrapper upgrade procedure](https://docs.gradle.org/8.13/userguide/gradle_wrapper.html#sec:upgrading_wrapper).

Verification in an isolated worktree based on merged main `e7fa638`:

- All nine Python packaging/hygiene/wrapper tests pass.
- Repository hygiene passes without requiring the local-only Ruby archive.
- `./gradlew --version` reports 8.13.
- `:core:test :app:assembleRelease --offline --no-daemon` succeeds using the
  workstation's existing dependency caches and native toolchain.

This is not a clean F-Droid worker build. The disabled recipe and its unresolved
provisioning guard remain unchanged. Do not retag the published beta.2 source or
replace its already distributed artefacts with this follow-up.

## Dependency flags

The bot's command resolves verification metadata for `help`; its flattened
coordinate list is not an APK dependency graph. Its flags need tracing before
claiming either an embedded tracker or a false positive. The current
`:app:dependencies --configuration releaseRuntimeClasspath` report contains
neither `io.opencensus` nor `io.opentelemetry`.

Independent dependency investigation established these tooling paths from cached
AGP/Kotlin sources, cached POMs and publisher Maven Central POMs:

- AGP UTP core `com.google.testing.platform:core:0.0.9-alpha03` depends on
  `io.opencensus:opencensus-api:0.31.0` and `opencensus-proto:0.2.0`.
- UTP launcher `com.google.testing.platform:launcher:0.0.9-alpha03` also depends
  on `opencensus-proto:0.2.0`. These are AGP's internal Unified Test Platform
  configurations, not the app's release runtime configuration.
- Kotlin's `org.jetbrains.kotlin:swift-export-embeddable:2.2.21` depends on
  `io.opentelemetry:opentelemetry-api:1.41.0`, which depends on
  `opentelemetry-context:1.41.0`. Kotlin initialises this Swift-export tooling
  configuration even in this Android project.

The investigator parsed every DEX type descriptor in both existing, byte-identical
beta.2 APK copies (built output and distributed package). Neither DEX contained
OpenCensus/OpenTelemetry descriptors; neither ZIP contained matching entry names.
APK SHA-256: `115208b55dfcb9a65334e345ca9b8176e101f8dc20f8ebc742920e5f6cf948b2`.
This evidence concerns beta.2, not an inspection of the old code-9 APK scanned
by the bot, nor a general privacy/security certification.

Do not strip tooling dependencies, disable verification, add scanner exclusions,
or label the app as containing these trackers merely to silence the flat report.
Provide this provenance to maintainers and request a fresh scan of current source.
The issue's scanner-side removal of wrapper launchers/JAR is an informational
operation in its checkout, not a request to delete the app's source wrapper.
