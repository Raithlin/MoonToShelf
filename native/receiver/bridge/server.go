// SPDX-License-Identifier: GPL-3.0-or-later
// Package bridge provides an authenticated, device-local WebDAV receiver.
package bridge

import (
	"bytes"
	"context"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/json"
	"errors"
	"io"
	"log"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"golang.org/x/net/webdav"
)

// Listener receives transport observations, not inferred reading events.
// An error prevents acknowledgement; the durable receipt remains available.
type Listener interface {
	OnPosition(path string, payload string, receivedAtMillis int64) error
}

// Server owns one loopback listener. Its methods are safe for concurrent use.
type Server struct {
	http                         *http.Server
	files                        *os.Root
	receipts                     *os.Root
	port                         int
	listener                     Listener
	user, pass                   [32]byte
	requests, received, failures atomic.Int64
	running                      atomic.Bool
	positions                    sync.Mutex
	stop                         sync.Once
	stopErr                      error
	done                         chan struct{}
}

// Start binds only IPv4 loopback. Port zero selects an available port, reported
// by StatsJSON. Root must be private application storage, not shared storage.
func Start(root, username, password string, port int, listener Listener) (*Server, error) {
	if root == "" || username == "" || password == "" || listener == nil || port < 0 || port > 65535 {
		return nil, errors.New("invalid receiver configuration")
	}
	if err := os.MkdirAll(root, 0700); err != nil {
		return nil, errors.New("storage unavailable")
	}
	// Reject symlink roots and storage subdirectories before opening capability roots.
	for _, p := range []string{root, filepath.Join(root, "dav"), filepath.Join(root, "receipts")} {
		if err := os.MkdirAll(p, 0700); err != nil {
			return nil, errors.New("storage unavailable")
		}
		st, err := os.Lstat(p)
		if err != nil || !st.IsDir() || st.Mode()&os.ModeSymlink != 0 {
			return nil, errors.New("unsafe storage")
		}
		if err = os.Chmod(p, 0700); err != nil {
			return nil, errors.New("storage unavailable")
		}
	}
	files, err := os.OpenRoot(filepath.Join(root, "dav"))
	if err != nil {
		return nil, errors.New("storage unavailable")
	}
	receipts, err := os.OpenRoot(filepath.Join(root, "receipts"))
	if err != nil {
		files.Close()
		return nil, errors.New("storage unavailable")
	}
	ln, err := net.Listen("tcp4", net.JoinHostPort("127.0.0.1", strconv.Itoa(port)))
	if err != nil {
		files.Close()
		receipts.Close()
		return nil, errors.New("loopback port unavailable")
	}
	s := &Server{files: files, receipts: receipts, port: ln.Addr().(*net.TCPAddr).Port, listener: listener, user: sha256.Sum256([]byte(username)), pass: sha256.Sum256([]byte(password)), done: make(chan struct{})}
	dav := &webdav.Handler{Prefix: "/dav", FileSystem: rootFS{files}, LockSystem: webdav.NewMemLS()}
	s.http = &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { s.serve(dav, w, r) }), ReadHeaderTimeout: 5 * time.Second, ReadTimeout: 30 * time.Second, WriteTimeout: 30 * time.Second, IdleTimeout: 30 * time.Second, MaxHeaderBytes: 16 * 1024, ErrorLog: log.New(io.Discard, "", 0)}
	s.running.Store(true)
	go func() { defer close(s.done); defer s.running.Store(false); _ = s.http.Serve(ln) }()
	return s, nil
}

func (s *Server) serve(dav http.Handler, w http.ResponseWriter, r *http.Request) {
	s.requests.Add(1)
	host, port, err := net.SplitHostPort(r.Host)
	if err != nil || (host != "127.0.0.1" && host != "localhost") || port != strconv.Itoa(s.port) {
		http.Error(w, "invalid host", 403)
		return
	}
	u, p, ok := r.BasicAuth()
	uh, ph := sha256.Sum256([]byte(u)), sha256.Sum256([]byte(p))
	valid := subtle.ConstantTimeCompare(uh[:], s.user[:]) & subtle.ConstantTimeCompare(ph[:], s.pass[:])
	if !ok || valid != 1 {
		w.Header().Set("WWW-Authenticate", `Basic realm="MoonToShelf"`)
		http.Error(w, "authentication required", 401)
		return
	}
	if r.URL.Path != "/dav" && !strings.HasPrefix(r.URL.Path, "/dav/") {
		http.NotFound(w, r)
		return
	}
	if r.Method != "PUT" {
		dav.ServeHTTP(w, r)
		return
	}
	position := strings.EqualFold(path.Ext(r.URL.Path), ".po")
	limit := int64(4 * 1024 * 1024)
	if position {
		limit = 4096
	}
	body, err := io.ReadAll(io.LimitReader(r.Body, limit+1))
	if err != nil {
		http.Error(w, "upload failed", 400)
		return
	}
	if int64(len(body)) > limit {
		http.Error(w, "upload too large", 413)
		return
	}
	r.Body = io.NopCloser(bytes.NewReader(body))
	r.ContentLength = int64(len(body))
	if !position {
		dav.ServeHTTP(w, r)
		return
	}
	s.positions.Lock()
	defer s.positions.Unlock()
	at := time.Now().UnixMilli()
	if err = s.receipt(r.URL.Path, body, at); err != nil {
		s.failures.Add(1)
		http.Error(w, "receipt failed", 500)
		return
	}
	s.received.Add(1)
	// Only small position PUT responses are buffered; GET streams directly.
	recorder := httptest.NewRecorder()
	dav.ServeHTTP(recorder, r)
	if recorder.Code >= 200 && recorder.Code < 300 {
		if err = s.notify(r.URL.Path, string(body), at); err != nil {
			s.failures.Add(1)
			http.Error(w, "position callback failed", 500)
			return
		}
	}
	for key, values := range recorder.Header() {
		for _, value := range values {
			w.Header().Add(key, value)
		}
	}
	w.WriteHeader(recorder.Code)
	_, _ = w.Write(recorder.Body.Bytes())
}
func (s *Server) notify(path, payload string, at int64) (err error) {
	defer func() {
		if recover() != nil {
			err = errors.New("listener failed")
		}
	}()
	return s.listener.OnPosition(path, payload, at)
}
func (s *Server) receipt(path string, body []byte, at int64) error {
	// []byte is base64 in JSON, retaining even malformed UTF-8 without loss.
	data, err := json.Marshal(struct {
		Path             string `json:"path"`
		Payload          []byte `json:"payload"`
		ReceivedAtMillis int64  `json:"receivedAtMillis"`
	}{path, body, at})
	if err != nil {
		return err
	}
	// Exclusive creation avoids overwriting observations, including across restarts.
	name := ""
	var f *os.File
	for i := 0; i < 100; i++ {
		name = strconv.FormatInt(time.Now().UnixNano(), 10) + "-" + strconv.Itoa(i) + ".json"
		f, err = s.receipts.OpenFile(name, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
		if !errors.Is(err, os.ErrExist) {
			break
		}
	}
	if err != nil {
		return err
	}
	_, err = f.Write(data)
	if err == nil {
		err = f.Sync()
	}
	closeErr := f.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}
	dir, err := s.receipts.Open(".")
	if err != nil {
		return err
	}
	defer dir.Close()
	return dir.Sync()
}

// Stop waits for active requests and closes storage. It is idempotent.
func (s *Server) Stop() error {
	s.stop.Do(func() {
		ctx, cancel := context.WithTimeout(context.Background(), 35*time.Second)
		defer cancel()
		s.stopErr = s.http.Shutdown(ctx)
		if s.stopErr != nil {
			_ = s.http.Close()
		}
		<-s.done
		_ = s.files.Close()
		_ = s.receipts.Close()
	})
	return s.stopErr
}

// StatsJSON returns aggregate counters and the bound port, never payloads or names.
func (s *Server) StatsJSON() string {
	b, _ := json.Marshal(struct {
		Port     int   `json:"port"`
		Running  bool  `json:"running"`
		Requests int64 `json:"requests"`
		Receipts int64 `json:"receipts"`
		Failures int64 `json:"failures"`
	}{s.port, s.running.Load(), s.requests.Load(), s.received.Load(), s.failures.Load()})
	return string(b)
}

type rootFS struct{ root *os.Root }

func localName(n string) string { return strings.TrimPrefix(path.Clean("/"+n), "/") }
func (f rootFS) Mkdir(_ context.Context, n string, _ os.FileMode) error {
	return f.root.Mkdir(localName(n), 0700)
}
func (f rootFS) OpenFile(_ context.Context, n string, flag int, _ os.FileMode) (webdav.File, error) {
	n = localName(n)
	if n == "" {
		n = "."
	}
	return f.root.OpenFile(n, flag, 0600)
}
func (f rootFS) RemoveAll(_ context.Context, n string) error {
	n = localName(n)
	if n == "" {
		return os.ErrPermission
	}
	return f.root.RemoveAll(n)
}
func (f rootFS) Rename(_ context.Context, old, new string) error {
	return f.root.Rename(localName(old), localName(new))
}
func (f rootFS) Stat(_ context.Context, n string) (os.FileInfo, error) {
	n = localName(n)
	if n == "" {
		n = "."
	}
	return f.root.Stat(n)
}
