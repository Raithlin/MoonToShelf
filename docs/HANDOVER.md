# Handover — 30 December 2026

## Objective and current scope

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

SSH succeeded with the supplied key and host. homeserver reported LXC 105
running; Docker container nginx is jc21/nginx-proxy-manager:2.12.3.
Both /mnt/home/stephen/docker/stacks and /mnt/home/stephen/docker/appdata exist.
Local DNS resolves moonreader.raithlin.co.za to 192.168.1.15.
nginx certificate npm-2 covers *.raithlin.co.za, valid 18 November 2026 through
16 February 2027. This verifies the certificate file, not a working endpoint.
No Docker deployment, proxy change or credential creation was made.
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
