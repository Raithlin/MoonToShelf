# MoonToShelf

> From Moon+ Reader to your GoodReads shelf

MoonToShelf keeps a private reading journal on your Android device and prepares
CSV files for you to upload to Goodreads. It receives Moon+ Reader sync uploads
on the same device; no Calibre installation or app backend is needed.

- Capture Moon+ sync uploads through a local receiver you start yourself.
- Confirm reading dates and statuses rather than infer them from opening a book
  or reaching a progress percentage.
- Find an edition through Open Library, check its details and choose its ISBN.
- Export a Goodreads CSV or a local reading-log summary when you choose.

Published by **Metcalfe Software**.
Original project code and documentation are **GPL-3.0-or-later**.

## Install the beta

**0.2.0-beta.2** (version code 10) is a tester build, not an F-Droid release.
Get the tester package directly from the maintainer; there is no public release
download. The package includes the APK, source, instructions and checksums.

You need **Android 16 / API 36 or newer**. The universal APK includes
ARM64 and x86-64; physical-phone testing has used ARM64. Moon+ Reader Pro 11 has
been tested; version 10 remains unverified.

Check the supplied `SHA256SUMS`, open `MoonToShelf-0.2.0-beta.2.apk` on your
device and approve Android's installer only if you trust the source. See the
[tester guide](docs/BETA-TESTING.md) for installation, updates and checks.

The beta is non-debuggable and release-like, but signed with the
existing development key, **not a final production or F-Droid identity**. A later
signing change may need a migration. Do not uninstall or clear app data to work
around an update problem: full backup and restore are not available yet.

## First use

**Before changing Moon+ settings:** MoonToShelf uses its WebDAV sync destination.
Upstream forwarding is not implemented, so an existing cross-device sync route
will not be retained through this app.

1. Open MoonToShelf's Settings, start the local receiver and allow its notification.
2. Copy the endpoint and receiver password from Settings, and note the displayed
   username. Configure Moon+ Reader Pro's WebDAV destination with those values.
   The endpoint is `http://127.0.0.1:<port>/dav`, with no trailing slash; use the
   actual port shown by the app.
3. Read a book in Moon+, leave the reader to trigger sync, then check MoonToShelf's
   receipt count and journal record.
4. Check the suggested start date and choose **Start reading** only when it is
   correct. First receipt is a suggestion, not evidence of when you began reading.
5. Under **Actions → Find edition**, check the edition and choose **Use ISBN**.
   Review and confirm reading status separately.
6. Choose **Export Goodreads CSV**, inspect the file and upload it to Goodreads
   yourself if you want to. MoonToShelf neither signs in nor uploads for you.

Follow the [full first-use checklist](docs/BETA-TESTING.md#first-use-checklist)
for expected results and safe ways to report a problem.

## Common workflows

| What you want to do | Where to start |
| --- | --- |
| Check or restart capture | Receiver indicator → Settings → Local receiver |
| Resolve a missing ISBN | Book → Actions → Find edition; check publisher, format and date |
| Correct a title, edition or series | Book → Actions → Edit details / edition |
| Confirm or correct reading history | Book's reading controls or Actions → Correct status / dates |
| Prepare a manual Goodreads import | Export Goodreads CSV |
| Save a library summary | Export reading log; this is not a full backup |
| Report a beta problem | [Feedback checklist](docs/BETA-TESTING.md#report-a-problem) |

## Limits and privacy

The receiver does not automatically restart after reboot, process death or an
app update. Start it yourself when needed. Long-running capture under OEM battery
restrictions remains unproven. Upstream settings are inactive drafts.

Books, observations and confirmed decisions stay in private on-device SQLite.
Receiver credentials are encrypted with Android Keystore; the database itself
is not encrypted. Android cloud backup and device-transfer copying are disabled.
There is no analytics or app-held Goodreads login. Optional edition searches
send your chosen query to Open Library; covers use Open Library/Internet Archive.
Separate browser searches go to the provider you choose.

A tester has reported a successful Goodreads import without changes to prior
items. That is not a guarantee about Goodreads' importer: inspect each CSV and
choose any live import yourself. See the [beta limits](docs/BETA-TESTING.md#known-limits)
for details.

## Development and documentation

For the beta build, with the toolchain and local signing configuration described
in the [Android foundation guide](docs/ANDROID-FOUNDATION.md):

```sh
./gradlew :app:assembleBeta
```

Build output: `android/app/build/outputs/apk/beta/app-beta.apk`. To prepare a
tester bundle from a clean, committed checkout after building and verification:

```sh
python scripts/package-beta.py
```

The bundle appears under `dist/moontoshelf-0.2.0-beta.2/`. Build output, signing
material and private data stay out of Git. The source repository is public.
F-Droid Request for Packaging **#5222** is submitted and open. The build recipe
remains disabled pending clean-worker verification; this is not catalogue inclusion.

### Moving from the beta to F-Droid

Before replacing the beta, use **Export library backup**, not CSV export. Save the
private JSON outside app storage and wait for the saved-and-verified confirmation.
The new installation can **Restore library backup** into an empty library with
the receiver stopped. Reconfigure Moon+ with the new receiver credentials after
restoring. See the [migration instructions](docs/LIBRARY-BACKUP.md).

- [Beta testing](docs/BETA-TESTING.md) — installation, first use, checks and feedback
- [Android foundation](docs/ANDROID-FOUNDATION.md) — architecture, toolchain and test evidence
- [Handover](docs/HANDOVER.md) — detailed implementation evidence and outstanding work
- [WebDAV forwarding requirements](docs/WEBDAV-PASSTHROUGH.md) — planned, not implemented
- [F-Droid preparation](docs/F-DROID.md) — future distribution requirements, not submission or acceptance

[Licence scope](LICENSE.md) · [GPL text](COPYING) ·
[Third-party notices](THIRD_PARTY_NOTICES.md). Licences and privacy information
are also available in the app's Settings.
