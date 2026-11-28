// Package pdfrender draws PDF pages with PDFium compiled to WebAssembly and
// run by wazero: no CGO and no system library. The module is sandboxed (it has
// no access to the file system), its memory is bounded and a render that takes
// too long is killed, so a hostile document only loses its preview.
package pdfrender

import (
	"errors"
	"fmt"
	"image"
	"io"
	"os"
	"sync"
	"time"

	"github.com/klippa-app/go-pdfium"
	"github.com/klippa-app/go-pdfium/requests"
	"github.com/klippa-app/go-pdfium/webassembly"
	"github.com/tetratelabs/wazero"
	"github.com/tetratelabs/wazero/api"
	"github.com/tetratelabs/wazero/experimental"
)

const (
	maxFileBytes   = 256 << 20
	maxMemoryPages = 16384 // of 64 KiB: 1 GiB for the module
)

// startTimeout bounds getting an instance of the engine.
const startTimeout = 10 * time.Second

// timeout bounds one render; the engine is started outside of it.
var timeout = 10 * time.Second

var (
	startOnce sync.Once
	pool      pdfium.Pool
	startErr  error
	// busy lets one render run at a time: stale requests then queue up here
	// instead of each taking a module's worth of memory.
	busy sync.Mutex
)

// start compiles the module, once, on the first render (it takes a moment).
func start() (pdfium.Pool, error) {
	startOnce.Do(func() {
		pool, startErr = webassembly.Init(webassembly.Config{
			MinIdle: 0, MaxIdle: 0, MaxTotal: 1,
			FSConfig: wazero.NewFSConfig(), // nothing mounted
			RuntimeConfig: wazero.NewRuntimeConfig().
				WithCoreFeatures(api.CoreFeaturesV2 | experimental.CoreFeaturesExceptionHandling).
				WithMemoryLimitPages(maxMemoryPages).
				WithCloseOnContextDone(true), // lets a stuck render be killed
		})
	})
	return pool, startErr
}

// Result is one rendered page of a document.
type Result struct {
	Image *image.RGBA
	Pages int // number of pages of the document
}

// Page renders page index (from 0, clamped to the document) of the PDF at
// path, no larger than maxDim pixels on either side. The file is only read.
func Page(path string, index, maxDim int) (res Result, err error) {
	f, err := os.Open(path)
	if err != nil {
		return res, err
	}
	defer f.Close()
	st, err := f.Stat()
	if err != nil {
		return res, err
	}
	if !st.Mode().IsRegular() {
		return res, errors.New("not a regular file")
	}
	if st.Size() > maxFileBytes {
		return res, errors.New("file too large to render")
	}

	busy.Lock()
	defer busy.Unlock()
	p, err := start()
	if err != nil {
		return res, fmt.Errorf("PDF engine unavailable: %w", err)
	}
	inst, err := p.GetInstance(startTimeout)
	if err != nil {
		return res, fmt.Errorf("PDF engine unavailable: %w", err)
	}
	killed := make(chan struct{})
	timer := time.AfterFunc(timeout, func() {
		defer close(killed)
		_ = inst.Kill()
	})
	defer func() {
		v := recover()
		if timer.Stop() {
			_ = inst.Close() // frees the document and the module
		} else {
			<-killed
			err = errors.New("rendering timed out")
		}
		if v != nil {
			err = fmt.Errorf("PDF renderer failed: %v", v)
		}
	}()
	return render(inst, f, st.Size(), index, maxDim)
}

func render(inst pdfium.Pdfium, f io.ReadSeeker, size int64, index, maxDim int) (Result, error) {
	var res Result
	doc, err := inst.OpenDocument(&requests.OpenDocument{FileReader: f, FileReaderSize: size})
	if err != nil {
		return res, fmt.Errorf("cannot open PDF: %w", err)
	}
	count, err := inst.FPDF_GetPageCount(&requests.FPDF_GetPageCount{Document: doc.Document})
	if err != nil {
		return res, fmt.Errorf("cannot read PDF: %w", err)
	}
	if res.Pages = count.PageCount; res.Pages < 1 {
		return res, errors.New("the PDF has no pages")
	}
	index = min(max(index, 0), res.Pages-1)
	out, err := inst.RenderPageInPixels(&requests.RenderPageInPixels{
		Page:   requests.Page{ByIndex: &requests.PageByIndex{Document: doc.Document, Index: index}},
		Width:  maxDim,
		Height: maxDim,
	})
	if err != nil {
		return res, fmt.Errorf("cannot render page %d: %w", index+1, err)
	}
	defer out.Cleanup()
	img, ok := out.Result.RenderedImage.(*image.RGBA)
	if !ok {
		return res, errors.New("unexpected image format")
	}
	// the pixels live in the module's memory: copy them before they are freed
	res.Image = image.NewRGBA(img.Rect)
	for y := img.Rect.Min.Y; y < img.Rect.Max.Y; y++ {
		from, to := img.PixOffset(img.Rect.Min.X, y), res.Image.PixOffset(img.Rect.Min.X, y)
		copy(res.Image.Pix[to:to+4*img.Rect.Dx()], img.Pix[from:from+4*img.Rect.Dx()])
	}
	return res, nil
}
