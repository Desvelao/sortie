package ui

import (
	"errors"
	"path/filepath"
	"testing"
	"time"

	"fyne.io/fyne/v2"
	"fyne.io/fyne/v2/test"
	"fyne.io/fyne/v2/widget"

	"sortie/internal/fileinfo"
	"sortie/internal/player"
	"sortie/internal/preview"
)

// findButton returns the first button with the given text below o.
func findButton(o fyne.CanvasObject, text string) *widget.Button {
	if b, ok := o.(*widget.Button); ok && b.Text == text {
		return b
	}
	var children []fyne.CanvasObject
	switch c := o.(type) {
	case *fyne.Container:
		children = c.Objects
	case fyne.Widget:
		children = test.WidgetRenderer(c).Objects()
	}
	for _, child := range children {
		if b := findButton(child, text); b != nil {
			return b
		}
	}
	return nil
}

// Every kind of preview, also images and text, can be opened externally.
func TestEveryPreviewKindOffersOpenWithDefaultApplication(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	var opened []string
	v := NewFileViewer(func(string, string) {}, func(string) {}, player.New(), func(p string) { opened = append(opened, p) }, nil)
	defer v.Clear()
	kinds := []preview.Kind{preview.KindGeneric, preview.KindImage, preview.KindSVG, preview.KindText,
		preview.KindPDF, preview.KindAudio, preview.KindVideo}
	for _, k := range kinds {
		v.ShowPreview(preview.Preview{Kind: k, Path: "/x/" + string(k), Text: "t"})
		b := findButton(v.preview, "Open with default application")
		if b == nil {
			t.Errorf("%s: no open button", k)
			continue
		}
		test.Tap(b)
	}
	if len(opened) != len(kinds) || opened[1] != "/x/image" {
		t.Fatalf("opened %v", opened)
	}
}

func TestOpenExternalShortcutOpensCurrentFile(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	core, cfg := newCore(t, "")
	mw := NewMainWindow(a, core, cfg, filepath.Join(t.TempDir(), "config.json"))
	var opened []string
	mw.startOpen = func(p string, _ func(error)) error { opened = append(opened, p); return nil }
	mw.actions()["open_external"]() // no file: nothing happens
	files := []fileinfo.FileInfo{{Path: "/x/a.bin", Name: "a.bin", ModTime: time.Unix(1, 0)}}
	if _, err := core.ApplyScan("/x", files, false); err != nil {
		t.Fatal(err)
	}
	mw.actions()["open_external"]()
	if len(opened) != 1 || opened[0] != "/x/a.bin" {
		t.Fatalf("opened %v", opened)
	}
	mw.startOpen = func(string, func(error)) error { return errors.New("no opener") }
	mw.openExternal("/x/a.bin") // the error is shown, not fatal
}

func TestSeekBar(t *testing.T) {
	a := test.NewApp()
	defer a.Quit()
	var seeks []time.Duration
	var done func()
	b := newSeekBar("/a.mp3", func(p time.Duration, d func()) { seeks, done = append(seeks, p), d })
	if !b.slider.Disabled() {
		t.Fatal("enabled with nothing loaded")
	}
	st := player.Status{State: player.Playing, Path: "/a.mp3", Position: 10 * time.Second, Length: 100 * time.Second}
	b.show(st)
	if b.slider.Disabled() || b.slider.Value != 10 || b.clock.Text != "0:10 / 1:40" || len(seeks) != 0 {
		t.Fatalf("value %v clock %q seeks %v", b.slider.Value, b.clock.Text, seeks)
	}
	b.slider.SetValue(60) // as the user would
	if len(seeks) != 1 || seeks[0] != time.Minute {
		t.Fatalf("seeks %v", seeks)
	}
	b.show(st) // the old position must not pull the slider back while seeking
	if b.slider.Value != 60 {
		t.Fatalf("value %v during seek", b.slider.Value)
	}
	done()
	b.show(st)
	if b.slider.Value != 10 {
		t.Fatalf("value %v after seek", b.slider.Value)
	}
	st.Path = "/other.mp3"
	b.show(st)
	if !b.slider.Disabled() || b.slider.Value != 0 || len(seeks) != 1 {
		t.Fatal("another track must disable and reset the bar")
	}
}
