// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"encoding/json"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestAllMethodBodiesBounded(t *testing.T) {
	_, _, base := launch(t, false)
	for _, method := range []string{"PROPPATCH", "PROPFIND", "MKCOL", "COPY", "GET", "LOCK"} {
		for _, chunked := range []bool{false, true} {
			r, _ := http.NewRequest(method, base+"/dav", strings.NewReader(strings.Repeat("x", 64*1024+1)))
			r.SetBasicAuth("user", "secret")
			if chunked {
				r.ContentLength = -1
			}
			resp, err := http.DefaultClient.Do(r)
			if err != nil {
				t.Fatal(err)
			}
			io.Copy(io.Discard, resp.Body)
			resp.Body.Close()
			if resp.StatusCode != 413 {
				t.Errorf("%s chunked=%v: %d", method, chunked, resp.StatusCode)
			}
		}
	}
}

func TestPersistentQuotaAndRecovery(t *testing.T) {
	s, o, base := launch(t, false)
	// A sparse pre-existing file exercises accounting without large allocations.
	f, err := os.Create(filepath.Join(o.root, "dav", "full"))
	if err != nil {
		t.Fatal(err)
	}
	if err = f.Truncate(64 * 1024 * 1024); err != nil {
		t.Fatal(err)
	}
	f.Close()
	for _, tc := range []struct{ method, path, body string }{{"PUT", "/dav/new", "x"}, {"PUT", "/dav/missing/test.po", "x"}, {"MKCOL", "/dav/newdir", ""}} {
		code, _ := request(t, base, tc.method, tc.path, tc.body, true, "")
		if code != 507 {
			t.Errorf("%s: %d", tc.method, code)
		}
	}
	var stats struct {
		StorageLimited bool
		Failures       int64
	}
	json.Unmarshal([]byte(s.StatsJSON()), &stats)
	if !stats.StorageLimited || stats.Failures != 0 {
		t.Errorf("unsafe stats: %+v", stats)
	}
	receipts, _ := os.ReadDir(filepath.Join(o.root, "receipts"))
	if len(receipts) != 0 {
		t.Fatal("quota wrote receipt")
	}
	s.Stop()
	s2, err := Start(o.root, "user", "secret", 0, o)
	if err != nil {
		t.Fatal(err)
	}
	defer s2.Stop()
	base = "http://127.0.0.1:" + portString(s2)
	code, _ := request(t, base, "PUT", "/dav/new", "x", true, "")
	if code != 507 {
		t.Fatal("restart bypass", code)
	}
	code, _ = request(t, base, "DELETE", "/dav/full", "", true, "")
	if code != 204 {
		t.Fatal("cannot recover", code)
	}
	code, _ = request(t, base, "PUT", "/dav/new", "x", true, "")
	if code != 201 {
		t.Fatal(code)
	}
}
func portString(s *Server) string {
	var st struct{ Port json.Number }
	json.Unmarshal([]byte(s.StatsJSON()), &st)
	return st.Port.String()
}

func TestCopyQuotaBeforeMutation(t *testing.T) {
	_, o, base := launch(t, false)
	f, err := os.Create(filepath.Join(o.root, "dav", "source"))
	if err != nil {
		t.Fatal(err)
	}
	f.Truncate(33 * 1024 * 1024)
	f.Close()
	r, _ := http.NewRequest("COPY", base+"/dav/source", nil)
	r.SetBasicAuth("user", "secret")
	r.Header.Set("Destination", base+"/dav/copy")
	resp, err := http.DefaultClient.Do(r)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 507 {
		t.Fatal(resp.StatusCode)
	}
	if _, err = os.Stat(filepath.Join(o.root, "dav", "copy")); !os.IsNotExist(err) {
		t.Fatal("COPY mutated before quota check")
	}
}

func TestReceiptEntryQuota(t *testing.T) {
	s, o, base := launch(t, false)
	for i := 0; i < 4096; i++ {
		f, err := os.CreateTemp(filepath.Join(o.root, "receipts"), "receipt-")
		if err != nil {
			t.Fatal(err)
		}
		f.Close()
	}
	code, _ := request(t, base, "PUT", "/dav/missing/test.po", "x", true, "")
	if code != 507 {
		t.Fatal(code)
	}
	code, _ = request(t, base, "MKCOL", "/dav/new", "", true, "")
	if code != 507 {
		t.Fatal(code)
	}
	var st struct{ StorageLimited bool }
	json.Unmarshal([]byte(s.StatsJSON()), &st)
	if !st.StorageLimited {
		t.Fatal("missing quota signal")
	}
}
