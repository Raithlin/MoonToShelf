# F-Droid-first distribution

## Decisions and authority

**MoonToShelf** — **From Moon+ Reader to your GoodReads shelf** — is published
by **Metcalfe Software**, Steve's sole-proprietor trading name, not an assumed
incorporated company. Application ID: `za.co.raithlin.moontoshelf`.
Original project code and documentation: GPL-3.0-or-later; preserve third-party
licences and notices. F-Droid first, free of charge; Google Play is deferred.
No proprietary SDKs, billing, advertising, analytics or remote licence checks.

Steve authorised public-source preparation and publication. GitHub now confirms
`Raithlin/MoonToShelf` is public; the history review found no recognised credential
patterns across 117 blobs. Non-secret historical local-environment notes remain;
history was not rewritten. No GitLab merge request or F-Droid submission is
authorised by preparation alone. Keep the ignored Ruby archive, private captures,
databases, build output, credentials and signing/browser state out of Git.

## Local submission material — not an accepted release

Request for Packaging #5222 is open at
https://gitlab.com/fdroid/rfp/-/work_items/5222 . The packaging/maturity caveats
were verified after editing. Tested source tag `v0.2.0-beta.2` is published on
GitHub at commit `a92545d`; the recipe is still disabled, not worker-verified.

The initial bot report scanned older code 9 at 3df99cd, before the metadata was
published. The genuine wrapper mismatch and dependency-flag investigation are
documented in [scanner follow-up](F-DROID-SCANNER.md).

- `fdroid/za.co.raithlin.moontoshelf.yml`: disabled candidate for later copying to
  `metadata/za.co.raithlin.moontoshelf.yml` in a separate fdroiddata checkout.
- `fastlane/metadata/android/en-US/`: title, approved short description, truthful
  full description and **draft** `changelogs/10.txt`.
- Candidate release: `0.2.0-beta.2`, version code `10`, proposed tag
  `v0.2.0-beta.2`. No such release/tag was present when preparation began.
- Recipe source reference is `v0.2.0-beta.2` for version code `10`. Verify the
  remote tag before using it. The recipe remains disabled until provisioning and
  worker compilation succeed; do not override APK version checks.
- `images/icon.png` is a 512-pixel rendering of the actual launcher vector.
  `images/phoneScreenshots/` contains two actual, visually reviewed emulator
  captures without personal books, credentials or settings. No mock screenshots.

Backup persistence, UI, recreation and bounded input are now tested; forwarding
remains unimplemented. Reconcile the draft changelog with this evidence before
publishing the candidate source/tag. See [Library migration](LIBRARY-BACKUP.md).

## Public-source and inclusion review

The current official [inclusion policy](https://f-droid.org/docs/Inclusion_Policy/)
requires publicly accessible, up-to-date FLOSS source, a FLOSS build chain and
useful, maintained software. Its maturity rule is **six months of active public
development**, with exceptions including proven users, maintainers of other
F-Droid apps and event-specific apps. Private development is not public history.
Present real beta-user evidence to maintainers and ask whether an exception
applies; do not assume it or promise admission. This is preparation guidance,
not legal advice or an F-Droid approval.

Review licences, bundled assets, permissions and every release dependency. Keep
manual logging and local export useful without Moon+ or Goodreads. Goodreads is
a proprietary service promoted by optional CSV export/browser links, so the draft
proposes **NonFreeNet**. Moon+ Reader Pro is proprietary, but manual entry works
without it installed: discuss **NonFreeDep**, and potentially **NonFreeAdd**, with
maintainers instead of falsely declaring a mandatory dependency or concealing the
integration. Review **TetheredNet** if applicable to fixed online integrations.
Anti-feature labels are disclosures, not automatic rejection or approval; see the
[official definitions](https://f-droid.org/docs/Anti-Features/).

Privacy disclosures must match the APK: private on-device journal; no app-held
Goodreads login; optional queries to Open Library and covers from Open
Library/Internet Archive; browser providers chosen by the user. CSV upload is
manual. Never use another application's API credentials or bypass challenges.

## Build recipe blockers and intended sequence

The [metadata reference](https://f-droid.org/docs/Build_Metadata_Reference/)
defines `sudo`, `init`, `prebuild`, `build`, `ndk`, `srclibs` and manual `output`
builds. Compilation belongs in `build`, not `prebuild`; do not build an AAR early
and then hide it from the source scanner. No scanner exceptions are proposed.

The candidate uses a **manual root build**, explicit `:app:assembleRelease`, and
output `android/app/build/outputs/apk/release/app-release-unsigned.apk`.
`settings.gradle.kts` maps `:app` to `android/app` alongside `:core`. This avoids
assuming that an app-directory checkout or F-Droid's default output discovery
will recognise the root settings/module mapping. Module/version extraction and
the raw-build Gradle launcher still need verification with fdroidserver.

Toolchain read from the repository: Gradle 8.13; AGP 8.13.2; Kotlin 2.2.21;
JDK 21; compile/min/target SDK 36; build-tools 36.0.0; NDK 28.2.13676358.
Go 1.26.5 is the intended compiler. The native script targets Android native API
35 and builds ARM64 and x86-64; Java's min/target SDK remain 36.

Before enabling the recipe:

1. Provision the worker's free JDK/SDK/build-tools/NDK and bootstrap Go compiler.
   `ndk: 28.2.13676358` requests the NDK through F-Droid; `$$SDK$$` and `$$NDK$$`
   supply worker paths, not a guessed developer installation.
2. The existing fdroiddata `srclibs/go.yml` points to upstream Go. Its
   `go1.26.5` tag resolved by `git ls-remote` to
   `c19862e5f8415b4f24b189d065ed739517c548ba`; the draft pins that commit.
   Source compilation is sketched in `build`. Confirm the Debian bootstrap is
   recent enough and that its actual path is `/usr/lib/go` on the worker.
   No unverified tarball hash or prebuilt Go download has been invented.
3. **Unresolved:** acquire all Go module source archives, metadata and checksums,
   including transitive dependencies of pinned gomobile/gobind, before an offline
   build. `scripts/build-receiver.sh` otherwise invokes `go install` on demand.
   Downloading the receiver's direct modules alone does not establish that the
   tools' separate module graphs are available. Do not build those tools in
   prebuild just to warm a binary cache. Agree a source-fetching route and checksum
   verification with maintainers; do not rely on this machine's Go cache.
4. **Unresolved:** provision Gradle 8.13 and all Android/Gradle dependencies for
   this manual-build route before offline compilation. A bare `gradle --offline`
   command does not install them. Confirm worker launcher/version selection and
   clean dependency resolution rather than relying on an existing Gradle cache.
5. Build Go, gomobile/gobind and receiver JNI from reviewed source, then the
   unsigned release APK. The illustrative build disables Go network/toolchain
   downloads and requests Gradle offline mode; these flags are not evidence that
   source provisioning or a network-isolated build succeeds.

The draft remains `disable: 'Draft: ...'` and has an intentional failing `init`
guard. It is **not buildable as supplied**, even if a disabled build is forced.
Replace the guard with verified provisioning only in an isolated test copy;
retain the committed disable reason until a real worker build is verified.
The source policy currently allows some trusted prebuilt FLOSS toolchains, but
that is not blanket approval of arbitrary binaries; this draft pursues source Go.

For comparison, the current official
[Syncthing-Fork recipe](https://gitlab.com/fdroid/fdroiddata/-/blob/master/metadata/com.github.catfriend1.syncthingfork.yml)
provisions Debian Go explicitly. Its application, versions and build graph differ;
it does not prove that MoonToShelf's newer Go/gomobile requirements are satisfied.
The [Go srclib](https://gitlab.com/fdroid/fdroiddata/-/blob/master/srclibs/go.yml)
was fetched directly; guessed `golang.yml`/`Go.yml` names returned 404.

## Signing and migration

Choose **standard F-Droid signing** for this submission: build an unsigned release
and let F-Droid sign its distribution. This is not a reproducible upstream-signed
APK workflow, and no production key or signing service is created by this choice.
Do not publish a development private key or add local debug-key configuration to
source. Independently matching rebuilt APKs remains a separate, unproven result.

The existing private beta uses a development certificate. Android cannot normally
update it in place with a differently signed F-Droid APK. Do not tell testers to
uninstall, clear data or switch channels until the migration is proven:

- Export a **private full-library JSON backup**, not the old Goodreads CSV or
  reading-log summary; these are not full backups.
- Prove a complete restore into a fresh install under the different signing key,
  checking library/history/audit preservation and failure handling.
- Backup/restore passed seven persistence regressions, eight UI regressions and
  activity-recreation coverage in the full 103-test Android suite. Nine receiver/
  backup tests also passed directly against the actual non-debuggable beta APK.
  These are not evidence of a completed F-Droid worker build.
- A manual emulator migration exported a synthetic library through Android SAF,
  replaced the app with a locally built release signed by a different ephemeral
  test key, restored through SAF, and re-exported. Both JSON files were byte-for-
  byte identical (703 bytes). Android rejected the differently signed in-place
  update as expected. This is a signing-migration test, not an official F-Droid APK.
- Exclude receiver credentials from the portable backup. Regenerate them on the
  destination installation and reconfigure Moon+'s WebDAV endpoint/password.
- Warn that exported backups are sensitive; verify recovery before any destructive
  change, and keep the original installation/data until a safe plan is agreed.

## Submission checklist

- [x] Approved name, application ID, publisher and GPL-3.0-or-later declaration.
- [x] Initial beta source pushed; public-source publication approved and performed.
- [x] Text metadata and deliberately disabled local recipe drafted.
- [x] Reviewed history for private artefacts/credentials; public visibility verified.
- [x] Verify backup/restore migration across a simulated signing-key change.
- [ ] Recheck real Moon+ receiver setup after the eventual official channel switch.
- [ ] Verify candidate APK, version/code, supported ABIs, native alignment,
      permissions, runtime behaviour and dependency licences; update changelog.
- [x] Supply rendered actual icon and privacy-reviewed screenshots.
- [ ] Prepare and verify the candidate release tag; source is already public.
- [ ] Resolve maturity exception and anti-feature classification with maintainers.
- [ ] Finish clean-worker source/toolchain/dependency provisioning above.
- [ ] In a separate fdroiddata checkout, run `fdroid readmeta`, `fdroid lint` and
      `fdroid rewritemeta` for `za.co.raithlin.moontoshelf`; review every change.
      Test the enabled copy with `fdroid build --server` and record the environment,
      complete logs, unsigned APK version and scanner results. A disabled/skipped
      build is not a successful build. Do not install tools globally without approval.
- [ ] Retain the disable guard in this repository until worker evidence supports
      replacing it; no claim of a reproducible APK without independent comparison.
- [ ] Obtain explicit permission for any remote fdroiddata fork/push or GitLab MR.
      Follow the [submission guide](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/),
      then answer maintainers' review questions. Submission is not acceptance.

## Verification limits and references

Checked on **1 January 2027** against the official pages linked above and
[metadata/graphics requirements](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/).
Fastlane's tooling is not required: these are source text files. Limits checked
locally are title 50 characters, short description 80, full description 4,000 and
version-code changelog 500. Keep this metadata at the documented repository-root
path. Do not put screenshots in fdroiddata itself.

The configured extraction backend was search-only; direct official HTTPS reads
succeeded. Local Python/PyYAML checks can verify YAML syntax, paths, draft guards,
shell syntax and text lengths, **not** fdroidserver schema/build acceptance.
Installed fdroidserver 2.4.6 in an isolated scratch environment. `fdroid readmeta`
and `fdroid lint` passed against the candidate using current official fdroiddata
category/anti-feature configuration. A reformatted scratch copy also passed
format checking. The initial empty configuration failed category/anti-feature
validation; using the real definitions fixed that rather than weakening labels.
Docker is absent and Podman exists, but no F-Droid worker build or independent APK
rebuild comparison has run. See [HANDOVER.md](HANDOVER.md) for runtime evidence.
