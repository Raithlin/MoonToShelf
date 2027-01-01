// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
	"time"
)

func TestReceiptBytesAndFailedDAVAreBounded(t *testing.T) {
	_, o, base := launch(t, false)
	f, err := os.Create(filepath.Join(o.root, "receipts", "old"))
	if err != nil {
		t.Fatal(err)
	}
	if err = f.Truncate(storageBytes - 16); err != nil {
		t.Fatal(err)
	}
	f.Close()
	code, _ := request(t, base, "PUT", "/dav/missing/test.po", "x", true, "")
	if code != 507 {
		t.Fatal(code)
	}
	entries, _ := os.ReadDir(filepath.Join(o.root, "receipts"))
	if len(entries) != 1 {
		t.Fatal("wrote rejected receipt")
	}
}

func TestCopyDescendantAndLockEntryLimit(t *testing.T) {
	_, o, base := launch(t, false)
	request(t, base, "MKCOL", "/dav/books", "", true, "")
	r, _ := http.NewRequest("COPY", base+"/dav/books", nil)
	r.SetBasicAuth("user", "secret")
	r.Header.Set("Destination", base+"/dav/books/nested")
	resp, err := http.DefaultClient.Do(r)
	if err != nil {
		t.Fatal(err)
	}
	resp.Body.Close()
	if resp.StatusCode != 507 {
		t.Fatal(resp.StatusCode)
	}
	if _, err = os.Stat(filepath.Join(o.root, "dav", "books", "nested")); !os.IsNotExist(err) {
		t.Fatal("recursive COPY wrote data")
	}
	for i := 0; i < 4095; i++ {
		f, e := os.CreateTemp(filepath.Join(o.root, "receipts"), "old-")
		if e != nil {
			t.Fatal(e)
		}
		f.Close()
	}
	code, _ := request(t, base, "LOCK", "/dav/new", `<D:lockinfo xmlns:D="DAV:"><D:lockscope><D:exclusive/></D:lockscope><D:locktype><D:write/></D:locktype><D:owner>test</D:owner></D:lockinfo>`, true, "")
	if code != 507 {
		t.Fatal(code)
	}
	if _, err = os.Stat(filepath.Join(o.root, "dav", "new")); !os.IsNotExist(err) {
		t.Fatal("LOCK bypassed quota")
	}
}

func TestProcessingConcurrencyBound(t *testing.T) {
	s, _, _ := launch(t, false)
	gate := make(chan struct{})
	defer close(gate)
	handler := http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { <-gate; w.WriteHeader(200) })
	done := make(chan struct{}, 16)
	invoke := func() *httptest.ResponseRecorder {
		r := httptest.NewRequest("GET", "http://127.0.0.1:"+portString(s)+"/dav", nil)
		r.SetBasicAuth("user", "secret")
		w := httptest.NewRecorder()
		s.serve(handler, w, r)
		return w
	}
	for i := 0; i < 16; i++ {
		go func() { invoke(); done <- struct{}{} }()
	}
	deadline := time.Now().Add(5 * time.Second)
	for len(s.active) != 16 {
		if time.Now().After(deadline) {
			t.Fatal("requests did not reach gate")
		}
		time.Sleep(time.Millisecond)
	}
	if w := invoke(); w.Code != 503 {
		t.Fatal(w.Code)
	}
	for i := 0; i < 16; i++ {
		gate <- struct{}{}
	}
	for i := 0; i < 16; i++ {
		<-done
	}
}
