# Handover — 30 December 2026

## GitHub Actions CI — 2 January 2027

Steve confirmed PRs #2 and #3 merged; GitHub verifies both MERGED and main is
d7dca1a. CI is being added on isolated branch ci/github-actions, based on that
security-hardened source. It covers repository/Python/workflow checks, native
race tests/vet and Android JVM/lint/both-ABI builds plus API-36 instrumentation.
No signing secrets, APK publication, live catalogue tests or branch-rule changes.
Observed Red for the absent workflow; 12 Python tests, hygiene and actionlint
pass locally. Actual hosted-run verification is still pending; see [CI](CI.md).

PR #4 is open. Initial hosted run 53212928856 passed Go race tests/vet but the
repository job failed because TMPDIR was unset. Independent review found that
the runner's pre-existing ANDROID_NDK_HOME could override the installed pin.
Both configuration defects were reproduced with failing policy regressions and
fixed explicitly; full hosted verification of the updated head remains pending.

Hosted run 53213481987 then passed repository/native jobs, Android JVM tests,
lint and both-ABI builds. Instrumentation ran 108 tests and found one failure:
EditionPickerUiTest line 120 looked up an uncomposed lazy-list Next page item
before scrolling. Added a deterministic 21-work-page regression that reproduced
the same failure on a fresh scratch-only emulator, then changed both work/edition
pagination actions to scroll the list to the matching node before querying it.
All eight edition-picker tests now pass locally on API 37, preserving offsets,
back navigation and no-write assertions; no production code or CI exclusions
changed. The hosted API-36 full-suite rerun remains the completion gate.

## Security hardening — 2 January 2027

Security-review fixes were subsequently published and merged by Steve in PR #3
at d7dca1a. No physical-phone installation or new tester release was performed
by this CI task. Preserve the unrelated untracked file and other worktrees.

- Receiver bodies are bounded before DAV parsing, including chunked non-PUT XML:
  4096 bytes for position PUT, 4 MiB for other PUTs and 64 KiB for non-PUT requests.
  At most 16 authenticated requests are admitted before body buffering (503 on
  overload); filesystem operations and admission are serialised.
- Receiver DAV data and durable receipts share a 64 MiB logical-byte / 4096-entry
  quota, checked before mutation and rescanned across restarts. COPY trees and
  failed-upload receipts count; DELETE remains available. Quota rejection is 507;
  existing receipts/history are not automatically pruned. Logical accounting does
  not include filesystem block/metadata overhead or the separate SQLite library.
  Overwrites/COPY may be conservatively over-reserved. A dedicated, sticky
  storage-limit warning replaces misleading retry advice in the Android service.
- Backup grammar preflight validates schema shapes, cumulative rows, key/text
  limits and primitive types before whole-document JSON decoding. Exhausted
  Long.MAX_VALUE book versions are rejected. Backup format/schema are unchanged.
- Independent review confirmed the four original controls and found an additional
  retained WebDAV-lock memory gap. The lock wrapper now caps retained/temporary
  locks at 128, owner XML at 4096 bytes and lifetime/refreshes at five minutes.
  LOCK responses advertise the bounded timeout. LOCK→DELETE without UNLOCK is
  regression-tested; full capacity returns 423 until unlock/expiry/restart.
  Final independent source/test review approved the lock fix and Android warning
  mapping with no remaining blockers in the reviewed changes.

Observed Red/Green regressions cover receiver limits, backup preflight/version
validation and storage-warning prioritisation. Go race tests/vet/module integrity
verification, 40 core tests, Android beta unit tests/lint/assembly and repository
hygiene passed. The final source rebuilt JNI, debug/test APKs and beta APK; 23
focused Android tests passed on isolated API-37 emulator-5580, including actual
JNI service transport/stop/restart and backup/persistence/recreation/UI checks.
No real library was used. These checks are
not heap profiling, physical-device endurance testing, a dependency-advisory
clearance, a new distributed beta or F-Droid build/acceptance.

## Native Android foundation — 31 December 2026

### F-Droid preparation and library migration — in progress

Scanner follow-up: the bot scanned 3df99cd/code 9 before Fastlane metadata was
published. Tag beta.2/code 10 contains it. The wrapper JAR/version mismatch is
real and fixed on the isolated fix/fdroid-wrapper-checksum branch, with observed
Red/Green checksum regression, nine passing Python tests, repository hygiene,
and successful isolated core tests/unsigned release assembly. No tag was moved,
recipe guard removed, or existing tester bundle replaced. See
[scanner evidence](F-DROID-SCANNER.md). Independent provenance investigation
traces OpenCensus to AGP's UTP core/launcher and OpenTelemetry to Kotlin's
Swift-export worker. Neither namespace is in releaseRuntimeClasspath or the
existing beta.2 APK's parsed DEX type descriptors. This is not a scan of the old
code-9 APK, general security certification, or F-Droid worker acceptance.

Concurrent app/receiver edits in the original worktree were excluded from this
fix and its isolated build. Preserve them and the unrelated untracked filename.

Independent wrapper review approved with no blockers. Its suggested test
improvement was applied: assert the active distributionUrl exactly rather than
matching a substring that could occur in a comment. The wrapper-only change is
ready for a normal PR; do not merge it or alter repository rules automatically.

Published beta.2 source commit a92545df84e45b604e7f761eb42f120d70075a60 and
annotated tag v0.2.0-beta.2; verified the remote branch/tag dereference match and
repository remains PUBLIC. GitHub accepted the owner push but warned that its
PR-required rule was bypassed. No rules/settings were changed. Subsequent updates
must use a PR rather than repeating owner direct pushes; this documentation update
is on docs/fdroid-rfp-5222 for that reason.

GitHub initially denied CreatePullRequest permission. Steve fixed that permission;
PR #1 was subsequently merged by Steve; local main was synced to e7fa638.
It contained documentation only. No CI checks were reported when opened.
The permission denial was not bypassed through another endpoint or
direct main push. Existing unrelated untracked file remains untouched.

Packaged beta.2 from a clean detached worktree at that exact commit, using the
already tested matching APK, without touching the unrelated untracked file in the
main working directory. Bundle is in dist/moontoshelf-0.2.0-beta.2/; all supplied
checksums and tester-ZIP integrity passed. Source tag is immutable; do not retag it
for documentation changes. The user-added packaging note on RFP #5222 was verified
visible. Source publication is now done; clean-worker build/review remains pending.

Request for Packaging #5222 has now been submitted by Steve and verified open at
https://gitlab.com/fdroid/rfp/-/work_items/5222 . Its packaging-status and maturity
caveats are visible; only author-notified is checked. No acceptance, worker build
or catalogue inclusion has occurred. GitLab is separate from the GitHub source;
the automation browser is not the user's desktop browser and has no login.

Independent migration code review found no blocking data-loss/privacy issue.
Its abandoned-snapshot retention finding was fixed: failed/cancelled preparation
and verification discard their private snapshots; startup pruning expires abandoned
snapshots older than seven days, preserving saved pending operation IDs. New core
pruning tests demonstrated Red/Green; core tests, beta lint/build and 17 focused
backup/UI/CSV-recreation tests then passed (2m09s). The prior full 103-test run and
real cross-signature SAF round-trip remain separately recorded below.

Incremental Goodreads export is explicitly deferred until the F-Droid work is
complete. Future design: changes-only by exact last successfully saved CSV row,
full-export/retry option, no checkpoint on failure/cancellation, no inference of
successful remote import; include checkpoints in the portable backup. Do not
clear the journal or mark every receipt/version bump as an exportable change.

Steve's newer funding commit 3df99cd is preserved. An unrelated untracked filename
containing escape characters is left untouched and excluded from the source commit.

Integrated verification now passed: 103 offline Android tests, core JVM tests,
beta/debug lint and beta assembly (4m54s). Behaviour-Red was observed with an
API-compatible repository stub and missing UI controls: round-trip and explicit
export tests failed for the intended reasons, then passed with implementation.
The four bounded UTF-8 input tests also have executed Red/Green evidence.
The actual non-debuggable beta passed nine receiver/backup persistence tests;
certificate matches the established development identity and 16-KiB alignment passes.

Built the unsigned release variant locally (1m09s). On the isolated emulator only,
exported a synthetic one-book/one-observation JSON through Android SAF, verified
it was present in Downloads, and confirmed Android rejects a different-key update.
Replaced the synthetic test installation with the release signed using a disposable
test-only key, restored via the real document picker, and re-exported via SAF.
Both 703-byte files have SHA256
656ed169117f89cf786091b4270df324375fdfa48831830e9658a0ef8591a56a;
cmp confirmed exact equality. Persistence regressions separately cover decision/
correction audit history, nullable fields, receipt order and rollback. No phone or
personal library was touched. Removed the ephemeral-key app and reinstalled the
normal development-signed beta on the test emulator. This is not an F-Droid worker
build or its production signing key.

fdroidserver 2.4.6 installed only in isolated scratch tooling; actual readmeta/lint
passed with current official fdroiddata configuration. Without that configuration,
category/anti-feature checks failed; definitions were fetched, not labels weakened.
An officially reformatted scratch copy also passed formatting checks. Generated
512px store icon from exact launcher vector paths, and visually reviewed two real
emulator screenshots: no personal books, credentials or settings. Offline Go/tool
and Gradle provisioning plus the actual worker build remain blockers. Recipe has
both disable and deliberate failing init guards. No store submission occurred.

Steve approved preparation and public source after proposing export-before-switch
migration. Current CSV summaries cannot restore the library, so implement a distinct
lossless versioned JSON export/restore covering books, observations and decision
audit; exclude credentials, settings and ebook/raw DAV files. Plaintext backup is
private and must be saved outside app storage. Restore only into an empty library
with the receiver stopped, atomically, never merge/overwrite. New receiver
credentials require Moon+ reconfiguration. No uninstall instruction until backup
is saved and its round-trip tested.

Rechecked all reachable Git history: 117 blobs, zero recognised credential-pattern
findings. Previously reviewed non-secret local-environment notes remain in historical
commits; current notes are sanitised. No history rewriting. After Steve's approval,
repository visibility changed to PUBLIC and was verified through GitHub. No
F-Droid submission was made. Full independent policy/reproducible-builder review
and any exception to the current public-development maturity policy remain pending.

Working toward 0.2.0-beta.2/code10 with backup migration, native UI, Fastlane store
text and an explicitly disabled draft fdroiddata recipe. fdroid/docker executables
are absent; podman is available. Do not call a recipe VM-tested or accepted without
actual execution. Backup implementation, tests and store preparation are underway.
Updating AGENTS.md to reflect public visibility was blocked by its protected-file
approval timeout. It was not retried and remains unchanged; instruction-file
cleanup requires its own approval.

### 0.2.0-beta.1 tester package — ready; private push awaiting user turn

Steve requested a beta for his testers, then explicitly authorised committing and
pushing current source to the existing private repository. He requested a README
rewrite using his GHA README as the model. Do not change repository visibility or
publish an F-Droid/public release. The local Ruby archive remains excluded.

Created beta build type: release-like, non-debuggable, unminified, same application
ID and existing development signing identity, versionCode9. This is not a final
production signing identity. Both beta and debug builds/lint passed; 34 core tests,
87 offline debug-variant Android tests, Go race tests/vet and initial seven Python
packaging/hygiene tests passed. APK certificate matches the earlier development
build. The actual beta installed and cold-launched on the isolated emulator;
seven receiver/metadata instrumentation tests passed directly against that beta.
Android run-as correctly rejects the beta as non-debuggable. Native strip warnings
were non-fatal; no reproducibility claim is made.

Source packaging requires a clean committed tree, validates archive paths and
excludes private/generated artefacts, bundles licences, tester notes, corresponding
source, commit/signing metadata and checksums. Path-guard regressions for database
sidecars and Windows drive paths failed as expected, then were fixed. Release
artefacts belong under ignored dist/, never Git. First-push history/privacy audit,
README/tester-guide integration, final review, commit/push and packaging remain.

Completion: README now follows the GHA install-first structure; tester guide is
included. Final independent staged review passed: 97 current source paths, no
private/generated-path or basic credential-pattern findings, only the expected
Gradle wrapper JAR binary. Current obsolete infrastructure details were removed;
non-secret original investigation history is preserved, not rewritten. Eight
Python tests pass, including package privacy/path/standalone-guide checks.

Beta code committed locally as 6e778fc6a4fe7a16a893d16d7beb4b98af859584. Packaging
CLI executed successfully from that clean commit, producing the APK and tester ZIP
under dist/moontoshelf-0.2.0-beta.1/. Included source is exactly that commit;
RELEASE-INFO.json records it and the verified signing fingerprint. All supplied
checksums and both ZIP integrity checks passed. Distribution outputs stay ignored.

The attempted combined commit/push command was blocked before execution because
the turn originated from an asynchronous review result. Local commit/packaging
then completed separately. No remote write occurred. Do not route around that
restriction or change approval configuration: wait for a direct user turn before
pushing main to the existing PRIVATE repository. HTTPS transport via gh credential
helper works; SSH agent signing was refused. Do not expose tokens or change visibility.
This following handover-only commit does not change the beta APK/source snapshot.

Steve reports Goodreads accepted his CSV and left pre-existing data alone. One
duplicate read entry was observed and explicitly left outside app scope. Goodreads
import behaviour is outside our control and is not a beta release blocker; our
boundary is a valid CSV from confirmed local data. Do not keep reopening it as a gate.

### Missing ISBN cues and edition metadata import — installed

Steve explicitly extended native edition selection to update local title, author
and ISBN together, superseding the former ISBN-only rule. Missing ISBNs need a
visible export-blocking cue and initially expanded Actions exposing Find edition.
User collapse must survive normal uploads; a newly cleared ISBN reopens Actions.
Use ISBN closes the selected book's Actions only after a successful atomic save.
It does not confirm reading status or guarantee export when canonical ISBNs clash.

Implement with existing audited/version-checked metadata correction, preserving
filename, series, observations and reading dates/status. A missing catalogue
author preserves the existing author. Require the chosen canonical ISBN to belong
to the selected edition. Parent publishes per-book committed-version close events
after success; failed saves emit none. UI consumes each event once so subsequent
uploads/scrolling do not override manually reopened Actions. Version 0.1.7/code8
implemented. Observed two behavioural Red regressions using compatible old
ISBN-only/default-collapsed behaviour: catalogue title/author remained unchanged
and missing books had no exposed lookup. Restored the new implementation and ran
the full suite: 79 offline Android tests passed, zero failed/skipped, plus lint,
hygiene/archive integrity and diff checks. Core remains the unchanged 34-test
baseline. The separate live Android catalogue/cover probe also passed using the
new three-field metadata operation on its own synthetic DB, with all other fields
preserved. APK signature and 16 KiB alignment passed that checkpoint. Static review
then found P2: the production catalogue parser supplied work-level authors for
every edition, masking unavailable/different edition authors before metadata
replacement. Installation is held. Resolve validated selected-edition author
references through fixed Open Library author endpoints with bounded cached/rate-
limited requests; unavailable/partial author resolution must yield no replacement
author, retaining the saved value. Do not infer edition authors from work metadata.
Author provenance is now corrected: the parser does not inherit work authors;
validated edition references resolve via fixed author endpoints with matching keys,
bounded/deduplicated cached requests and the metadata rate limit. Missing, partial
or unavailable author data leaves the saved author untouched. All 22 focused
catalogue/persistence tests passed, then all 87 offline Android tests passed with
zero failures/skips. Lint, hygiene and diff checks pass. The strengthened live
Android probe selected an edition with an actually resolved author and valid ISBN,
decoded its cover and verified three-field persistence with other fields retained
on a dedicated synthetic DB. It passed; APK signature/alignment also pass.
The original reviewer confirmed P2 resolved with no new material findings. Debug
0.1.7/code8 installed in place on the connected phone; MainActivity Status: ok.
No uninstall, data reset or Moon+ settings change. Receiver restart is manual. The
isolated pre-fix author baseline compiled, but no runtime author-specific Red was
executed; initial metadata/missing-cue behavioural Red is recorded above.

### Native catalogue picker and journal simplification — installed

Steve explicitly approved Open Library as the native search catalogue, while
Goodreads remains the export destination. Required flow: in-app title/author/
optional-cover work list → actual editions with publication/format information →
explicit ISBN selection and existing audited/version-checked match. Multiple
distinct ISBNs require a choice; work-level ISBN arrays are not an edition match.
Only the ISBN changes; local title, author, sync identity and reading history stay.
Lookup is user initiated, bounded HTTPS; no Goodreads scraping or new SDKs.

Also requested: hide the entire Needs review section when empty, remove A moment
to reflect, and use a compact pinned top-right receiver status/colour indicator
with a text label and settings shortcut. Required foreground notification remains.
Debug 0.1.6/code7 is reserved. Backend/native picker/header regressions are being
implemented in separate owned files. An opt-in Android public-catalogue probe
will test real search/editions/cover and ISBN assignment on its own synthetic DB;
normal offline regression runs must exclude that network-dependent probe explicitly.
Core catalogue Red → Green passed 34 JVM tests. Initial full Android run compiled
and ran 67 offline tests: 65 passed, two exposed shared journal/settings scroll
state after removing the old header. Separate list states and a settings-top reset
fixed both; the seven focused header/journal tests then passed. No assertions were
weakened. New picker/parser tests passed in that initial run; pre-implementation
Android behavioural Red for those generated components was not established.

The opt-in real Android probe reached public search and edition metadata, but
failed its cover assertion. A public HEAD probe confirmed the expected cover chain:
covers.openlibrary.org → archive.org/download/m_covers_* → an iaNNN.us.archive.org
view_archive.php endpoint → image/jpeg. The initial no-redirect transport caused
the failure. Cover-only bounded HTTPS/allowlisted redirects now handle the observed
chain; metadata redirects remain rejected. The unchanged live Android assertion
then passed: public work search, actual edition/ISBN candidates, cover decoding,
and ISBN-only persistence on a dedicated synthetic DB, deleted in finally.

Final offline Green: 69 Android tests, zero failed/skipped, with only the opt-in
network probe explicitly excluded. The separate live probe passed one test.
Lint, three hygiene tests, 29-file archive integrity, APK signature, 16 KiB alignment
and diff checks pass. An intermittent StartDateUiTest virtualised-scroll lookup
failed in a suite run but passed alone; re-anchored the test driver to index zero
before locating controls, retaining all date/selection assertions, then full Green.
The overall native feature and final cover redirect handling both received static
review with no material findings. Debug 0.1.6/code7 installed in place on the
connected phone and MainActivity launched with Status: ok. No uninstall, data reset
or Moon+ configuration change. Receiver restart remains manual. Personal-library
edition matching has not been performed; Steve chooses editions in the native UI.

### Browser-assisted Goodreads edition search — installed

Steve requested the planned web search while the phone is disconnected. A normal
anonymous direct Goodreads search returned HTTP 202 with x-amzn-waf-action:
challenge; the ordinary browser probe also did not expose usable results. Do not
scrape around the challenge or claim in-app result extraction. Implement explicit
user-opened browser search with editable title/author terms and provider-labelled
Goodreads / DuckDuckGo web options. Only the chosen terms leave via the browser;
filename, reading history and credentials are not included. Exact ISBN confirmation
remains separate; search cannot alter metadata or reading state. Debug version
0.1.5/code6 incorporates the previous uninstalled 0.1.4 changes. Implemented
Actions → Find Goodreads edition, an editable query, Goodreads/web buttons and
browser-category intent resolution. Missing/blocked browsers retain the dialog;
no automatic ISBN, status or metadata mutation. Privacy wording names both sites.

Core API Red → Green: 31 JVM tests pass. Parent observed two Activity integration
regressions fail with the search callback unwired, wired it, then passed the suite.
Manual emulator UI exercise added a synthetic book using the public example
title/author, opened Actions/search and launched Chrome via Search web. Chrome's
first-run screen appeared: browser launch is proven, not live results or edition
retrieval. No onboarding consent, Goodreads write or challenge bypass occurred.
An initial adb `am start --selector` probe could not resolve because its parser
put the URL on the selector too; that was not the helper's actual intent. The
in-app launch succeeded. A Pixel Launcher ANR obstructed the manual probe and
was dismissed on the owned emulator; the app tests themselves passed.

The manual probe exposed overlapping Search web/Cancel touch targets. Added a
geometry regression, observed its expected failure, then placed all three buttons
in the same vertical group. Full Green: 47 Android tests, lint, hygiene, diff,
APK signature and 16 KiB alignment checks pass. Independent static review found
no material correctness, privacy or accessibility regressions in the search
integration. The parent subsequently fixed and tested the button-overlap defect
described above; that final small layout change was not independently re-reviewed.
After Steve confirmed reconnection, adb -d install -r succeeded and MainActivity
launched with Status: ok. Debug 0.1.5/code6 includes the first-sync suggested date
and grouped Actions changes. No uninstall, data reset or Moon+ settings change.
Receiver restart remains manual. Live search results on the phone remain unverified.

### First-sync suggested start date and grouped actions — tested, installation pending

Steve asked to prefill the start date from the first received sync instead of
requiring manual meaningful-start entry, and to group each book's action links
under a single expandable Actions section. Keep explicit Start reading as the
confirmation, with an optional date editor. First receipt is a labelled suggestion,
not an automatically recorded reading event. Resume defaults must not reuse the
original start receipt. Derive first receipt from persisted observation insertion
order, so existing data works without a schema migration; convert to local date.
Do not let later uploads reset an edited suggestion. Replace warning-like sync
copy with calm provenance labels. Pending review cues stay visible outside Actions.
Implemented as debug 0.1.4/code5. Existing observation rows supply the first
receipt without a schema change. Actions are collapsed for ordinary library
cards and expanded for pending review cards. Edited dates survive later uploads
and disclosure collapse/reopen; resume suggestions use today instead of the
original start receipt. A parent regression exposed an old start edit being
restored as a resume date after hiding Actions; observed Red, then fixed the
saved-state namespace to include reading status and last-start date.

Verification completed before the interrupted response: 26 JVM tests and 37
Android emulator tests pass, plus lint, three hygiene tests, archive integrity
and diff checks. On continuation, XML reports confirmed zero failures/errors/
skips and no production source newer than the built APK. Initial independent
review failed due to provider rate limiting, not a reported code defect. The
replacement focused static review completed with no material findings. APK
signature and 16 KiB alignment checks also passed. Phone disconnected at
continuation check: no installation of
this version is established. Do not repeat implementation or reset personal data.

### Visible pending-review cues — installed

Steve reported that the pending item disappeared after confirming its status,
but it was not clear beforehand what needed review. Added a Needs review (N)
heading and a warm Status confirmation needed badge/reason on queued REVIEW
cards. Counts use the same collection as the queue; normal library cards do not
gain a false pending flag. Reason wording follows the existing explicit-start/
correction proposal logic, not progress or receipt-time inference.

Observed the focused UI regression fail on the missing count, then pass after
the change. All 28 Android tests, lint, archive integrity and diff checks passed;
the unchanged JVM baseline remains 22 tests. Independent review found no material
issues. Debug 0.1.3-foundation/code4 installed in place and launched Status: ok.
No uninstall/data reset/Moon+ configuration change. Receiver restart is manual.

### Filename hints, series and transient feedback — installed

Focused independent review found no material issues. The signed 0.1.2-foundation
update installed in place and MainActivity launched with Status: ok; the app
process remained present. No uninstall, personal-data reset or Moon+ settings
change was performed. The receiver needs switching back on after package update.
For existing books, use Use filename suggestions to preview/apply; migration
deliberately leaves saved titles/authors/ISBNs and reading records untouched.

Implemented canonical OceanOfPDF.com filename suggestions, initialised only for
new captures. Existing books have explicit preview/apply; repeated uploads retain
saved metadata. Nullable series fields persist through a tested DB3 migration;
partial hints preserve known author/series and ISBN. Confirmed import enrichment
still handles untouched generated metadata without replacing the reading record.

Global operation banners now use native short toasts; acknowledgement does not
cancel the toast, repeated identical feedback still works, and inline validation
remains. The ongoing receiver foreground notification is unchanged. The new UI
tests verify consumption/absence of persistent banners, not OS animation timing.

Verification: 22 JVM tests and 27 emulator tests pass, plus lint, all three
hygiene tests and 29-file archive integrity. Corrected the prefix after Steve's
typo clarification with an observed failing rejection test, then Green. APK
0.1.2-foundation/code3 builds with the original debug certificate; zip alignment
passes. Independent review and the in-place phone update subsequently succeeded
as recorded above.

Steve supplied OceanOfPDF filename examples for Eragon and Brisingr (the earlier
OceanOdPDF spelling was a typo, explicitly corrected by Steve),
including The Inheritance Cycle [3], and requested extracted title/author/series
plus auto-fading notifications. Implement recognised conventions as editable
hints, not edition/ISBN verification. Keep the original sync filename unchanged.
New capture may initialise hints; existing records require explicit preview/apply
and later uploads must not overwrite user edits. Unsupported/ambiguous structures
remain conservative. Series needs nullable fields and a non-destructive DB3
migration, preserving existing rows/audit/history.

Replace in-app operation banners with native short toasts, consuming each event
so repeated messages still appear. Keep field-validation feedback useful and the
mandatory ongoing receiver foreground-service notification. Steve also reported
the import flow working; do not modify that flow or infer PDF support from that
wording—the implemented ZIP/XML reader currently accepts EPUBs.
Implementation/regressions and the signed phone update were pending at this entry.

### Direct title editing and collapsible status controls

Steve confirmed Moon+ DAV uploads increase the native app counter and create a
journal record. This is user-reported native capture evidence; numeric payload
parsing and background endurance were not independently inspected on his phone.
He then requested direct book-name editing, retaining the filename as a useful
initial hint, rather than the proposed identification/EPUB workflow. That proposal
was not implemented. Its draft blank-title regression was removed because the
requirement changed, not to make an implementation pass.

Added per-book Edit title, prefilled with the current title. Saving uses the
existing audited, version-checked metadata operation while preserving filename,
ISBN, author and reading state. Status controls now have Show/Hide toggles,
default collapsed while reading, and close only after successful confirmation.
Review proposals remain initially expanded; radio selection alone does not save.

Two UI regressions were observed failing on the missing controls before the fix.
Both now pass, along with all 16 Android tests, lint and all three hygiene tests;
29 archive hashes unchanged. Strengthened the older journal test's lazy-list
scrolling so its existing displayed-title assertion remains valid with long lists.
Built debug development version 0.1.1-foundation (code 2). Focused independent
review found no concrete defects. The in-place phone update and cold launch
succeeded; no uninstall, data reset or Moon+ configuration change was used.

The first update was rejected due to different default debug signing keys in
the ordinary user and agent runtime environments. Compared public certificates
from the installed APK and existing debug stores; recovered the matching key
without exporting private key material. Optional ignored debug-signing.properties
now selects its storeFile locally. No key/password/private path is hardcoded in
tracked build configuration. Rebuilt APK verified with the original certificate
and Android accepted the update normally. Keep this local signing configuration
for future debug updates; never solve this mismatch by deleting Steve's app.
The receiver needs a user restart after the package update.

### Final build evidence and phone-install blocker

Phone-install follow-up: after Steve replied "Ready", the ordinary USB install
succeeded and MainActivity cold-launched with Status: ok on his phone. This
supersedes the installation blocker below. No Moon+ settings or Goodreads data
were changed. Receiver setup and a real Moon+→native-app upload remain unverified.

Independent review identified irreversible correction/mapping mistakes, global
position-content deduplication hiding a later A→B→A receipt, and activity-local
CSV state lost during picker recreation. Fixed all three with focused regressions.
Added audited status/date/metadata/ISBN correction and conservative placeholder
enrichment; non-destructive DB schema v1→v2 migration; every receipt updates the
latest snapshot; immutable private CSV snapshots and saved operation identifiers.
Correction dialogs close only on confirmed save, not any background version bump.

Final verification: 16 JVM tests passed (four correction tests observed Red
before implementation); 14 emulator instrumentation tests passed, including
correction persistence/audit/migration and export activity-recreation coverage.
Lint, all three hygiene regressions, 29-file archive integrity and diff checks
passed. Source-built APK zip alignment passed. No phone mutation tests ran.

Attempted ordinary `adb -d install` of the verified APK. Android rejected it:
INSTALL_FAILED_USER_RESTRICTED: Install canceled by user. The launch command
did not run. Stop here for phone installation: ask Steve to approve the USB
installer; do not bypass it or change developer/security settings. No app launch
or Moon+→native-app upload on his phone is proven. His phone is API36/ARM64.

APK: android/app/build/outputs/apk/debug/app-debug.apk, 42,592,055 bytes.
SHA-256: f6578adf3a57535860019577ec86d7443bf202a32d1e0846c89c0ccccd7ff3d4.
Debug signing only; no release signing, F-Droid submission, commit or push.
The private remote remains without source/history. The Ruby archive stays ignored.

Earlier progress entries below are historical and superseded by this final status.

Steve prefers Goodreads web lookup as the primary ISBN discovery workflow,
similar to Calibre's metadata lookup. Proposed title/author search → choose exact
edition → confirm ISBN; EPUB metadata should be hints rather than authority.
Browser-assisted search is feasible; in-app result extraction still needs a
separate proof and must not bypass authentication/bot challenges. This is a
recorded direction, not a feature implemented in the current foundation APK.

Final current-source rerun: eight emulator instrumentation tests, lint, all three
hygiene regressions and archive integrity passed. The APK contains eight licence
assets. An intervening emulator update failed on a development certificate
mismatch; the failed-run cleanup left the package absent, and a fresh install
rerun passed. No phone package or personal data was removed. Physical install/
launch awaits the independent review result.

Implemented Kotlin/Compose journal and settings, private SQLite books/observations/
decisions, explicit start/review confirmations, strict Kotlin parser/ISBN/date
rules, EPUB inspection and CSV file-picker export. The user-started foreground
service embeds Go WebDAV via a source-built JNI AAR, not the shell probe. Added
offline licence/privacy UI and bundled original/third-party licence texts.
Application ID za.co.raithlin.moontoshelf, min/target SDK 36, ARM64 and x86-64.

Built the debug APK and ran eight JVM plus eight Android instrumentation tests
on an isolated Android-17 emulator. The first endpoint regression failed on
/dav/; fixed to /dav and rerun passed. The test framework needed Android-17
compatible test-only alpha04 dependencies. Native API35 was required by NDKr28;
Java min/target remain36. Lint errors were fixed, not suppressed. Explicitly
excluded cloud/device-transfer copying. 16-KiB zip/ARM64 ELF alignment checks
passed; no claim about physical 16-KiB devices or reproducibility.

Existing Android Studio/SDK reused. With approval, installed missing official
command-line SDK tools and an NDK/JDK; did not reinstall Studio or change its
settings. A temporary isolated emulator uses scratch storage, not Steve's AVD.
The connected phone was read-only confirmed API36/arm64 with no app installed.
Phone installation/launch and final independent review were still pending at
this entry; do not infer either from emulator results. No Moon+ phone settings,
Goodreads records, existing personal libraries, commits or pushes changed.

Upstream fields remain clearly inactive drafts; no forwarding/retry/replay.
No native-app Moon+ upload or background endurance proven. Process death needs
manual receiver restart. Raw receipt retention/recovery and full audit export/
restore remain unimplemented. See ANDROID-FOUNDATION.md for commands and limits.

## Publisher identity

Steve stated that he wants to release his software under **Metcalfe Software**,
currently a sole-proprietor trading name. Recorded this in release guidance,
README and Android publisher resources/UI credit. This does not change the
MoonToShelf name, exact approved description, current GitHub owner or GPL licence.
Do not assume an incorporated entity, create a company account or infer a legal
copyright assignment from the trading name. No signing key/account was created.

## Identity settled; private repo created; archive local-only

Steve selected the app/repo name **MoonToShelf** and exact description
**From Moon+ Reader to your GoodReads shelf**. Naming is settled; do not reopen
it. Private GitHub repository Raithlin/MoonToShelf was created after verifying
the authenticated owner and that no existing repository resolved. Read-back
confirmed private=true, the exact description, size=0 and zero branches. Origin
points to that repo. No code/history was committed or pushed in this step.

Steve then explicitly required /archive/ to be ignored: it is purely local
reference while building the app. Added that exclusion without deleting any
archive content. Repository hygiene now checks archive integrity only when
present, and accepts a fresh checkout without it. New regressions first failed
for the old required/unignored-archive assumptions; all three now pass. The
29 original archived files remain unchanged. Do not force-add or push archive/.

The local checkout/Hermes project path remains ~/Work/moon-goodreads. Existing
local historical commits still contain the early root Ruby prototype; ignore
rules do not erase that history. Before a first source push, agree a clean app
history versus retained history if relevant; do not rewrite history silently.
The remote is currently empty, so none of that history has been uploaded.
Native Android package ID/build still awaits implementation, not further naming.

## New requirement — optional upstream WebDAV passthrough

Steve requires a user-configurable upstream WebDAV destination because our
local receiver occupies Moon+'s sync interface. Preserve existing cross-device
sync rather than forcing users to choose it or local reading capture. Recorded
the requirement in docs/WEBDAV-PASSTHROUGH.md and linked it from README/F-Droid
guidance. No forwarding code, real upstream connection or credential handling
was added. Core operation remains local-only without an upstream configured.

This needs bidirectional DAV access, not just an upload mirror: updates from
other devices must be visible on Moon+ reads. Preserve file bytes, unknown
formats/annotations, path mapping and relevant remote metadata/preconditions.
Keep local observations independent of parser/forwarding failures and distinguish
local capture from upstream success. Queue/acknowledgement/cache/conflict policy
is a consequential design checkpoint before implementation; do not silently
promise reliable offline merging or equate a local save with remote delivery.

## Latest clean-up — name collision and Ruby reference archive

Steve accepted Shelfthread conditional on availability, asked to archive the
Ruby work, and intends a PRIVATE GitHub repository after clean-up. Broader
exact-name search found an indexed primary commercial listing for a book-related
Shelfthread template on Wrapmarket. GitHub repository-name API found 0 matches;
scoped Play/F-Droid indexed searches found no exact-name app. This is not trade
mark/domain clearance. Do not adopt the name or assign a final app ID; see
docs/NAME-CHECK.md. No GitHub repo/remote was created and no commit/push made.

Moved the Ruby dependency files, bin/, lib/, public/, test/, prototype docs and
the prior root README into archive/ruby-prototype/. All 29 original source/doc
files were hashed before moving and verified byte-for-byte afterwards. The
archive contains SHA256SUMS, new archive instructions and its own AGENTS.md;
README.original.md is the unchanged former root README. No original source was
discarded or edited to manufacture a green test suite. The six unfinished EPUB
tests remain in that archive. Root data/ was not read, copied or moved.

Stopped the owned local Ruby demo server proc_8511ed47730d and closed its preview.
No archive app is auto-started. The former ADB probe's owning host session is
reported exited (255); do not assume the phone receiver remains running. Device
process/private-directory clean-up has not been reverified in this archive task.
The Go probe source remains at spikes/001-offline-loopback/; no native app exists.

Added scripts/check-repository-hygiene.py: first observed Red for root Ruby
entry points, missing archive and 10 unignored private/build path patterns.
After archiving and strengthening .gitignore, it passed all 29 archive hashes
and private/build exclusions. Existing prototype regressions passed 29 tests /
141 assertions before moving and again after moving, with JS syntax checks
passing. Full historical suite after the move: 35 tests / 143 assertions,
2 failures and 4 errors, unchanged six unfinished EPUB tests. The active Go
probe race checks passed. Archive/hygiene and whitespace checks passed.
Git index/history path audit found zero private/build artefact path matches;
this is not a complete content-based secret scan. Confirmed 0 Git remotes.
Root README now describes the Android target rather than the old Ruby app.
The working directory and Hermes project have not been renamed.
Foliospool is a replacement name candidate only: initial exact-name web search
found no exact retrieved product match and GitHub name query returned 0. It is
not selected or legally cleared; do not silently rename the project to it.

## Distribution decision — F-Droid first

Steve chose a free F-Droid-first Android release; Google Play is deferred and
optional. On retry of an interrupted setup turn, verified no intervening Git
commit or F-Droid setup existed. Steve then explicitly selected
GPL-3.0-or-later through the clarification form. Added LICENSE.md and the full
official GPLv3 text in COPYING, preserving the upstream MIT reference fixtures.
Added THIRD_PARTY_NOTICES.md with installed gem licence metadata and a qualified
Go dependency inventory. Added docs/F-DROID.md with release gates, signing and
proprietary-integration review cautions. No app name/application ID, Android
build, signing key, public repository, F-Droid recipe or submission exists yet.
No Google account, Play SDK/billing or remote publication was introduced.
Git remains local and these setup changes are uncommitted.
Verification after licence/distribution setup: existing prototype regressions
passed 29 tests / 141 assertions; the complete Ruby suite remains Red at
35 tests / 143 assertions, 2 failures and 4 errors, all six in the interrupted
EpubMetadata tests. The receiver race tests passed; git diff --check and
third-party fixture preservation checks passed. No behaviour code was changed
by this distribution setup. This is licensing/release groundwork, not an APK.

## Latest requirements — Android and offline feasibility first

IMPORTANT clarification from Steve: by "offline" he means the device must not
depend on an external server, NOT that it must work in airplane mode. Do not
continue radio-disabled testing as an acceptance requirement. No external
WebDAV/backend service should be needed for the core workflow. The demonstrated
Moon+ → loopback receiver → on-phone file path is relevant evidence for this
requirement. A standalone Android app's service lifecycle, private local ledger,
EPUB metadata entry, confirmation and CSV export remain to be implemented/tested;
the ADB-launched diagnostic is not a standalone delivery. Earlier airplane-mode
requirements and test plans below record the agent's mistaken interpretation.

Steve has several prospective users, including one who requires offline use.
Target Android 16+ and Moon+ Reader Pro 10+; Steve currently runs Moon+ Reader
Pro 11, which is the initial real-device test baseline. Version 10 compatibility
is a target, not verified. Existing reference fixtures are from upstream's
claimed v9 captures and do not prove v10/v11 compatibility.

Pause expansion of the single-user Ruby server. The existing web prototype
remains a workflow reference, not an agreed multi-user delivery architecture.
Assess an on-device, offline-first implementation before committing to native
app construction. Local storage, EPUB metadata, confirmation and CSV creation
must not depend on an internet connection. Goodreads upload remains manual.

Critical unverified dependency: obtaining Moon+ reading observations while
offline. Investigate user-authorised local files/exports and, if necessary, an
on-device loopback WebDAV receiver. Neither route is proven for v11/Android 16;
do not claim reconnecting later recovers all intervening reading events/dates.
Device testing in airplane mode is the feasibility gate.

Read-only USB inspection after Steve connected his phone verified Android 16
(SDK 36), package com.flyersoft.moonreaderp versionName 11.0, versionCode 1100004,
targetSdk 36. Airplane mode was off; no connectivity/app settings were changed.
Bounded recursive inspection (depth 7) of /sdcard/Books, /sdcard/Download and
/sdcard/Android/data/com.flyersoft.moonreaderp found no .po/.an files. One .mrpro
backup archive exists under Books; its contents were not inspected or copied.
No book names, raw captures, database rows or credentials were printed.
This does not establish that no other export location exists, nor that ADB's
access would be available to a normal companion app. Existing Moon+ sync
configuration must be established with Steve before proposing any settings
change or loopback test; preserve any existing sync setup.

Steve confirmed no Dropbox/WebDAV sync is configured. Prepared
spikes/001-offline-loopback using Go's established x/net/webdav library. Normal
and race tests pass; android/arm64 compilation succeeded. The temporary receiver is loopback
only, unauthenticated, with private storage and no payload/filename diagnostics.
Steve explicitly approved running the temporary phone test. The receiver is now
running at 127.0.0.1:8765 on the phone, dedicated directory
/data/local/tmp/moon-goodreads-offline-probe, current device PID 20149, owning host
session proc_cf853ffbce68 (replaces the earlier diagnostic processes). A real diagnostic HTTP health request succeeded;
the temporary USB forward used for that check was removed. No Moon+ upload has
occurred yet, and offline/airplane-mode capture is still unverified. Await
Steve's manual WebDAV configuration; no settings changed by the agent.
Steve's Moon+ connection test returned 404 with empty and throwaway credentials.
The original DAV counters stayed empty, but were after the route check. Added
tested redacted path-category counters and redeployed the identity-verified
temporary process. Repeated Moon+ attempts confirmed two requests to /dav without
the trailing slash, rejected by the original mount. Added and observed a failing
regression, accepted both collection root forms through the standard DAV handler,
passed full race tests and redeployed. Real on-phone PROPFIND to /dav and /dav/
both returned 207. These two diagnostic requests are the current counter baseline,
not proof of Moon+ success. Steve's retest succeeded only with the URL entered
without the final slash: http://127.0.0.1:8765/dav . With the slash, Moon+ showed
no error but deselected Sync with WebDAV. Preserve this client-side setup quirk;
accepting both HTTP paths server-side does not make both UI inputs equivalent.
Receiver counters now show 3 PROPFIND/207 requests: 2 diagnostic plus 1 reader
request, with no PUT or position receipts yet. Airplane mode is still off.
Connection is verified; offline capture is not. USB forwarding was removed.
Steve then read several pages and returned to the bookshelf with airplane mode
enabled. Verified airplane_mode_on=1, mobile_data=0, actual Wi-Fi state disabled
and no active default network. The on-phone receiver still responds, but its
counters remain exactly at the 3 PROPFIND/207 baseline: no new HTTP requests,
PUTs or position receipts. This is not an offline-capture success. Competing
explanations are reader connectivity gating versus sync setup/trigger not yet
active. Need an online read/pause control with the same local URL before
attributing the lack of traffic to offline mode. No settings changed by agent.
Online control: Steve restored connectivity and repeated read/pause. Verified
airplane mode off and active default network present. Receiver now has 1 PUT,
1 successful upload and 1 preserved position receipt, plus 4 MKCOL requests.
Actual v11 receipt was read privately in memory and accepted by the existing
strict Ruby parser; no title, raw payload, progress value or reading timestamp
was printed/inferred. This validates one v11 format sample, not all versions.
The new directories/first successful sync introduce an initialisation variable.
Repeat offline after this initial sync before concluding that network gating
prevents loopback operation. It is not yet known whether the received upload
contains only the latest position or represents any earlier offline activity.
Also reviewed Steve's moon-reader-hub reference: standard hacdias/webdav at the
server root with unchanged reverse-proxy paths, no special auth trick identified.
See spike README for source commit, files reviewed, evidence and limitations.
See the spike README for evidence, limits and clean-up boundaries. It runs
under ADB shell, so success would not prove native Android app lifecycle safety.

The interrupted EPUB enhancement is unfinished: Gemfile/lock include rubyzip
and rexml, and new EPUB fixture-helper/parser tests exist, but EpubMetadata is
not implemented. Its six tests were observed Red because that class is missing.
The last complete prototype suite passed 29 tests / 141 assertions before this
work. Do not describe the current full suite as green or commit the unfinished
enhancement as working. No real EPUB was read, uploaded or retained.

## Current plan — supersedes automatic Goodreads publishing below

Steve changed the delivery target: automatically maintain an import file that
he uploads to Goodreads himself. Track books, start dates, stop dates (when he
starts a different book), and progress if possible. No direct Goodreads login,
API publisher, browser publisher or Readync deployment is now required.

Retain a richer local reading log separately from the Goodreads-compatible
file. Supported import columns, updating books already on shelves, repeated
imports and preservation of existing reviews/ratings must be verified with the
current sample template and a user-controlled single-book trial. Do not claim
that an arbitrary Date Started, Date Stopped or Progress column is recognised.
Do not substitute Date Added for Date Started, or Date Read for Date Stopped.

Goodreads' official help article 000001100, retrieved through search, says CSV,
TXT and XLS imports require ISBNs and recommends its sample import file.
https://help.goodreads.com/s/article/000001100
Steve supplied https://www.goodreads.com/assets/sample_export.csv . A direct
curl GET succeeded on 30 December 2026 despite the search-only extraction
warning. The sample includes Date Read, Date Added, Shelves, Bookshelves,
My Rating and My Review, plus bibliographic fields. It has no start-date,
stop-date or reading-progress column. Date Added must not be relabelled as a
reading start date; Date Read must not represent stopping without completion.
One sample review explicitly says it will override an earlier review: treat
review preservation as a live-import risk, not a proven guarantee. The sample
alone does not establish whether omitting review/rating columns preserves them,
whether blank cells clear them, or whether repeated imports update shelf/date
fields. Use the exact source template for compatibility tests; do not assume
its incidental spaces after delimiters are meaningful field-name characters.
Books without a verified identifier/edition must remain pending rather than
being silently matched by title alone. An importable row's effect on existing
shelves and its activity-feed visibility remain unverified.

Approved workflow: a review UI preselects Completed but requires an explicit
confirmation; alternatives are Paused, Did not finish and Still reading. Review
can wait until export, with no interruption while reading. A suggested receipt
date is convenience only; clicking Confirm confirms or corrects the date, it
does not turn a Moon+ field into a verified reading timestamp. Meaningful start
is explicitly confirmed in the prototype; no automatic start rule is approved.

## Prototype implementation checkpoint

User authorised a working prototype. Added a Ruby/WEBrick loopback server,
SQLite observation/decision ledger, explicit start/switch/review transitions,
edition ISBN entry/correction, optimistic stale-edit checks, and actual CSV
exports. The parser is used for manual position-file uploads; WebDAV sync is
still not implemented. Store receipt time is deliberately not read time.
Duplicate payloads are idempotent; duplicate edition ISBNs block those books
from Goodreads export pending reconciliation. The prototype is single-cycle;
rereading/merging is not implemented. No actual Goodreads request is made.

Isolated demo server started at http://127.0.0.1:8796 with data/demo.sqlite3;
this dataset is explicitly synthetic example history, not Steve's library.
Empty local mode uses data/local.sqlite3. Neither database belongs in Git.
No authentication is implemented: the server binds loopback only, checks Host,
Origin and a custom mutation header, and has no public deployment. Do not expose
it to the LAN or an internet proxy until authentication is implemented.

TDD evidence: Store tests initially failed on missing Store; App tests initially
failed on missing App; edition matching and duplicate-edition suppression each
had observed failing regressions before implementation. Backend suite currently
29 tests / 141 assertions, no failures or errors, including SQLite reopen tests.
Live HTTP snapshot/CSV requests succeeded; a cross-origin mutation returned 403.
Frontend is implemented with no external assets or framework. Browser acceptance
tested one-click completion, persistence after reload, both actual CSV downloads,
manual book creation, a 100% upload leaving status unstarted, explicit edition
matching, ISBN-10/13 duplicate blocking, explicit book switching into review,
and the paused alternative. The 390px mobile viewport had no horizontal overflow.
Tests ran on the isolated demo; its original two-book review scenario was restored
afterwards. The running demo is opened in the Hermes preview pane.

Independent review found two defects: stop dates before a confirmed resume and
equivalent ISBN-10/13 copies escaping the duplicate guard. Both received failing
regressions and fixes; the latest confirmed start/resume is validated from the
decision audit, and canonical ISBN-13 identity is shared with the UI. No original
ISBN is rewritten. Final code changes are local and uncommitted; no push made.
See docs/PROTOTYPE.md for run instructions, manual import cautions and limitations.
Real device captures and actual Goodreads import behaviour remain unverified.

## Earlier investigation (historical, not the current delivery target)

### Objective and previous scope

Automate Goodreads Currently Reading and Read updates from Moon+ Reader Pro,
without Calibre, preserving ratings/reviews. An Android-only solution is now
preferred if genuinely simpler. Current authorisation: read-only investigation
and local scaffolding. No live Goodreads mutation is authorised; ask which
book/edition and operation before testing one.

## Completed and verified

- Loaded PAC AGENTS and working-style, preferences, technical-profile and
  environment context. PAC projects contains no project context. No matching
  Moon+/Goodreads handover was listed; all specifically relevant context files
  were available.
- Local repository scaffold at ~/Work/moon-goodreads; Ruby 4.0.3 available.
- Wrote parser tests against an empty Position class and ran Red: eight tests
  failed/errored because Position.parse was absent, not because of a missing
  test runner. Implemented the parser; Green: 8 tests / 37 assertions.
- Added characterisation coverage for all nine upstream `.po` captures:
  full suite 9 tests / 48 assertions, zero failures/errors/skips.
- Bundler dependencies installed and locked. Bundler reported pre-existing
  ambiguous psych gem versions; installation and test execution succeeded.
- Parser is original Ruby code. Nine reference fixtures are copied with the
  upstream MIT licence and provenance. No Calibre plugin code or credentials
  copied. No application licence has been chosen for original code.

## Read-only environment observations

An earlier read-only investigation inspected a possible self-hosted environment.
No deployment, proxy change or credential creation was made. That infrastructure
is not part of the native app; obsolete host, path, network and certificate details
have been removed from the current document. Original local investigation commits
remain in history; no history rewrite was performed.
ADB reported no connected devices; its discovery command started the local
ADB daemon, which will be stopped after this check.

## Evidence

- Moon+ official FAQ documents position upload on Pause, download on Resume,
  and subsequent background annotation sync:
  https://www.moondownload.com/faq.html
- ReadSync inspected at ead8521b5944f5d15aaf14a5e459476f8d03b85e:
  https://github.com/JediRhymeTrix/readsync
  docs/research/moonplus.md, internal/adapters/moon/parser.go,
  fixtures/moonplus/captures and internal/adapters/goodreads_bridge/goodreads.go.
  The upstream research describes these as Moon+ v9 device captures; that
  provenance has not been independently verified. They are not Steve's data.
- Calibre plugin inspected at a6275430d4908f4538b5bb61ac670ca5a9ed6a2d:
  https://github.com/kiwidude68/calibre_plugins/tree/main/goodreads_sync
  __init__.py declares GPL v3; core.py shows legacy OAuth consumer/token
  authentication and shelf/review operations. Code availability establishes
  neither permission to reuse its developer credentials nor that endpoints
  remain usable. No credential extraction was attempted.
- ReadSync's Goodreads bridge explicitly does not call Goodreads; its plugin
  bridge is manual and Calibre-dependent. It cannot meet this requirement.

## Important findings and uncertainties

The reference `.po` structure is file_id*position@chapter#scroll:percentage%.
No reliable reading-event timestamp, ISBN, Goodreads edition ID or explicit
completion field occurs in that structure. Upstream calls file_id ebook mtime;
that is not a reading timestamp. Confirm against Steve's real device/version.
Filename + file_id is evidence for matching, not a global immutable book ID.

Arrival order cannot establish offline reading order. Percentage can go
backwards legitimately, and 100% need not mean finished. A delayed upload cannot
provide an exact completion date by itself. Do not use max(percent) as truth.

Goodreads /api inspection redirected to the site with a robot-verification
message. Normal browser navigation produced an empty page, title horse emoji,
with no usable login controls. Browser tool explicitly reported that it could
not use the user's real browser profile and fell back to a fresh session.
No authenticated session or successful write has been established. This does
not prove that Goodreads authentication is impossible. Do not claim an API or
website automation route works yet. No bypass of challenges was attempted.

## Proposed acceptance criteria (not all implemented)

1. Authenticated established WebDAV server accepts real Moon+ uploads and
   preserves each completed upload durably, including rapid repeated PUTs.
2. Unknown/malformed payloads produce no Goodreads update; retain private
   evidence safely for investigation without logging book payloads or secrets.
3. Edition mapping is explicit and stable; ambiguity requires one-time manual
   matching. Filename alone is insufficient to infer edition. Device ebook
   metadata access requires separate permission and testing.
4. Start/completion decisions remain disabled until Steve establishes rules.
5. Ledger distinguishes receive time from verified event time and stores book
   mappings, observations, intended operations, outcomes and sanitised errors.
6. Outbox deduplicates intended state transitions, not every identical payload
   forever. Rereading needs an explicit reading-cycle identity.
7. A crash or timeout after a remote write is reconciled by reading remote state
   before retry; no blind replay of status/feed side effects. Preserve ratings,
   reviews and existing reading history. Never downgrade Read due to stale data.
8. Repeated/offline/ambiguous observations are safe and visible; ambiguity may
   require confirmation rather than fabricating chronology or completion dates.
9. Credentials remain outside Git/logs/chat. A first Goodreads change needs a
   user-chosen book, exact operation, before/after verification and preservation
   checks. Group/feed visibility is separate from shelf correctness and must
   be checked against the account's sharing/privacy settings.

## Design checkpoint

Ruby is provisional for an isolated core because it is Steve's primary
language. This is not approval of a Ruby-only server or Android architecture.
Do not build a full integration before proving a permitted Goodreads write
path. Evaluate Android first; background automation and reading Moon+ data
need evidence on the actual phone. Do not promise a Goodreads write intent.

If a server is selected, use an established WebDAV implementation with a
completed-write interception mechanism, not a handwritten protocol or a naive
filesystem polling loop that can miss overwritten observations. Evaluate
rclone or WsgiDAV, SQLite ledger/outbox and a small Docker deployment. WsgiDAV
provider hooks are documented at https://wsgidav.readthedocs.io/en/latest/ .
Choose final language based on the viable authentication and ingestion path;
keep one main implementation language where practical. Browser automation is
an unverified candidate, not a supported Goodreads integration contract.

## Android follow-up: Readync investigated, not approved

A separate existing project, Readync (not ReadSync), claims Moon+ WebDAV input
and automatic Goodreads updates on Android:
https://github.com/PrithirajN/Readync

Inspected public source commit 3fc1aae90b737d2fd8934dacf1817b2832758ed7.
Its README says release APKs include private Book photo studio code; the public
build is described as working without that studio. Goodreads and Moon+ sources
are present publicly. Do not infer all integration code is private, or that the
release APK is reproducible from this checkout.

Crucial conflicts with Steve's requirements are visible in the public source:

- app/src/main/java/sync/MoonSync.kt lines 91–108 treats fraction >= 0.995 as
  finished and derives finishedAt from savedAt. New books are considered
  started whenever fraction > 0 (lines 115–131). These rules are not approved.
- app/src/main/java/source/MoonReaderClient.kt lines 248–253 interprets the
  first number in the `.po` payload as savedAt. This conflicts with ReadSync's
  file-mtime interpretation and its nine captures whose first number stays
  unchanged as progress changes. Actual device capture must settle semantics.
  Using this field as a completion timestamp is not established as correct.

No APK installed, Android build executed, account connected or live write
attempted. Do not recommend enabling unattended sync as-is. A narrow fork is
an option to assess after authentication feasibility and explicit policy
choices; do not patch upstream or build a fork without discussing this
consequential change. Android-only still needs a WebDAV destination for this
input route, even if the automation itself runs entirely on the phone.

The research did not establish a documented Goodreads intent for shelf/date
writes. A browser/WebView adapter remains site-dependent and unverified.

## Work requiring user input or live access

- Android version/device and available Moon+ sync/finished-marking facilities.
- Whether Steve already owns usable Goodreads developer credentials; do not
  request values in chat or assume new registration is available.
- A usable normal browser/login path; use the vault or user-controlled sign-in
  rather than collecting passwords or session cookies in chat.
- Exact first test book/edition and allowed mutation, before any live update.
- Meaningful-start rule and trustworthy completion signal/date policy.
- Final Android/service choice after feasibility findings.

No SQLite store, WebDAV receiver, browser publisher, Docker stack, APK or real
Moon+ capture exists yet. End-to-end requirements remain unverified.
