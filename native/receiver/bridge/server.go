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
	"net/url"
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
	storageLimited               atomic.Bool
	active                       chan struct{}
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
	s := &Server{files: files, receipts: receipts, port: ln.Addr().(*net.TCPAddr).Port, listener: listener, user: sha256.Sum256([]byte(username)), pass: sha256.Sum256([]byte(password)), done: make(chan struct{}), active: make(chan struct{}, 16)}
	dav := &webdav.Handler{Prefix: "/dav", FileSystem: rootFS{files}, LockSystem: newBoundedLocks()}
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
	// Reject overload rather than queueing unbounded body allocations or waiters.
	select {
	case s.active <- struct{}{}:
		defer func() { <-s.active }()
	default:
		http.Error(w, "receiver busy", http.StatusServiceUnavailable)
		return
	}
	position := r.Method == "PUT" && strings.EqualFold(path.Ext(r.URL.Path), ".po")
	limit := int64(4 * 1024 * 1024)
	if r.Method != "PUT" {
		limit = 64 * 1024
	}
	if position {
		limit = 4096
	}
	if r.ContentLength > limit {
		http.Error(w, "request too large", 413)
		return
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
	if r.Method == "LOCK" {
		r.Header.Set("Timeout", boundedLockTimeout(r.Header.Get("Timeout")))
	}
	// One filesystem transaction at a time, including COPY, receipt creation and
	// deletion. The root is exclusively owned; rescan includes persisted receipts
	// after restart and partially written files after an I/O failure.
	s.positions.Lock()
	defer s.positions.Unlock()
	at := time.Now().UnixMilli()
	if !s.admit(r, body, at) {
		s.storageLimited.Store(true)
		http.Error(w, "receiver storage limit reached", http.StatusInsufficientStorage)
		return
	}
	if !position {
		dav.ServeHTTP(w, r)
		return
	}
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
	data, err := receiptData(path, body, at)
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
		Port           int   `json:"port"`
		Running        bool  `json:"running"`
		Requests       int64 `json:"requests"`
		Receipts       int64 `json:"receipts"`
		Failures       int64 `json:"failures"`
		StorageLimited bool  `json:"storageLimited"`
	}{s.port, s.running.Load(), s.requests.Load(), s.received.Load(), s.failures.Load(), s.storageLimited.Load()})
	return string(b)
}

type rootFS struct{ root *os.Root }

const storageBytes int64 = 64 * 1024 * 1024
const storageEntries int64 = 4096

func receiptData(name string, body []byte, at int64) ([]byte, error) {
	return json.Marshal(struct {
		Path             string `json:"path"`
		Payload          []byte `json:"payload"`
		ReceivedAtMillis int64  `json:"receivedAtMillis"`
	}{name, body, at})
}

// usage never follows symlinks and stops once a cap has been exceeded. COPY
// sources containing symlinks are rejected: following one could multiply data
// not represented by the source tree's measured size.
func usage(root *os.Root, name string, copying bool) (bytes, entries int64, err error) {
	// Read directory entries in fixed batches, even for an already oversized
	// tree supplied on restart. Never allocate a whole directory listing.
	var walk func(string) error
	walk = func(p string) error {
		st, e := root.Lstat(p)
		if e != nil {
			return e
		}
		if copying && st.Mode()&os.ModeSymlink != 0 {
			return os.ErrPermission
		}
		if p != "." {
			entries++
			if entries > storageEntries {
				return errors.New("storage limit")
			}
			if !st.IsDir() {
				if st.Size() > storageBytes-bytes {
					return errors.New("storage limit")
				}
				bytes += st.Size()
			}
		}
		if !st.IsDir() {
			return nil
		}
		f, e := root.Open(p)
		if e != nil {
			return e
		}
		defer f.Close()
		for {
			batch, readErr := f.ReadDir(64)
			for _, child := range batch {
				if e = walk(path.Join(p, child.Name())); e != nil {
					return e
				}
			}
			if readErr == io.EOF {
				return nil
			}
			if readErr != nil {
				return readErr
			}
		}
	}
	err = walk(name)
	return
}

func (s *Server) admit(r *http.Request, body []byte, at int64) bool {
	var extraBytes, extraEntries int64
	switch r.Method {
	case "PUT":
		extraBytes, extraEntries = int64(len(body)), 1
		if strings.EqualFold(path.Ext(r.URL.Path), ".po") {
			data, err := receiptData(r.URL.Path, body, at)
			if err != nil {
				return false
			}
			extraBytes += int64(len(data))
			extraEntries++
		}
	case "MKCOL", "LOCK":
		extraEntries = 1
	case "COPY":
		name := localName(strings.TrimPrefix(r.URL.Path, "/dav"))
		dst, err := url.Parse(r.Header.Get("Destination"))
		if err != nil || name == "" {
			return false
		}
		dest := localName(strings.TrimPrefix(dst.Path, "/dav"))
		// A descendant destination can recursively copy the newly created copy.
		if dest == name || strings.HasPrefix(dest, name+"/") {
			return false
		}
		extraBytes, extraEntries, err = usage(s.files, name, true)
		if err != nil {
			return false
		}
	default:
		// DELETE remains available even when pre-existing storage exceeds a cap.
		// MOVE only renames/removes entries. os.File does not persist dead DAV
		// properties; PROPPATCH cannot add filesystem storage.
		return true
	}
	b, n, err := usage(s.files, ".", r.Method == "COPY")
	if err != nil {
		return false
	}
	rb, rn, err := usage(s.receipts, ".", false)
	return err == nil && b+rb < storageBytes && b+rb+extraBytes <= storageBytes && n+rn+extraEntries <= storageEntries
}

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
