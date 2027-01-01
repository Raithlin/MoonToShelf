# Beta testing MoonToShelf

This guide covers the **0.2.0-beta.2** tester package (version code 10).
The APK has been built and verified locally. Obtain the package directly from
the maintainer; it is not a public hosted release or an F-Droid submission.

The most useful checks are receiving a Moon+ upload, choosing an edition,
confirming your reading record and producing a valid CSV. A live Goodreads import
is optional and is not required to report a useful beta result.

## Before installing

- Use Android 16 / API 36 or newer. The APK includes ARM64 and x86-64;
  ARM64 is the primary physical-phone test target.
- Moon+ Reader Pro 11 has been tested. Moon+ version 10 remains unverified.
- Keep anything irreplaceable elsewhere. Use **Export library backup** for a
  restorable journal snapshot; the reading-log CSV is only a summary.
- If Moon+ already uses WebDAV for cross-device sync, record your existing setup
  privately before changing it. MoonToShelf occupies that destination and does
  **not** forward uploads upstream. Do not switch expecting existing sync to carry on.
- Do not share receiver passwords, signing material or private library data.

No Calibre installation, external WebDAV server or MoonToShelf account is needed.
Journal and export work locally; catalogue searches and covers require a network.

## Package and installation

The private hand-off directory is
`dist/moontoshelf-0.2.0-beta.2/`, containing:

| File | Purpose |
| --- | --- |
| `MoonToShelf-0.2.0-beta.2.apk` | Android installer |
| `corresponding-source.zip` | Corresponding source supplied with the beta |
| `TESTING.md` | Tester instructions supplied with the package |
| `SHA256SUMS` | Checksums for the supplied files |

These are private, ignored build outputs, not files promised in a public release.
Obtain them directly from the maintainer through the agreed private channel.

1. Compare the files with the supplied checksums. On Linux, from the package
   directory, run:

   ```sh
   sha256sum -c SHA256SUMS
   ```

   Each listed file should report `OK`. Stop if a checksum does not match and ask
   for a fresh package. Checksums detect changed files; they do not establish that
   an unknown sender is trustworthy.
2. Transfer the APK to the device and open it. If Android asks, decide whether to
   allow installation from the particular app opening the APK. Do not bypass a
   warning or device policy you do not understand.
3. Approve installation and open MoonToShelf. Check the version shown by Android's
   app information against the package version.

The beta is **non-debuggable and release-like**, signed with the
existing development key. This is not the final production/F-Droid signing
identity, an independently reproduced build or F-Droid acceptance. The actual
APK's signing identity and non-debuggable status have been verified.

### Existing installations and updates

Install over an existing MoonToShelf installation rather than removing it. The
same application ID and matching signing certificate are required for an in-place
update. If Android rejects the update, stop and send the error text to the
maintainer. **Do not uninstall, clear storage or reset the library to fix it.**

A future production signing change may require an agreed migration; seamless
updates to a final distribution channel are not promised. Restart the receiver
manually after an update and check that your existing records remain present.

## First-use checklist

### 1. Start the local receiver

Open Settings through the receiver indicator and enable **Local receiver**.
Allow the notification permission when asked: the receiver requires a visible
foreground-service notification. The journal remains usable if you decline,
but capture cannot start through that permission flow.

Check that the indicator says **Running** and that the ongoing receiver
notification is visible. Closing the app's UI is not the same as stopping the
receiver. You can stop it explicitly through its controls or notification.

### 2. Configure Moon+ Reader Pro

In MoonToShelf Settings:

- Choose **Copy endpoint**.
- Note the displayed **Receiver username**.
- Choose **Copy receiver password** only when ready to paste it into Moon+.
  The generated password is not displayed in the app. Do not put it in feedback.

In Moon+ Reader Pro, open its reading-position sync settings, choose the WebDAV
option and enter those endpoint and credential values. Menu wording can differ
by Moon+ version.

Use the app's endpoint in this form:

```text
http://127.0.0.1:<port>/dav
```

`<port>` means the actual port shown in Settings, not text to paste literally.
Use `/dav` without a trailing slash. This is a same-device loopback address: do
not replace it with another device's address or expect it to work cross-device.
Use HTTP as supplied for this local receiver, not an invented HTTPS URL.

### 3. Receive a book observation

Open a book in Moon+, then leave the reader to trigger its position sync. Return
to MoonToShelf and check that the receipt count increases and a journal record
appears. Note the count before and after if reporting a problem.

A received upload proves receipt, not meaningful reading. Opening a book, 100%
progress, a Moon+ file identifier and the upload time must not automatically
become a start date or completed status. Unknown position formats may be retained
without a numeric progress interpretation.

### 4. Confirm the start date

Expand the book's **Actions** if needed. Check the suggested start date, edit it
if necessary and choose **Start reading** only if you really started the book.
The first received upload supplies a labelled date suggestion; it is not a
trusted reading-event timestamp. Later uploads should not reset a date you edited.

Starting another book may propose review of the previous one. That proposal does
not mean you finished it.

### 5. Check the edition

A missing ISBN has a visible cue and initially expanded Actions. Choose **Find
edition** to search Open Library in the app:

1. Check the title/author search terms.
2. Choose a work, then inspect its actual editions. Compare publisher, format,
   publication date and other available details with your copy.
3. If the edition has several distinct ISBNs, choose one explicitly.
4. Choose **Use ISBN** only for the edition you intend to record.

A successful save imports that edition's title, available author and chosen ISBN,
then closes Actions. If catalogue author data is unavailable, the existing author
is retained. The sync filename, series and reading history remain unchanged.
Failed saves should not close Actions as though they succeeded. A valid ISBN
checksum alone does not prove that an edition is correct.

Catalogue records and covers can be missing or wrong. Use **Edit details /
edition** to enter information you have checked, or leave the ISBN unresolved.
The separate **Search Goodreads in browser** action opens a search through your
chosen browser/provider; it does not automatically extract or save an ISBN.
Do not bypass a login or bot challenge.

### 6. Confirm status and dates

When a book needs review, check the **Needs review** count and confirmation cue.
Choose the actual status and confirm it. Completed may be preselected, but must
not be saved merely by opening the controls or selecting a radio option. Paused,
did not finish and still reading are alternatives.

Use **Correct status / dates** for an existing mistake. Check the dates before
confirming; choosing Not started clears current reading dates, though local audit
history is retained. Metadata selection alone must not confirm reading status.

### 7. Export and inspect a CSV

Choose **Export Goodreads CSV** and save through Android's file picker. Open the
result in a text editor or spreadsheet and check the intended books, ISBNs,
statuses and dates before considering an upload. A missing ISBN excludes that
book from Goodreads export; duplicate canonical ISBNs can also prevent export.
Resolving an edition is not a guarantee that every record is exportable.

You may then use Goodreads' own manual CSV import if you choose. MoonToShelf does
not sign in, store Goodreads credentials or upload anything for you. A tester
reported an accepted import without changes to prior items, but Goodreads controls
its importer. Do not treat that report as a guarantee about ratings, reviews,
custom shelves, repeated imports or reading history. Do not perform a live import
unless you are comfortable with the intended changes to your own account.

For beta feedback, a valid generated CSV is the app-side result to check;
Goodreads' importer behaviour is outside MoonToShelf's control, not a requirement
to complete the beta checks. **Export reading log** produces a local summary,
not a full database, audit-history backup or restore package.

## Back up before changing installation channels

Update the old beta in place to this migration-enabled build; do not uninstall
first. Finish any Moon+ upload, stop the receiver, then choose **Export library
backup**. Save the JSON outside private app storage and wait for **Library backup
saved and verified**. Keep that file private: it contains book identities,
metadata, observations, reading decisions and correction audits in plaintext.

Only after confirming that backup is available should you replace an installation
when its signing key changes. In the new installation, leave the receiver stopped
and the library empty, choose **Restore library backup**, confirm and select the
JSON. Restore does not merge or overwrite a library. Check the restored books,
statuses and dates, then reconfigure Moon+ using the new receiver credentials.

The backup does not contain EPUBs, original WebDAV files, settings or credentials.
It is limited to 16 MiB and rejects malformed or unsupported data atomically. A
failure is not a reason to clear other data. Keep the backup until recovery and
subsequent uploads are checked. Neither CSV export is a migration backup.

## Known limits

- No upstream WebDAV forwarding, remote read-through or retained cross-device
  sync route. Upstream settings are inactive drafts.
- No automatic start at boot or restart after process death. Restart manually
  after these events or an app update. OEM battery restrictions, Doze and
  long-running capture endurance remain unproven.
- Backup restore requires an empty library; there is no merge or cloud restore.
  Do not uninstall or clear data as routine troubleshooting.
- Progress and receipt order do not establish a chronology of reading events.
  Complete repeated-reading-cycle support remains unfinished.
- Moon+ version 10, other device vendors and broad real-device endurance have
  not been verified. Successful emulator tests do not establish those results.
- No F-Droid submission, acceptance or independent reproducible-build claim.

## Privacy during testing

Books, observations and decisions are stored in private on-device SQLite, not
an encrypted database. Receiver credentials are encrypted using Android Keystore.
Android cloud backup and device-transfer copying are disabled. There is no
analytics and no app-held Goodreads login.

Choosing native edition lookup sends your title/author query to Open Library.
Cover requests use Open Library and its Internet Archive cover storage. Separate
browser searches send the chosen terms to the selected provider. Reading history,
sync filenames and receiver credentials are not part of those lookup requests.
You choose where exported CSV and private JSON backups are saved and whether
they leave the device. Do not attach a real library backup to a public issue.

## Report a problem

Send feedback privately to the maintainer, including:

- MoonToShelf version and whether this was a fresh install or in-place update.
- Android version, device model and Moon+ Reader/Pro version.
- Steps to reproduce, expected result and actual result.
- Exact error text, receiver state and receipt-count change where relevant.
- Whether the problem survives closing and reopening the UI or manually
  restarting the receiver; do not reset app data to test this.

Use a non-private sample book where possible. Do not attach passwords, books,
a private database, raw captures or reading history by default. Redact screenshots
and logs, and share private material only with explicit consent after agreeing
what is needed. Stop at a signing mismatch, installation policy restriction or
unexpected data change and ask before trying destructive fixes.

## Building the tester APK

Developers should follow the toolchain and local signing setup in
[Android foundation](ANDROID-FOUNDATION.md), then run from the repository root:

```sh
./gradlew :app:assembleBeta
```

Expected build output: `android/app/build/outputs/apk/beta/app-beta.apk`.
The maintainer must verify version `0.2.0-beta.2`, version code `10`, both target
architectures, non-debuggable status and the expected development certificate on
the built APK before assembling the private hand-off package. This guide does
not substitute for those checks. See [F-Droid preparation](F-DROID.md) for the
separate future distribution requirements and [licence scope](../LICENSE.md),
[GPL text](../COPYING) and [third-party notices](../THIRD_PARTY_NOTICES.md).
