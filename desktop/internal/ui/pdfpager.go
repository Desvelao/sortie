package ui

import (
	"fmt"
	"image"
	"sync/atomic"

	"fyne.io/fyne/v2"
	"fyne.io/fyne/v2/canvas"
	"fyne.io/fyne/v2/container"
	"fyne.io/fyne/v2/widget"
)

// pageLoader draws page i (from 0) and passes it to done on the UI goroutine.
// It may skip the work, and not call done, once stale reports true.
type pageLoader func(i int, stale func() bool, done func(image.Image, error))

// zoomLevels are the magnifications of a page; 1 fits it in the view.
var zoomLevels = []float32{1, 1.5, 2, 3, 4, 6}

// pdfPager shows one page of a document, moves between pages and zooms.
type pdfPager struct {
	object      fyne.CanvasObject
	image       *canvas.Image
	label       *widget.Label
	prev, next  *widget.Button
	scroll      *container.Scroll
	out, fit    *widget.Button
	in          *widget.Button
	level       int // index into zoomLevels
	page, pages int
	load        pageLoader
	request     atomic.Int64 // number of the latest page asked for
}

func newPDFPager(first image.Image, pages int, load pageLoader) *pdfPager {
	p := &pdfPager{image: canvas.NewImageFromImage(first), label: widget.NewLabel(""), pages: max(pages, 1), load: load}
	p.image.FillMode, p.image.ScaleMode = canvas.ImageFillContain, canvas.ImageScaleSmooth
	p.scroll = container.NewScroll(p.image)
	p.scroll.SetMinSize(fyne.NewSize(200, 150))
	p.out = widget.NewButton("Zoom −", func() { p.zoom(-1) })
	p.fit = widget.NewButton("Fit", func() { p.zoom(-len(zoomLevels)) })
	p.in = widget.NewButton("Zoom +", func() { p.zoom(1) })
	p.prev = widget.NewButton("◀ Page", func() { p.turn(-1) })
	p.next = widget.NewButton("Page ▶", func() { p.turn(1) })
	p.refresh("")
	p.zoom(0)
	bars := container.NewVBox(
		container.NewCenter(container.NewHBox(p.out, p.fit, p.in)),
		container.NewBorder(nil, nil, p.prev, p.next, container.NewCenter(p.label)),
	)
	p.object = container.NewBorder(nil, bars, nil, nil, p.scroll)
	return p
}

// refresh updates the page number and the buttons; problem explains why the
// current page is not shown.
func (p *pdfPager) refresh(problem string) {
	text := fmt.Sprintf("%d / %d", p.page+1, p.pages)
	if problem != "" {
		text += " — " + problem
	}
	p.label.SetText(text)
	setEnabled(p.prev, p.page > 0)
	setEnabled(p.next, p.page < p.pages-1)
}

// zoom moves delta zoom levels. A zoomed page is that many times the size of
// the view and is moved with the scroll bars or the mouse wheel.
func (p *pdfPager) zoom(delta int) {
	p.level = min(max(p.level+delta, 0), len(zoomLevels)-1)
	var size fyne.Size // fitted: the page takes the size of the view
	if z := zoomLevels[p.level]; z > 1 {
		view := p.scroll.Size()
		size = fyne.NewSize(view.Width*z, view.Height*z)
	}
	p.image.SetMinSize(size)
	p.scroll.Refresh()
	setEnabled(p.out, p.level > 0)
	setEnabled(p.fit, p.level > 0)
	setEnabled(p.in, p.level < len(zoomLevels)-1)
}

func setEnabled(b *widget.Button, on bool) {
	if on {
		b.Enable()
	} else {
		b.Disable()
	}
}

// turn moves delta pages, staying within the document.
func (p *pdfPager) turn(delta int) {
	to := min(max(p.page+delta, 0), p.pages-1)
	if to == p.page {
		return
	}
	p.page = to
	p.refresh("")
	p.scroll.ScrollToTop() // a new page is read from the top
	n := p.request.Add(1)
	stale := func() bool { return p.request.Load() != n }
	p.load(to, stale, func(img image.Image, err error) {
		if stale() {
			return
		}
		if err != nil {
			img = nil // never leave another page under this number
		}
		p.image.Image = img
		p.image.Refresh()
		if err != nil {
			p.refresh("cannot be shown")
		}
	})
}

// stop discards the pages still being drawn.
func (p *pdfPager) stop() { p.request.Add(1) }
