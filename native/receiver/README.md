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
`running`, `requests`, `receipts` and `failures`; counters reset on restart. Only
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

Other PUTs have a 4 MiB limit. Over-limit uploads are rejected before DAV mutation,
including chunked bodies. Annotation `.an` files remain ordinary DAV files and do
not trigger observations. GET responses stream directly; only small position PUT
responses are recorded. Go `os.Root` confines DAV filesystem access, including
symlink escape prevention. No upstream proxy is implemented.

## Host verification

```sh
GOPROXY=off go test -race ./...
GOPROXY=off go vet ./...
```

Tests use real loopback net/http servers, not mocked DAV handlers. They cover
both mount spellings, PROPFIND/MKCOL/PUT/GET, auth and Host rejection, byte
preservation, private durable receipts before callbacks, callback failure,
upload caps, confined storage, duplicate binding, stop/restart and concurrent
uploads. These tests do not establish Android binding, APK build, device
compatibility, Moon+ operation, background reliability or F-Droid acceptance.
