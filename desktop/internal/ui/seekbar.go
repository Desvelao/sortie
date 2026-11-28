package ui

import (
	"time"

	"fyne.io/fyne/v2"
	"fyne.io/fyne/v2/widget"

	"sortie/internal/player"
	"sortie/internal/preview"
)

// seekSlider is a slider that does not keep the keyboard focus after a click,
// so the arrow keys and the other shortcuts go on working.
type seekSlider struct{ widget.Slider }

func (s *seekSlider) Tapped(e *fyne.PointEvent) {
	s.Slider.Tapped(e)
	if c := fyne.CurrentApp().Driver().CanvasForObject(s); c != nil {
		c.Unfocus()
	}
}

// seekBar shows the position of one track and lets the user move it. It is
// disabled while that track is not loaded in the player.
type seekBar struct {
	path     string
	slider   *seekSlider
	clock    *widget.Label
	updating bool // the slider is being set from the player, not by the user
	moving   bool // the user is dragging, or a seek is still running
}

// newSeekBar creates the bar for path. seek is called when the user releases
// the slider; it must call done (on the UI goroutine) once it has finished.
func newSeekBar(path string, seek func(pos time.Duration, done func())) *seekBar {
	b := &seekBar{path: path, slider: &seekSlider{}, clock: widget.NewLabel("0:00")}
	b.slider.Max, b.slider.Step, b.slider.Orientation = 1, 1, widget.Horizontal
	b.slider.ExtendBaseWidget(b.slider)
	b.slider.Disable()
	b.slider.OnChanged = func(float64) {
		if !b.updating {
			b.moving = true
		}
	}
	b.slider.OnChangeEnded = func(secs float64) {
		if !b.updating {
			seek(time.Duration(secs*float64(time.Second)), func() { b.moving = false })
		}
	}
	return b
}

func (b *seekBar) set(secs float64) {
	b.updating = true
	b.slider.SetValue(secs)
	b.updating = false
}

// show reflects the state of the player.
func (b *seekBar) show(st player.Status) {
	if st.Path != b.path || st.State == player.Stopped || st.Length <= 0 {
		b.moving = false
		b.set(0)
		b.slider.Disable()
		b.clock.SetText("0:00")
		return
	}
	if secs := st.Length.Seconds(); b.slider.Max != secs {
		b.slider.Max = secs
		b.slider.Refresh()
	}
	b.slider.Enable()
	if !b.moving {
		b.set(st.Position.Seconds())
	}
	b.clock.SetText(preview.FormatDuration(st.Position) + " / " + preview.FormatDuration(st.Length))
}
