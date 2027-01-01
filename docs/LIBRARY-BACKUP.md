# Moving a library between signing identities

Use **Library backup**, not either CSV export. A CSV is a report for people or
Goodreads; it cannot restore the app's full history.

## Before replacing the beta

1. Install the migration-enabled **0.2.0-beta.2 or later** over the existing beta,
   using the same development signing identity. **Do not uninstall or clear data.**
   If Android refuses the update, stop and ask for the matching build.
2. Let Moon+ send any final position update, then stop MoonToShelf's receiver.
3. Choose **Export library backup**. Save the JSON in Downloads, another folder
   outside the app's private storage, or a document provider you trust.
4. Wait for **Library backup saved and verified**. The app reopens the destination
   and checks that its contents match the prepared snapshot. If verification fails,
   export again; do not replace the installation based on an incomplete file.
5. Check the file is accessible in your file manager. Keep a second private copy
   if the library matters to you. Keep the backup until the new library is checked.

The backup contains book identities and metadata, reading decisions, dates,
observations and correction audit history. It is **unencrypted private JSON**:
book titles, filenames and reading history are personal information. Do not
attach a real library backup to a public issue or send it as a routine diagnostic.

It does **not** contain EPUBs, original WebDAV files, receiver credentials,
Android Keystore material or settings. Keep books in Moon+ or their original
storage; this file is a journal backup, not an ebook-library archive. It is a
snapshot at export time, not continuous synchronisation. Backups are limited to
16 MiB; an oversized or unsupported backup is an error, not a reason to uninstall.

## After the official F-Droid build is available

F-Droid inclusion and build verification are separate work; these instructions do
not establish that a store build has been published.

1. Confirm the verified JSON is saved outside app storage before any uninstall.
   If a different signing key requires replacing the beta, only then uninstall it
   and install the official F-Droid build. Do not bypass Android's signature checks.
2. Leave the new receiver stopped and the new library empty.
3. Choose **Restore library backup**, confirm, then select your JSON file.
   Restore refuses a non-empty library; it does not merge or overwrite entries.
4. Check the books, metadata, reading statuses and dates against what you exported.
5. Set up the new receiver and copy its new credentials into Moon+'s WebDAV
   configuration. Credentials are intentionally regenerated rather than exported.
6. Start the receiver and check a subsequent Moon+ upload. Keep the backup until
   you are satisfied the restored library and receipt flow are working.

Restore is atomic: malformed, unsupported or inconsistent input must not leave a
partly restored library. Restoring history does not turn receipts or book progress
into new reading events. If restore fails, keep the original JSON and do not clear
other data to try to make it fit.
