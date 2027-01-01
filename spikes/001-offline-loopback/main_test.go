package main

import (
	"bytes"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"testing"
)

func TestWebDAVRoundTripAndReceiptArchive(t *testing.T) {
	root := t.TempDir()
	handler, err := newProbe(root)
	if err != nil {
		t.Fatal(err)
	}
	for _, path := range []string{"/dav/Apps", "/dav/Apps/Books", "/dav/Apps/Books/.Moon+", "/dav/Apps/Books/.Moon+/Cache"} {
		out := httptest.NewRecorder()
		handler.ServeHTTP(out, httptest.NewRequest("MKCOL", "http://127.0.0.1:8765"+path, nil))
		if out.Code != 201 {
			t.Fatalf("MKCOL returned %d", out.Code)
		}
	}
	url := "http://127.0.0.1:8765/dav/Apps/Books/.Moon+/Cache/synthetic.epub.po"
	payload := "1703471974608*35@2#20432:73.2%"
	for index := 0; index < 2; index++ {
		out := httptest.NewRecorder()
		handler.ServeHTTP(out, httptest.NewRequest("PUT", url, bytes.NewBufferString(payload)))
		if out.Code != 201 && out.Code != 204 {
			t.Fatalf("PUT returned %d", out.Code)
		}
	}
	out := httptest.NewRecorder()
	handler.ServeHTTP(out, httptest.NewRequest("GET", url, nil))
	if out.Code != 200 || out.Body.String() != payload {
		t.Fatal("GET did not return the written position")
	}
	files, err := filepath.Glob(filepath.Join(root, "receipts", "*.po"))
	if err != nil || len(files) != 2 {
		t.Fatalf("want two captured uploads, got %d", len(files))
	}
	for _, file := range files {
		body, err := os.ReadFile(file)
		if err != nil || string(body) != payload {
			t.Fatal("receipt differs from upload")
		}
	}
	stats := httptest.NewRecorder()
	handler.ServeHTTP(stats, httptest.NewRequest("GET", "http://127.0.0.1:8765/probe-status", nil))
	if bytes.Contains(stats.Body.Bytes(), []byte(payload)) || bytes.Contains(stats.Body.Bytes(), []byte("synthetic")) {
		t.Fatal("status leaked a payload or filename")
	}
	if !bytes.Contains(stats.Body.Bytes(), []byte(`"position_receipts":2`)) {
		t.Fatal("status did not count receipts")
	}
}

func TestRejectsOversizedUploadsAndNonLoopbackHosts(t *testing.T) {
	handler, err := newProbe(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	out := httptest.NewRecorder()
	handler.ServeHTTP(out, httptest.NewRequest("PUT", "http://127.0.0.1:8765/dav/oversized.po", io.LimitReader(zeroReader{}, maxUpload+1)))
	if out.Code != 413 {
		t.Fatalf("want 413, got %d", out.Code)
	}
	out = httptest.NewRecorder()
	handler.ServeHTTP(out, httptest.NewRequest("GET", "http://evil.example/probe-status", nil))
	if out.Code != http.StatusForbidden {
		t.Fatal("unexpected host accepted")
	}
}

type zeroReader struct{}

func TestRootPathCategoryCountersDoNotLeakNames(t *testing.T) {
	handler, err := newProbe(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	for _, path := range []string{"/", "/dav", "/unrecognised-private-book-name"} {
		out := httptest.NewRecorder()
		handler.ServeHTTP(out, httptest.NewRequest("PROPFIND", "http://127.0.0.1:8765"+path, nil))
	}
	out := httptest.NewRecorder()
	handler.ServeHTTP(out, httptest.NewRequest("GET", "http://127.0.0.1:8765/probe-status", nil))
	for _, key := range []string{`"path_root":1`, `"path_dav_without_slash":1`, `"path_other":1`} {
		if !bytes.Contains(out.Body.Bytes(), []byte(key)) {
			t.Fatalf("missing diagnostic %s", key)
		}
	}
	if bytes.Contains(out.Body.Bytes(), []byte("private-book")) {
		t.Fatal("path leaked into diagnostics")
	}
}

func TestWebDAVCollectionRootWorksWithAndWithoutTrailingSlash(t *testing.T) {
	handler, err := newProbe(t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	for _, path := range []string{"/dav", "/dav/"} {
		out := httptest.NewRecorder()
		request := httptest.NewRequest("PROPFIND", "http://127.0.0.1:8765"+path, nil)
		request.Header.Set("Depth", "1")
		handler.ServeHTTP(out, request)
		if out.Code != http.StatusMultiStatus {
			t.Fatalf("collection root %s: want 207, got %d", path, out.Code)
		}
	}
	for _, path := range []string{"/", "/dav-other"} {
		out := httptest.NewRecorder()
		handler.ServeHTTP(out, httptest.NewRequest("PROPFIND", "http://127.0.0.1:8765"+path, nil))
		if out.Code != 404 {
			t.Fatal("unrelated path was accepted")
		}
	}
}

func (zeroReader) Read(p []byte) (int, error) { clear(p); return len(p), nil }
