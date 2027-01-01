// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"bytes"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
)

type observer struct {
	mu    sync.Mutex
	calls int
	fail  bool
	root  string
	t     *testing.T
}

func (o *observer) OnPosition(path, payload string, at int64) error {
	o.mu.Lock()
	defer o.mu.Unlock()
	files, _ := os.ReadDir(filepath.Join(o.root, "receipts"))
	if len(files) == 0 {
		o.t.Error("callback before receipt")
	}
	if path != "/dav/books/test.po" || payload != "malformed position" || at <= 0 {
		o.t.Error("callback data differs")
	}
	o.calls++
	if o.fail {
		return errors.New("private callback failure")
	}
	return nil
}
func launch(t *testing.T, fail bool) (*Server, *observer, string) {
	t.Helper()
	root := t.TempDir()
	o := &observer{root: root, t: t, fail: fail}
	s, err := Start(root, "user", "secret", 0, o)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { s.Stop() })
	var stats struct{ Port int }
	if err = json.Unmarshal([]byte(s.StatsJSON()), &stats); err != nil || stats.Port == 0 {
		t.Fatal("missing port", err)
	}
	return s, o, "http://127.0.0.1:" + strconv.Itoa(stats.Port)
}
func request(t *testing.T, base, method, path, body string, auth bool, host string) (int, string) {
	t.Helper()
	r, _ := http.NewRequest(method, base+path, strings.NewReader(body))
	if auth {
		r.SetBasicAuth("user", "secret")
	}
	if host != "" {
		r.Host = host
	}
	if method == "PROPFIND" {
		r.Header.Set("Depth", "1")
	}
	resp, err := http.DefaultClient.Do(r)
	if err != nil {
		t.Fatal(err)
	}
	defer resp.Body.Close()
	b, _ := io.ReadAll(resp.Body)
	return resp.StatusCode, string(b)
}
func TestDAVRoundtrip(t *testing.T) {
	s, o, base := launch(t, false)
	for _, path := range []string{"/dav", "/dav/"} {
		code, _ := request(t, base, "PROPFIND", path, "", true, "")
		if code != 207 {
			t.Fatalf("root %s: %d", path, code)
		}
	}
	for _, tc := range []struct {
		method, path, body string
		want               int
	}{{"MKCOL", "/dav/books", "", 201}, {"PUT", "/dav/books/test.an", "annotation", 201}, {"GET", "/dav/books/test.an", "", 200}, {"PUT", "/dav/books/test.po", "malformed position", 201}, {"GET", "/dav/books/test.po", "", 200}} {
		code, body := request(t, base, tc.method, tc.path, tc.body, true, "")
		if code != tc.want {
			t.Fatalf("%s: %d %s", tc.method, code, body)
		}
		if tc.method == "GET" && body != map[string]string{"/dav/books/test.po": "malformed position", "/dav/books/test.an": "annotation"}[tc.path] {
			t.Fatal("changed bytes")
		}
	}
	if o.calls != 1 {
		t.Fatal(o.calls)
	}
	code, _ := request(t, base, "GET", "/dav/books/test.po", "", false, "")
	if code != 401 {
		t.Fatal(code)
	}
	code, _ = request(t, base, "GET", "/dav/", "", true, "evil.example")
	if code != 403 {
		t.Fatal(code)
	}
	code, _ = request(t, base, "PROPFIND", "/dav/", "", true, strings.Replace(base, "http://127.0.0.1:", "localhost:", 1))
	if code >= 400 {
		t.Fatal(code)
	}
	var st struct{ Port int }
	json.Unmarshal([]byte(s.StatsJSON()), &st)
	if _, err := Start(t.TempDir(), "user", "secret", st.Port, o); err == nil {
		t.Fatal("duplicate bind")
	}
	if err := s.Stop(); err != nil {
		t.Fatal(err)
	}
	s2, err := Start(o.root, "user", "secret", st.Port, o)
	if err != nil {
		t.Fatal(err)
	}
	s2.Stop()
}
func TestFailureAndBounds(t *testing.T) {
	_, o, base := launch(t, true)
	request(t, base, "MKCOL", "/dav/books", "", true, "")
	code, body := request(t, base, "PUT", "/dav/books/test.po", "malformed position", true, "")
	if code < 400 || strings.Contains(body, "private") {
		t.Fatal(code, body)
	}
	files, _ := os.ReadDir(filepath.Join(o.root, "receipts"))
	if len(files) != 1 {
		t.Fatal("lost receipt")
	}
	for _, tc := range []struct {
		path string
		n    int
	}{{"/dav/books/large.po", 4097}, {"/dav/books/large.an", 4*1024*1024 + 1}} {
		code, _ = request(t, base, "PUT", tc.path, string(bytes.Repeat([]byte{'x'}, tc.n)), true, "")
		if code != 413 {
			t.Fatal(code)
		}
		code, _ = request(t, base, "GET", tc.path, "", true, "")
		if code != 404 {
			t.Fatal("oversize stored", code)
		}
	}
}
func TestStorageConfinementAndAuthentication(t *testing.T) {
	s, o, base := launch(t, false)
	outside := t.TempDir()
	if err := os.WriteFile(filepath.Join(outside, "secret"), []byte("outside"), 0600); err != nil {
		t.Fatal(err)
	}
	if err := os.Symlink(outside, filepath.Join(o.root, "dav", "escape")); err != nil {
		t.Fatal(err)
	}
	code, body := request(t, base, "GET", "/dav/escape/secret", "", true, "")
	if code < 400 || body == "outside" {
		t.Fatal("escaped storage")
	}
	for _, p := range []string{"/dav", "/dav/", "/health"} {
		r, _ := http.NewRequest("PROPFIND", base+p, nil)
		r.SetBasicAuth("user", "wrong")
		resp, err := http.DefaultClient.Do(r)
		if err != nil {
			t.Fatal(err)
		}
		resp.Body.Close()
		if resp.StatusCode != 401 {
			t.Fatal(resp.StatusCode)
		}
	}
	for _, host := range []string{"localhost:1", "127.0.0.1.evil:80", "[::1]:80"} {
		code, _ = request(t, base, "PROPFIND", "/dav", "", true, host)
		if code != 403 {
			t.Fatal(code)
		}
	}
	request(t, base, "MKCOL", "/dav/books", "", true, "")
	code, _ = request(t, base, "PUT", "/dav/books/test.po", "malformed position", true, "")
	if code != 201 {
		t.Fatal(code)
	}
	entries, _ := os.ReadDir(filepath.Join(o.root, "receipts"))
	b, err := os.ReadFile(filepath.Join(o.root, "receipts", entries[0].Name()))
	if err != nil {
		t.Fatal(err)
	}
	var receipt struct {
		Path             string
		Payload          []byte
		ReceivedAtMillis int64
	}
	if err = json.Unmarshal(b, &receipt); err != nil || string(receipt.Payload) != "malformed position" || receipt.Path != "/dav/books/test.po" || receipt.ReceivedAtMillis <= 0 {
		t.Fatal("invalid receipt")
	}
	for _, dir := range []string{o.root, filepath.Join(o.root, "dav"), filepath.Join(o.root, "receipts")} {
		st, err := os.Stat(dir)
		if err != nil || st.Mode().Perm() != 0700 {
			t.Fatal("non-private storage")
		}
	}
	if strings.Contains(s.StatsJSON(), "test.po") || strings.Contains(s.StatsJSON(), "secret") {
		t.Fatal("private diagnostics")
	}
}

func TestConcurrent(t *testing.T) {
	s, o, base := launch(t, false)
	request(t, base, "MKCOL", "/dav/books", "", true, "")
	var wg sync.WaitGroup
	for range 12 {
		wg.Go(func() {
			code, _ := request(t, base, "PUT", "/dav/books/test.po", "malformed position", true, "")
			if code != 201 && code != 204 {
				t.Error(code)
			}
			_ = s.StatsJSON()
		})
	}
	wg.Wait()
	if o.calls != 12 {
		t.Fatal(o.calls)
	}
}
