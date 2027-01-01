package main

import (
	"bytes"
	"crypto/sha256"
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"log"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"golang.org/x/net/webdav"
)

const maxUpload int64 = 1024 * 1024

type probe struct {
	dav    http.Handler
	root   string
	mu     sync.Mutex
	counts map[string]int
}

func newProbe(root string) (*probe, error) {
	if root == "" {
		return nil, fmt.Errorf("an explicit private storage directory is required")
	}
	for _, part := range []string{"dav", "receipts"} {
		if err := os.MkdirAll(filepath.Join(root, part), 0700); err != nil {
			return nil, err
		}
	}
	return &probe{root: root, counts: map[string]int{}, dav: &webdav.Handler{
		Prefix: "/dav", FileSystem: webdav.Dir(filepath.Join(root, "dav")), LockSystem: webdav.NewMemLS(),
	}}, nil
}

func (p *probe) count(name string) {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.counts[name]++
}

func (p *probe) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Cache-Control", "no-store")
	if r.Host != "127.0.0.1:8765" && r.Host != "localhost:8765" {
		p.count("rejected_host")
		http.Error(w, "Loopback requests only", http.StatusForbidden)
		return
	}
	if r.Method == "GET" && r.URL.Path == "/probe-status" {
		w.Header().Set("Content-Type", "application/json")
		p.mu.Lock()
		defer p.mu.Unlock()
		json.NewEncoder(w).Encode(p.counts)
		return
	}
	switch {
	case r.URL.Path == "/":
		p.count("path_root")
	case r.URL.Path == "/dav":
		p.count("path_dav_without_slash")
	case strings.HasPrefix(r.URL.Path, "/dav/"):
		p.count("path_dav_prefix")
	case strings.HasPrefix(r.URL.Path, "/Apps/"):
		p.count("path_unprefixed_apps")
	default:
		p.count("path_other")
	}
	if r.URL.Path != "/dav" && !strings.HasPrefix(r.URL.Path, "/dav/") {
		p.count("unrouted_requests")
		http.NotFound(w, r)
		return
	}
	p.count("requests_" + r.Method)
	var body []byte
	if r.Method == "PUT" {
		var err error
		body, err = io.ReadAll(http.MaxBytesReader(w, r.Body, maxUpload))
		if err != nil {
			p.count("uploads_rejected")
			http.Error(w, "Upload exceeds probe limit", http.StatusRequestEntityTooLarge)
			return
		}
		r.Body = io.NopCloser(bytes.NewReader(body))
	}
	out := httptest.NewRecorder()
	p.dav.ServeHTTP(out, r)
	p.count(fmt.Sprintf("responses_%d", out.Code))
	if r.Method == "PUT" && out.Code >= 200 && out.Code < 300 {
		if strings.HasSuffix(strings.ToLower(r.URL.Path), ".po") {
			key := sha256.Sum256([]byte(r.URL.Path))
			file, err := os.CreateTemp(filepath.Join(p.root, "receipts"), fmt.Sprintf("received-%d-%x-*.po", time.Now().UnixNano(), key[:8]))
			if err == nil {
				_, err = file.Write(body)
				if err == nil {
					err = file.Sync()
				}
				closeErr := file.Close()
				if err == nil {
					err = closeErr
				}
			}
			if err != nil {
				p.count("receipt_failures")
				http.Error(w, "Could not preserve the diagnostic receipt", http.StatusInternalServerError)
				return
			}
			p.count("position_receipts")
		}
		p.count("uploads_successful")
	}
	for key, values := range out.Header() {
		for _, value := range values {
			w.Header().Add(key, value)
		}
	}
	w.WriteHeader(out.Code)
	io.Copy(w, out.Body)
}

func main() {
	root := flag.String("root", "", "Private probe storage directory (required)")
	flag.Parse()
	handler, err := newProbe(*root)
	if err != nil {
		log.Fatal("Could not initialise private probe storage")
	}
	server := &http.Server{
		Addr: "127.0.0.1:8765", Handler: handler, ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout: 15 * time.Second, WriteTimeout: 15 * time.Second, IdleTimeout: 30 * time.Second, MaxHeaderBytes: 16 * 1024,
	}
	fmt.Println("Temporary probe listening on 127.0.0.1:8765; filenames and payloads are not logged")
	if err := server.ListenAndServe(); err != nil && err != http.ErrServerClosed {
		log.Fatal("Probe listener stopped")
	}
}
