// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"fmt"
	"net/http"
	"testing"
	"time"

	"golang.org/x/net/webdav"
)

func TestLockExpiryReclaimsCapacityAndRefreshIsBounded(t *testing.T) {
	b := newBoundedLocks()
	now := time.Unix(1000, 0)
	var token string
	for i := 0; i < maxLocks; i++ {
		var err error
		token, err = b.Create(now, webdav.LockDetails{Root: fmt.Sprintf("/lock-%d", i), Duration: -1, ZeroDepth: true})
		if err != nil {
			t.Fatal(err)
		}
	}
	if _, err := b.Create(now, webdav.LockDetails{Root: "/extra", Duration: -1}); err != webdav.ErrLocked {
		t.Fatal(err)
	}
	details, err := b.Refresh(now.Add(time.Second), token, -1)
	if err != nil || details.Duration != maxLockDuration {
		t.Fatal(details, err)
	}
	if _, err = b.Create(now.Add(maxLockDuration), webdav.LockDetails{Root: "/extra", Duration: time.Second}); err != nil {
		t.Fatal("expired capacity not reclaimed", err)
	}
	if len(b.expires) != 2 {
		t.Fatal("stale accounting", len(b.expires))
	}
	if _, err = b.Refresh(now.Add(maxLockDuration), token, time.Hour); err != nil {
		t.Fatal(err)
	}
	if b.expires[token] != now.Add(2*maxLockDuration) {
		t.Fatal("refresh bypass")
	}
}

func TestConfirmedExpiredLockRemainsChargedUntilRelease(t *testing.T) {
	b := newBoundedLocks()
	now := time.Unix(1000, 0)
	token, err := b.Create(now, webdav.LockDetails{Root: "/held", Duration: time.Second, ZeroDepth: true})
	if err != nil {
		t.Fatal(err)
	}
	release, err := b.Confirm(now, "/held", "", webdav.Condition{Token: token})
	if err != nil {
		t.Fatal(err)
	}
	if err = b.Unlock(now.Add(2*time.Second), token); err != webdav.ErrLocked {
		t.Fatal("held lock discarded", err)
	}
	if len(b.expires) != 1 {
		t.Fatal("held lock not charged")
	}
	release()
	if _, err = b.Create(now.Add(2*time.Second), webdav.LockDetails{Root: "/next", Duration: time.Second}); err != nil {
		t.Fatal(err)
	}
	if len(b.expires) != 1 {
		t.Fatal("released expired lock retained")
	}
	if err = b.Unlock(now.Add(2*time.Second), token); err != webdav.ErrNoSuchLock {
		t.Fatal(err)
	}
}

func TestTemporaryLocksAreReleased(t *testing.T) {
	_, _, base := launch(t, false)
	for i := 0; i < maxLocks+2; i++ {
		failedCode, _ := request(t, base, "PUT", "/dav/missing/temporary", "x", true, "")
		if failedCode != 409 {
			t.Fatalf("failed-operation temporary lock leaked at %d: %d", i, failedCode)
		}
		code, _ := request(t, base, "PUT", "/dav/temporary", "x", true, "")
		if code != 201 && code != 204 {
			t.Fatalf("temporary lock leaked at %d: %d", i, code)
		}
	}
	// MOVE needs two simultaneous temporary locks.
	r, _ := http.NewRequest("MOVE", base+"/dav/temporary", nil)
	r.SetBasicAuth("user", "secret")
	r.Header.Set("Destination", base+"/dav/moved")
	resp, err := http.DefaultClient.Do(r)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 201 {
		t.Fatal(resp.StatusCode)
	}
}

func TestBoundedLockTimeoutPreservesShortAndInvalidValues(t *testing.T) {
	for _, tc := range []struct{ in, want string }{{"", "Second-300"}, {"Infinite", "Second-300"}, {"Second-301, Infinite", "Second-300"}, {"Second-2", "Second-2"}, {"garbage", "garbage"}, {"Second-4294967296", "Second-4294967296"}} {
		if got := boundedLockTimeout(tc.in); got != tc.want {
			t.Errorf("%q: %q", tc.in, got)
		}
	}
}
