package ui

import (
	"errors"
	"image"
	"testing"

	"fyne.io/fyne/v2"
	"fyne.io/fyne/v2/test"

	"sortie/internal/player"
	"sortie/internal/preview"
)

func TestPDFPager(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	var asked []int
	var done []func(image.Image, error)
	first := image.NewRGBA(image.Rect(0, 0, 1, 1))
	p := newPDFPager(first, 3, func(i int, _ func() bool, d func(image.Image, error)) {
		asked, done = append(asked, i), append(done, d)
	})
	if !p.prev.Disabled() || p.next.Disabled() || p.label.Text != "1 / 3" {
		t.Fatal(p.label.Text)
	}
	p.turn(-1) // already on the first page
	test.Tap(p.next)
	test.Tap(p.next)
	p.turn(1) // already on the last page
	if len(asked) != 2 || asked[1] != 2 || !p.next.Disabled() || p.label.Text != "3 / 3" {
		t.Fatalf("asked %v, %q", asked, p.label.Text)
	}
	late, wanted := image.NewRGBA(image.Rect(0, 0, 2, 2)), image.NewRGBA(image.Rect(0, 0, 3, 3))
	done[1](wanted, nil)
	done[0](late, nil) // an overtaken page must not replace the newer one
	if p.image.Image != image.Image(wanted) {
		t.Fatal("wrong page shown")
	}
	p.turn(-1)
	done[2](nil, errors.New("bad page"))
	if p.image.Image != nil || p.label.Text != "2 / 3 — cannot be shown" {
		t.Fatalf("%v %q", p.image.Image, p.label.Text)
	}
	p.turn(-1)
	p.stop()
	done[3](late, nil)
	if p.image.Image != nil {
		t.Fatal("page shown after stop")
	}
}

func TestViewerTurnsPagesOnlyWhileAPDFIsShown(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	v := NewFileViewer(func(string, string) {}, func(string) {}, player.New(), func(string) {}, nil)
	v.TurnPage(1) // nothing shown
	img := image.NewRGBA(image.Rect(0, 0, 1, 1))
	v.ShowPreview(preview.Preview{Kind: preview.KindPDF, Path: "/x.pdf", Image: img, Pages: 1})
	if v.pager == nil || findButton(v.preview, "Open with default application") == nil || findButton(v.preview, "Page ▶") == nil {
		t.Fatal("PDF preview needs a pager and the open button")
	}
	v.TurnPage(1) // a single page: no render
	old := v.pager
	v.ShowPreview(preview.Preview{Kind: preview.KindPDF, Path: "/y.pdf", Text: "fallback"})
	if v.pager != nil || old.request.Load() == 0 {
		t.Fatal("the old pager must be stopped and dropped")
	}
}

func TestPDFPagerZoom(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	img := image.NewRGBA(image.Rect(0, 0, 100, 100))
	p := newPDFPager(img, 2, func(int, func() bool, func(image.Image, error)) {})
	w := test.NewWindow(p.object)
	defer w.Close()
	w.Resize(fyne.NewSize(400, 500))
	view := p.scroll.Size()
	if !p.out.Disabled() || !p.fit.Disabled() || p.in.Disabled() || p.image.Size() != view {
		t.Fatalf("not fitted: %v in %v", p.image.Size(), view)
	}
	test.Tap(p.in)
	test.Tap(p.in)
	if want := fyne.NewSize(view.Width*2, view.Height*2); p.image.Size() != want || p.scroll.Size() != view {
		t.Fatalf("zoomed: image %v (want %v), view %v", p.image.Size(), want, p.scroll.Size())
	}
	p.scroll.ScrollToBottom()
	p.turn(1)
	if p.scroll.Offset.Y != 0 || p.level != 2 {
		t.Fatalf("a new page starts at the top and keeps the zoom: %v level %d", p.scroll.Offset, p.level)
	}
	p.zoom(100)
	if p.level != len(zoomLevels)-1 || !p.in.Disabled() {
		t.Fatal("zoom not limited")
	}
	test.Tap(p.fit)
	if p.level != 0 || p.image.Size() != view {
		t.Fatalf("fit: %v", p.image.Size())
	}
}
