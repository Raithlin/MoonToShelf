# F-Droid-first distribution

## Approved decisions

Publisher/trading name: **Metcalfe Software**. Steve currently operates as a
sole proprietor; do not describe this as an incorporated company or assume
eligibility for any future organisation-account registration. The app name is
still MoonToShelf, and its approved description is unchanged. No company account
or signing identity is created merely by recording the publisher.

- Distribute the Android app free through F-Droid first.
- GPL-3.0-or-later for original project code and documentation, selected by Steve.
- No Google Play account, billing SDK, licence check or paid flavour now.
- A later Play release is optional and requires a separate decision.
- Each person's library and reading record live on their own device; no
  external WebDAV server or application backend is required.
- Optional user-configured upstream WebDAV passthrough must preserve existing
  cross-device sync. This is not an obligatory backend; local-only mode remains.
  See WEBDAV-PASSTHROUGH.md. Forwarding is not yet implemented.
- Goodreads upload remains a manual CSV import. Do not embed credentials or
  automate a live Goodreads mutation.
- Keep Git local until Steve explicitly authorises publication. Agreeing the
  distribution target is not permission to push or submit anything remotely.

Steve selected **MoonToShelf** for the app and repository, with the exact
description **From Moon+ Reader to your GoodReads shelf**. Naming is settled.
Private repository `Raithlin/MoonToShelf` was authorised and created, with no
source/history pushed. Public visibility and F-Droid submission are separate
future decisions. Foundation application ID: za.co.raithlin.moontoshelf.
No production signing identity is selected. The private tester beta uses the
existing development certificate but is non-debuggable; this is separate from
F-Droid release signing. Official inclusion still requires public source.

The Ruby archive is local-only and excluded by /archive/ in .gitignore. It must
not be force-added or pushed. Fresh app-source checkouts do not require it.

## What exists now

- A Ruby/SQLite workflow prototype archived at archive/ruby-prototype/ and a
  separate on-device Go WebDAV probe. No Ruby application remains active at root.
- One real Moon+ Reader Pro 11 position upload to a receiver on the same phone,
  accepted by the strict position parser. No external sync server was involved.
- Project licence, preserved third-party fixture notices and a dependency
  licence inventory for the current prototypes.

The native Kotlin/Compose foundation now builds a debug APK with SQLite,
EPUB metadata inspection, settings and a source-built Go WebDAV foreground
service. Thirty-four JVM tests and eighty-seven offline Android-17 emulator tests
passed. See ANDROID-FOUNDATION.md for exact evidence and limits. There is no
F-Droid submission or verified release/reproducible build. Long-term service
endurance and native-app Moon+ integration remain unverified. The
interrupted Ruby EPUB tests remain Red inside the reference archive. They are
not the active application's suite; do not conceal them or call them passing.
See HANDOVER.md for exact implementation status.

## Design constraints for the Android implementation

1. Keep the core app and dependency/tooling graph FLOSS. Do not add proprietary
   Play Services, Firebase, advertising or analytics SDKs. No account or remote
   licence check for local reading logs and export.
2. Make local logging and export useful without requiring Moon+ to be installed;
   Moon+ capture and Goodreads-format export are integrations. Be explicit about
   the actual dependency on proprietary applications/services rather than
   disguising it for review.
3. Review F-Droid's NonFreeDep/NonFreeNet anti-feature classification honestly
   with maintainers. Such classifications are not automatically a rejection,
   but licence choice alone does not establish eligibility or acceptance.
4. Use established WebDAV and ZIP/XML libraries. The ADB shell receiver proves
   a transport path, not a standalone app's permissions or service lifecycle.
   Build any native library from published source; do not embed the probe ELF.
5. Preserve separate observation, receipt-time and user-confirmed date fields.
   Completed may be preselected in the UI but must require confirmation.
6. Store books/observations privately; let users choose EPUBs and CSV destinations
   using Android's file picker. Do not package personal books or device captures.
7. Pin build tools/dependencies and document a command-line build using a free
   JDK. Prove the intended release can be rebuilt; no claim of reproducibility
   until independently built APKs are compared successfully.

## Signing and future channel choice

Prefer reproducible upstream-signed APKs if feasible, so F-Droid can verify
against published source and reuse the developer's signature. This is a target,
not a proven build feature or a mandatory F-Droid admission condition.

If F-Droid signs with its own key, do not promise that users can seamlessly
replace that installation with a later Play build. Agree the application ID,
signing strategy and library export/restore path before distributing releases.
Keep private signing material outside Git and diagnostic output. No signing key
has been created or requested as part of this setup.

## Release gates

- [x] F-Droid first; Play deferred.
- [x] Owner-approved GPL-3.0-or-later declaration and full licence text.
- [x] Existing fixture provenance preserved; prototype dependency inventory.
- [x] Final app name and foundation application ID recorded.
- [ ] Tested standalone Android app, including on-device receiver lifecycle.
- [ ] Release dependency, asset and permission review.
- [ ] Pinned command-line APK build and independent rebuild comparison.
- [ ] Agreed signing identity and recovery/backup procedure.
- [ ] Explicit permission to publish the source repository, then actual public
      source and tagged release (required before official inclusion).
- [ ] Honest store descriptions, icon, actual screenshots and changelog for the
      real APK; no fabricated release versions or product claims.
- [ ] Real fdroiddata build recipe referencing that repository/tag, validated
      with fdroid lint/build against the actual APK.
- [ ] Inclusion request and maintainer review; acceptance is not guaranteed.

## Primary references checked

- https://f-droid.org/docs/Inclusion_Policy/
- https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/
- https://f-droid.org/docs/Reproducible_Builds/
- https://f-droid.org/docs/Anti-Features/
- https://www.gnu.org/licenses/gpl-howto.html

These are distribution requirements and decisions, not evidence of a completed
APK or an approval from F-Droid. Recheck the current policies before submission.
