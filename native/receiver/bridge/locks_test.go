// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"fmt"
	"io"
	"net/http"
	"strings"
	"testing"
)

func lockRequest(t *testing.T, base, method, name, body, token string) (int, string, string) {
	t.Helper()
	r, err := http.NewRequest(method, base+"/dav/"+name, strings.NewReader(body))
	if err != nil {
		t.Fatal(err)
	}
	r.SetBasicAuth("user", "secret")
	if method == "LOCK" {
		r.Header.Set("Timeout", "Infinite")
	}
	if token != "" {
		if method == "UNLOCK" {
			r.Header.Set("Lock-Token", token)
		} else {
			r.Header.Set("If", "("+token+")")
		}
	}
	resp, err := http.DefaultClient.Do(r)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	data, _ := io.ReadAll(resp.Body)
	return resp.StatusCode, resp.Header.Get("Lock-Token"), string(data)
}
func lockBody(owner string) string {
	return `<D:lockinfo xmlns:D="DAV:"><D:lockscope><D:exclusive/></D:lockscope><D:locktype><D:write/></D:locktype><D:owner>` + owner + `</D:owner></D:lockinfo>`
}

func TestDeletedResourcesCannotAccumulateUnlimitedLocks(t *testing.T) {
	_, _, base := launch(t, false)
	var firstToken string
	for i := 0; i < 128; i++ {
		name := fmt.Sprintf("locked-%d", i)
		code, token, body := lockRequest(t, base, "LOCK", name, lockBody(strings.Repeat("x", 4096)), "")
		if code != 201 || token == "" {
			t.Fatalf("LOCK %d: %d", i, code)
		}
		if !strings.Contains(body, "Second-300") {
			t.Errorf("unbounded lifetime %d", i)
		}
		if i == 0 {
			firstToken = token
		}
		code, _, _ = lockRequest(t, base, "DELETE", name, "", token)
		if code != 204 {
			t.Fatalf("DELETE %d: %d", i, code)
		}
	}
	code, _, _ := lockRequest(t, base, "LOCK", "over-cap", lockBody("owner"), "")
	if code != 423 {
		t.Errorf("retained lock cap bypass: %d", code)
	}
	code, _, _ = lockRequest(t, base, "UNLOCK", "locked-0", "", firstToken)
	if code != 204 {
		t.Fatal("unlock", code)
	}
	code, _, _ = lockRequest(t, base, "LOCK", "after-unlock", lockBody("owner"), "")
	if code != 201 {
		t.Fatal("capacity not released", code)
	}
}
func TestLockOwnerBound(t *testing.T) {
	_, _, base := launch(t, false)
	code, _, _ := lockRequest(t, base, "LOCK", "large-owner", lockBody(strings.Repeat("x", 4097)), "")
	if code != 423 {
		t.Fatal("large owner retained", code)
	}
}
