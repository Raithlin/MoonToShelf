# Native WebDAV receiver

Original source: GPL-3.0-or-later. Dependencies retain their BSD-style licences
in `LICENSES/`. This module is a library, not a sidecar executable.

Go 1.26; module `moontoshelf.local/receiver`. Bind `./bridge` from this directory.
Pinned x/net and x/mobile versions are in `go.mod`; Android toolchain setup and
packaging belong to the parent build, not this library.

## Mobile API

```go
type Listener interface {
    OnPosition(path string, payload string, receivedAtMillis int64) error
}
func Start(root, username, password string, port int, listener Listener) (*Server, error)
func (*Server) Stop() error
func (*Server) StatsJSON() string
```

Supply an app-private, exclusively owned root and non-empty credentials. Bind is
IPv4 `127.0.0.1` only. Port zero chooses a free port. `StatsJSON` contains `port`,
`running`, `requests`, `receipts`, `failures` and `storageLimited`; counters reset
on restart. `storageLimited` is a sticky boolean set when a storage admission
check rejects a request, cleared only by restarting the receiver. Admission
rejections do not increment `failures` (which retains receipt/callback failure
semantics). Android can use the boolean to offer storage-recovery guidance. Only
Host values `127.0.0.1:<bound port>` and `localhost:<bound port>` are accepted.
Use the endpoint `http://127.0.0.1:<port>/dav` (no trailing slash required).
Every route requires authentication; there is no public health route.

DAV data lives under `root/dav`. A position PUT first writes a private, fsynced,
exclusive JSON receipt under `root/receipts`, then performs the DAV operation.
The receipt contains `path`, base64 `payload` (lossless bytes), and
`receivedAtMillis` (transport receipt time only). Receipt directory metadata is
also synced before proceeding. Failed DAV attempts can therefore have receipts;
receipts do not imply acknowledgement or a reading event. Receipts are retained
across restarts and are not automatically replayed or pruned. The app must own
its retention/reconciliation policy. Storage is private, not encrypted by this
library; use Android app-private storage and the device's storage protection.

Only successful `.po` PUTs invoke the listener, synchronously, with at most
4096 payload bytes. Unknown/malformed content is not interpreted here. A callback
error or panic returns HTTP 500 and keeps the receipt and DAV data. Retried PUTs
produce new receipts; app-level ingestion should handle retries idempotently.
Callbacks must return promptly, must not synchronously call Stop, and must not
throw private error text into diagnostics. The receiver never prints errors,
credentials, file paths or payloads. Shutdown waits up to 35 seconds for requests;
a permanently blocked foreign callback cannot be forcibly interrupted by Go.

Other PUTs have a 4 MiB limit; every non-PUT method has a 64 KiB body limit,
including PROPPATCH, LOCK and methods that do not ordinarily consume bodies.
Declared-length and chunked over-limit bodies return HTTP 413 before DAV mutation.
At most 16 authenticated requests may process/buffer bodies or wait for DAV;
excess requests return HTTP 503 rather than queueing. DAV operations (including
reads, mutators and synchronous callbacks) are serialised. Annotation `.an` files remain ordinary DAV files and do
not trigger observations. GET responses stream directly; only small position PUT
responses are recorded. Go `os.Root` confines DAV filesystem access, including
symlink escape prevention. No upstream proxy is implemented.

## Persistent storage admission

The combined `dav` and `receipts` trees have a 64 MiB logical-file-byte cap and
a 4096-entry cap (files, symlinks and nested directories; the two fixed root
directories are excluded). Directory allocation overhead and filesystem block
rounding are not represented by the byte cap; the entry cap bounds their growth.
Receipts count in full, including JSON/base64 overhead. Each storage-growing
operation rescans both trees while holding the DAV mutex, using fixed-size
directory batches. Existing data, including failed-attempt receipts and partial
I/O-failure files, is therefore accounted for after restart without an index.
The app must not concurrently modify these exclusively owned trees.

Before any write, PUT reserves the complete incoming payload plus a new entry;
position PUT also reserves the exact encoded receipt plus its entry. COPY
reserves the entire measured source tree before creating/removing anything.
MKCOL and LOCK reserve an entry (LOCK may create an empty resource). Admission
is conservative: replacement/depth-zero COPY, overwrites and LOCK refreshes may
be rejected even when the net final growth would fit. COPY to a descendant or
from the DAV root is rejected, and COPY is refused if the DAV tree contains
symlinks, preventing alias/recursive-copy amplification. PROPPATCH does not
persist dead properties with this filesystem implementation. MOVE only renames
or removes entries and cannot add stored bytes or entries.

Admission failures return HTTP 507 before receipt creation or DAV mutation;
unmeasurable/unsafe COPY sources and unreadable storage also fail closed with
507. DELETE, UNLOCK, MOVE and reads remain available at/above the caps, allowing
recovery without automatically deleting history. A full byte cap rejects new
storage operations even when their body is empty. Retention/reconciliation is
still an explicit app/user decision: no receipts are pruned here. Ordinary
filesystem I/O failures are not transactional and can leave bounded partial
files; they are counted on the next admission check. Durable receipt fsync,
directory fsync and callback-before-success semantics are unchanged.

## Bounded DAV lock state

LOCK remains supported through a bounded wrapper around the upstream in-memory
lock system. At most 128 locks are retained, including the temporary locks that
DAV uses for ordinary writes and MOVE/COPY conflict checks. Each owner's XML is
limited to 4096 bytes (within the existing 64 KiB LOCK body cap). Capacity or
owner-limit rejection returns HTTP 423, using the upstream `ErrLocked` mapping;
it does not set `storageLimited` or alter the receipt/callback failure counter.

Infinite, omitted and longer valid timeouts are reduced to five minutes on
creation and refresh; shorter valid timeouts remain unchanged. Responses advertise
the granted timeout. Locks are process-local and disappear on restart. DELETE
with a lock token does not remove the lock, as required by the upstream lock
semantics: it remains counted until UNLOCK or expiry. Expired capacity is reclaimed
on the next lock-system operation, without an accumulating timer/goroutine per
lock. Confirmed/held locks remain counted until released; upstream conflict,
refresh and UNLOCK behaviour is preserved. Temporary locks release their slots
at request completion, including failed operations. At full capacity, ordinary
operations needing temporary locks can also return 423; UNLOCK, expiry or restart
allows recovery. No lock or reading history is persisted/deleted by this policy.

## Host verification

```sh
GOPROXY=off go test -race ./...
GOPROXY=off go vet ./...
GOPROXY=off go mod verify
```

Protocol tests use real loopback net/http servers, not mocked DAV handlers;
the deterministic overload test uses an in-process blocking handler. They cover
both mount spellings, PROPFIND/MKCOL/PUT/GET, auth and Host rejection, byte
preservation, private durable receipts before callbacks, callback failure,
upload caps, confined storage, duplicate binding, stop/restart and concurrent
uploads; all-method declared/chunked body limits; overload rejection; byte and
entry quotas including receipt bytes, COPY and LOCK; no-write quota rejection;
restart accounting and recovery deletion. These tests do not establish Android binding, APK build, device
compatibility, Moon+ operation, background reliability or F-Droid acceptance.
