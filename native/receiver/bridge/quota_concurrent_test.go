// SPDX-License-Identifier: GPL-3.0-or-later
package bridge

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
)

func TestConcurrentWritesCannotOverbookQuota(t *testing.T) {
	s, o, base := launch(t, false)
	f, err := os.Create(filepath.Join(o.root, "dav", "seed"))
	if err != nil {
		t.Fatal(err)
	}
	if err = f.Truncate(60 * 1024 * 1024); err != nil {
		t.Fatal(err)
	}
	f.Close()
	codes := make(chan int, 12)
	var wg sync.WaitGroup
	for i := 0; i < 12; i++ {
		wg.Go(func() {
			code, _ := request(t, base, "PUT", fmt.Sprintf("/dav/new-%d", i), strings.Repeat("x", 1024*1024), true, "")
			codes <- code
		})
	}
	wg.Wait()
	close(codes)
	success, limited := 0, 0
	for code := range codes {
		switch code {
		case 201:
			success++
		case 507:
			limited++
		default:
			t.Errorf("unexpected code %d", code)
		}
	}
	if success != 4 || limited != 8 {
		t.Fatalf("success=%d limited=%d", success, limited)
	}
	b, _, err := usage(s.files, ".", false)
	if err != nil || b != storageBytes {
		t.Fatalf("bytes=%d error=%v", b, err)
	}
}
