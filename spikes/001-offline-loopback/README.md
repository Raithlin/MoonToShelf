# 001 — Offline loopback WebDAV feasibility

## Requirement correction

Steve clarified "offline" means no dependency on an external server, not
operation in airplane mode. The radio-disabled tests below are historical
diagnostics, not acceptance gates. One real Moon+ v11 upload to the receiver on
the same phone has already demonstrated the relevant local data path with no
external DAV receiver and no USB forward involved in the upload. This does not
validate standalone app packaging/lifecycle; the current receiver is ADB-launched.
Stop the proposed additional airplane-mode repeat unless Steve separately asks
for completely disconnected operation. Preserve that distinction in verdicts.

## Question

Given Android 16 and Moon+ Reader Pro 11, when the phone has no internet
connection, can Moon+ upload reading positions to a WebDAV receiver on that
same phone?

This is a temporary diagnostic executable, not an Android application or a
production architecture. It runs under ADB's shell identity. Even a successful
capture would not establish Android app sandbox permissions, foreground-service
lifecycle reliability, Doze behaviour, or behaviour after process termination.

## Approach

Use Go's established golang.org/x/net/webdav implementation, compiled for
android/arm64 without cgo. No handwritten WebDAV protocol. The listener binds
127.0.0.1:8765 only and rejects unexpected Host headers. This temporary receiver
has no authentication; do not expose it via forwarding or a LAN address.

The device root is explicit and private. WebDAV files stay under its dav/
subdirectory. Successful .po uploads get separate, synced receipts under
receipts/ with opaque resource hashes, not book names in filenames. Receipt
clock times are diagnostic receive times, not reading events. Annotations may
be written by Moon+ into the private DAV directory but are not logged. No
filename, payload, credential or book content is written to diagnostics.
Maximum upload size is 1 MiB for this probe only; larger uploads are rejected.

## Local verification

- Go tests initially failed because newProbe/maxUpload were absent.
- Added normal DAV directory creation, repeated PUT/GET and private receipt
  tests, a status-redaction test, upload size rejection and unexpected Host
  rejection. `go test ./...` and `go test -race ./...` passed.
- `CGO_ENABLED=0 GOOS=android GOARCH=arm64 go build` succeeded. The binary is in
  the agent scratch directory, not Git. Dependency version is locked in go.mod
  and go.sum. The generic write-file Go linter used the repository-root working
  directory and could not resolve the nested module; module-scoped test/build
  commands above succeeded and are the authoritative verification.

## Verdict: PARTIAL

The diagnostic receiver is built and tested locally. Steve explicitly approved
running the temporary phone test. The android/arm64 binary was copied to the
dedicated directory below and is running on the phone; a real status request
returned HTTP 200 with zero upload counters. A temporary ADB forward was used
for that health check and removed immediately; Moon+ must connect directly to
127.0.0.1 on the phone, not through the workstation. The first health request
used the forwarded port in its Host header and was correctly rejected with 403;
using the receiver's actual Host header succeeded without weakening the guard.

Real Moon+ uploads in airplane mode and native app background reliability are
still unverified. Moon+ and connectivity settings have not been changed by the
agent. Await Steve's manual WebDAV configuration/test before evaluating uploads.

## Run / clean-up boundaries

Proposed device location: /data/local/tmp/moon-goodreads-offline-probe, mode 0700.
Live diagnostic process at this checkpoint: device PID 17922; owning host
terminal session proc_fe93c89ab292 has been replaced: current device PID 18435,
owning host session proc_7a350156c980 was subsequently replaced after diagnosis.
Current device PID: 20149; host session: proc_cf853ffbce68. Verify process identity before stopping it,
as a PID may be reused. The receiver is not a persistent installed service.
No root, APK installation, persistent service, existing files or settings changes.
Stop the owned probe process after testing. Remove only its dedicated temporary
directory after any authorised private evidence inspection. Do not delete or
print any unrelated reader data. Never commit the executable or device captures.

## Connection-test 404 investigation

Steve reported 404 with empty and throwaway credentials. The receiver's health
check still returned 200, but its original DAV request counters remained empty.
The original counters were after the /dav/ route check, so this does not prove
Moon+ made no HTTP requests. Leading hypotheses: a server-root check, a stripped
or normalised path, or a different endpoint. Do not call this an auth failure.

Added tested, redacted counters for root, /dav without slash, /dav-prefixed,
unprefixed Apps and other paths, plus response status codes. No URL, query,
Authorization header, file name or payload is recorded in diagnostics. The new
test failed before instrumentation and passed with it; full race tests and
android/arm64 rebuild passed. The owned process was identity-checked before
replacement, existing private data retained, and updated health check succeeded.
The repeated Moon+ attempt produced path_dav_without_slash=2 and
unrouted_requests=2, confirming that Moon+ normalised /dav/ to /dav. Added a
regression which failed with 404 before the fix, then accepted both collection
root forms directly through the established DAV handler (Prefix /dav). Unrelated
paths still return 404. Full race tests and android/arm64 build passed. Deployed
after checking the old process identity and retaining private data. Live on-phone
PROPFIND requests to /dav and /dav/ both returned 207. The baseline counters now
contain two agent-generated PROPFINDs; do not count them as Moon+ success. USB
forwarding was removed after verification. Await actual Moon+ connection retest.

Steve confirmed Moon+ keeps Sync with WebDAV selected when the configured URL
has NO trailing slash: http://127.0.0.1:8765/dav . Entering /dav/ showed no error
after the server fix but caused the setting to be deselected. Treat this as an
observed v11 configuration quirk, not proof of any undocumented mechanism.
The receiver then counted 3 PROPFIND/207 requests (2 agent checks plus 1 actual
reader connection), with no PUTs or receipts. Airplane mode remained off.
Next gate: user disables external connectivity, reads an already-downloaded
book and leaves the reader, then we check for genuine preserved uploads.

First offline attempt: Steve performed that read/pause sequence. Android
reported airplane mode enabled, mobile data disabled, Wi-Fi actually disabled
and no active default network. The receiver remained healthy but counters did
not change from 3 PROPFIND/207 (2 diagnostic + 1 prior setup): no new requests
or captures. Do not infer that offline loopback is impossible yet; no online
read/pause control has established that automatic sync is configured/triggered.
Next discriminating experiment is the same sequence online with the same local
URL, to separate a connectivity gate from inactive sync configuration/trigger.

Online control: airplane mode was off with an active default network. After
Steve's repeated read/pause, counters showed 4 MKCOL requests, 1 PUT, 1 successful
upload and 1 preserved .po receipt. Privately passed the actual v11 payload to
the strict Ruby parser in memory; it was accepted without printing raw data or
interpreting reading-event time. This is a real source-format sample, not a
synthetic fixture. No Goodreads operation occurred.

First-sync directory creation is a competing explanation for the earlier
offline result. Repeat the offline read/pause sequence now that initialisation
has succeeded before attributing the result to a network-availability gate.
Counter baseline for that repeat: 1 position receipt / 1 PUT. Do not treat a
reconnection upload as proof that intermediate offline history was retained.

## Additional reference reviewed

Steve supplied https://github.com/ShiroePL/moon-reader-hub . Inspected commit
3a9826b4aa305076bffeba1d7a13a1b51d35a488, specifically webdav/entrypoint.sh,
webdav/Dockerfile, caddy/Caddyfile, docker-compose.yml and docs/setup.md.
It uses standard hacdias/webdav rooted at /data with ordinary configured user
authentication; Caddy forwards requests without a path rewrite. Its documented
Moon+ sync URL is the server root, not a /dav mount. The directory layout is
Apps/Books/.Moon+/Cache for positions. There is no evidence of a special Moon+
authentication workaround in those files. It is a server/VPN deployment, not
evidence of offline on-phone operation. No implementation code was copied.
