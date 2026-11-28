package pdfrender

import (
	"bytes"
	"os"
	"path/filepath"
	"testing"
	"time"

	"sortie/internal/pdfrender/pdftest"
)

func write(t *testing.T, data []byte) string {
	t.Helper()
	p := filepath.Join(t.TempDir(), "a;b ñ.pdf")
	if err := os.WriteFile(p, data, 0o600); err != nil {
		t.Fatal(err)
	}
	return p
}

// black reports whether the pixel in the middle row at x is dark.
func black(r Result, x int) bool {
	c := r.Image.RGBAAt(x, r.Image.Rect.Dy()/2)
	return c.R < 64 && c.G < 64 && c.B < 64
}

func TestRendersTheRequestedPage(t *testing.T) {
	data := pdftest.Document(3)
	path := write(t, data)
	for page, width := range []int{10, 20, 30} {
		start := time.Now()
		r, err := Page(path, page, 400)
		if err != nil {
			t.Fatal(err)
		}
		t.Logf("page %d in %v", page+1, time.Since(start))
		if r.Pages != 3 || r.Image.Rect.Dx() != 400 || r.Image.Rect.Dy() != 200 {
			t.Fatalf("pages %d size %v", r.Pages, r.Image.Rect)
		}
		// 2 pixels per point
		if !black(r, 2*width-4) || black(r, 2*width+4) {
			t.Errorf("page %d does not look like page %d", page+1, page+1)
		}
	}
	if after, _ := os.ReadFile(path); !bytes.Equal(after, data) {
		t.Fatal("source modified")
	}
}

func TestPageIndexIsClamped(t *testing.T) {
	path := write(t, pdftest.Document(2))
	for index, width := range map[int]int{-3: 10, 99: 20} {
		r, err := Page(path, index, 200)
		if err != nil {
			t.Fatal(err)
		}
		if !black(r, width-3) || black(r, width+3) {
			t.Errorf("index %d: wrong page", index)
		}
	}
}

func TestBrokenFilesFailAndTheEngineKeepsWorking(t *testing.T) {
	for name, data := range map[string][]byte{
		"empty": nil, "garbage": []byte("not a pdf"), "truncated": pdftest.Document(2)[:40],
	} {
		if _, err := Page(write(t, data), 0, 100); err == nil {
			t.Errorf("%s: no error", name)
		}
	}
	if _, err := Page(filepath.Join(t.TempDir(), "gone.pdf"), 0, 100); err == nil {
		t.Error("missing file accepted")
	}
	if _, err := Page(t.TempDir(), 0, 100); err == nil {
		t.Error("directory accepted")
	}
	if _, err := Page(write(t, pdftest.Document(1)), 0, 100); err != nil {
		t.Fatal(err)
	}
}

func TestSlowRenderIsKilledAndTheEngineRecovers(t *testing.T) {
	path := write(t, pdftest.Document(1))
	if _, err := Page(path, 0, 100); err != nil { // engine started
		t.Fatal(err)
	}
	old := timeout
	defer func() { timeout = old }()
	timeout = time.Nanosecond
	if _, err := Page(path, 0, 4000); err == nil {
		t.Fatal("expected a timeout")
	}
	timeout = old
	if _, err := Page(path, 0, 100); err != nil {
		t.Fatal(err)
	}
}
