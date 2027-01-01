# Optional upstream WebDAV passthrough

## Requirement and status

Steve requires an optional upstream WebDAV destination because our local
receiver occupies Moon+'s reading-position sync interface. Installing this app
must not force a user to give up their existing cross-device synchronisation.

**Required feature, not implemented.** Neither the ADB diagnostic nor the
archived Ruby prototype forwards upstream requests. No real upstream has been
configured or contacted, and no credentials have been requested.

## Product behaviour

- **Local-only mode:** the existing self-contained target remains supported.
  No upstream account or external server is needed for local reading records,
  confirmation and export.
- **Passthrough mode:** the user provides their own upstream WebDAV base URL
  and credentials. Moon+ still points to the app's loopback endpoint; the app
  observes relevant traffic locally and preserves upstream sync functionality.
- Scope is **two-way sync access**, not merely copying outgoing position files.
  A position updated on another device must be available to Moon+ when it reads
  through this app. The app does not become a second ebook manager or an EPUB
  storage server by default.
- Reading decisions and Goodreads export remain separate. Forwarding a file
  never confirms a start, completion, date, Goodreads import or group activity.

## Transport requirements

1. Preserve file payload bytes and relative resource identity. Forward unknown
   Moon+ formats and relevant annotation/sync files too; our progress parser
   rejecting a payload must not silently drop the user's normal sync data.
2. Support the request/response behaviour Moon+ actually uses, including reads,
   writes, collection creation and metadata queries. Do not implement an
   upload-only hook and label it transparent WebDAV passthrough. Use established
   DAV/proxy/client libraries rather than a handwritten protocol.
3. Translate local mount paths to the user's upstream base path consistently,
   including escaped names, spaces, plus signs, Unicode, trailing-slash handling,
   DAV hrefs and applicable Destination headers. Do not send the loopback mount
   prefix upstream accidentally or follow destinations outside the configured
   origin/base without a deliberate policy.
4. Preserve relevant upstream status, conditional-request semantics, ETags,
   metadata and supported locking behaviour. Never substitute local receipt
   time or the opaque Moon+ file_id for a remote resource version.
5. Capture local observations independently of upstream parser compatibility
   and availability. Local durability errors and forwarding errors must be
   distinguishable; never report a lost observation or failed upstream write
   as a fully successful sync.
6. Detect/refuse an upstream URL which points back into our own receiver. Do not
   create a forwarding loop. Do not expose an arbitrary remote proxy to other
   apps or the network.

## Reliability contract — settle before implementation

The acknowledged-write boundary is consequential and is not decided merely by
calling this feature passthrough:

- A transparent online proxy normally reports the actual upstream operation
  result. A durable local capture is not proof of remote success.
- If offline buffering/deferred forwarding is supported, persist an outbox
  before any local acceptance response and label the remote state pending.
  Do not make a cached response appear to confirm an upstream write.
- Preserve per-resource ordering and identity across retries/restarts. An
  uncertain remote outcome requires reconciliation; do not blindly replay old
  uploads over a newer remote position from another device.
- Select and test a conflict policy using actual remote version evidence, not
  percentage maxima, upload receipt order across devices or guessed timestamps.
  Ambiguous conflicts must be visible rather than silently discarded.
- Show at least local capture state and upstream state separately, with actionable
  authentication, connectivity, storage and conflict errors.

Queue/acknowledgement/cache/conflict choices require a design checkpoint with
Steve before production implementation. No promise of an offline multi-device
merge algorithm has been made by recording this requirement.

## Credentials and privacy

Keep local receiver authentication distinct from upstream credentials. Do not
forward Moon+'s local Authorization header as the remote credential by accident.
Store upstream credentials using Android's appropriate private/key-backed
facilities; exclude them from CSV export, logs, Git and diagnostic snapshots.
Validate upstream TLS and do not forward credentials to an unrelated redirect
origin. Support user-controlled LAN/self-hosted upstreams without turning off
certificate validation globally. No telemetry or obligatory hosted service.

## Acceptance scenarios

- With no upstream configured, local operation remains self-contained.
- With two synthetic clients and a test DAV server, device A writes a position;
  device B reads the same bytes through the app. Reverse the direction and check
  updated content and remote version metadata, not just that PUT returned 2xx.
- Repeated uploads, unknown position formats and annotation files still reach
  upstream without being rewritten or converted into reading decisions.
- A destination under a non-root DAV path works with nested/escaped filenames
  and collection-root requests both with and without a trailing slash.
- Authentication failures and unavailable upstream do not masquerade as success
  or erase a durable local observation.
- Exercise crashes, timeouts after a remote write, reconnects, retries and
  concurrent changes from another device against the chosen delivery contract.
- Refuse self-forwarding and verify credential/TLS/redirect isolation. Keep all
  test books, credentials and captures synthetic and outside release artefacts.

Use authorised test servers first. Do not modify a user's existing upstream
library or sync configuration without specific permission and a recovery plan.
