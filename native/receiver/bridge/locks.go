// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"strconv"
	"strings"
	"sync"
	"time"

	"golang.org/x/net/webdav"
)

const maxLocks = 128
const maxLockOwnerBytes = 4096
const maxLockDuration = 5 * time.Minute

// boundedLocks retains the upstream conflict/held-lock semantics. Accounting
// includes temporary request locks, not just client-created LOCK resources.
// Deleting a resource does not delete its lock; it remains charged until UNLOCK
// or expiry. The expiry map itself cannot grow beyond maxLocks.
type boundedLocks struct {
	mu      sync.Mutex
	inner   webdav.LockSystem
	expires map[string]time.Time
}

func newBoundedLocks() *boundedLocks {
	return &boundedLocks{inner: webdav.NewMemLS(), expires: make(map[string]time.Time)}
}
func lockDuration(d time.Duration) time.Duration {
	if d < 0 || d > maxLockDuration {
		return maxLockDuration
	}
	return d
}

// The handler advertises its input duration, not Create's adjusted duration.
// Normalise valid overlong/default requests before DAV handling too, retaining
// shorter timeouts and leaving invalid headers for the upstream parser.
func boundedLockTimeout(header string) string {
	first, _, _ := strings.Cut(header, ",")
	first = strings.TrimSpace(first)
	if header == "" || first == "Infinite" {
		return "Second-300"
	}
	if strings.HasPrefix(first, "Second-") {
		n, err := strconv.ParseUint(strings.TrimPrefix(first, "Second-"), 10, 32)
		if err == nil && n > 300 {
			return "Second-300"
		}
	}
	return header
}

// A confirmed lock is held outside memLS's expiry heap. Do not discard its
// accounting record until upstream Unlock succeeds (or says it is absent).
func (b *boundedLocks) reap(now time.Time) {
	for token, at := range b.expires {
		if now.Before(at) {
			continue
		}
		err := b.inner.Unlock(now, token)
		if err == nil || err == webdav.ErrNoSuchLock {
			delete(b.expires, token)
		}
	}
}
func (b *boundedLocks) Create(now time.Time, d webdav.LockDetails) (string, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	b.reap(now)
	if len(b.expires) >= maxLocks || len(d.OwnerXML) > maxLockOwnerBytes {
		return "", webdav.ErrLocked
	}
	d.Duration = lockDuration(d.Duration)
	token, err := b.inner.Create(now, d)
	if err == nil {
		b.expires[token] = now.Add(d.Duration)
	}
	return token, err
}
func (b *boundedLocks) Refresh(now time.Time, token string, duration time.Duration) (webdav.LockDetails, error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	b.reap(now)
	d, err := b.inner.Refresh(now, token, lockDuration(duration))
	if err == nil {
		b.expires[token] = now.Add(d.Duration)
	}
	return d, err
}
func (b *boundedLocks) Unlock(now time.Time, token string) error {
	b.mu.Lock()
	defer b.mu.Unlock()
	b.reap(now)
	err := b.inner.Unlock(now, token)
	if err == nil || err == webdav.ErrNoSuchLock {
		delete(b.expires, token)
	}
	return err
}
func (b *boundedLocks) Confirm(now time.Time, n0, n1 string, c ...webdav.Condition) (func(), error) {
	b.mu.Lock()
	defer b.mu.Unlock()
	b.reap(now)
	release, err := b.inner.Confirm(now, n0, n1, c...)
	if err != nil {
		return nil, err
	}
	return func() { b.mu.Lock(); defer b.mu.Unlock(); release() }, nil
}
