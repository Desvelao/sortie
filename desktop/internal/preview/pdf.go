package preview

import (
	"fmt"
	"image"
	"strings"
	"time"
	"unicode/utf8"

	"sortie/internal/media"
	"sortie/internal/pdfrender"
)

// PDFHandler shows the first page, drawn by package pdfrender, with the PDF
// metadata. When the page cannot be drawn it falls back to a text excerpt.
type PDFHandler struct{}

func (PDFHandler) CanHandle(mime, ext string) bool {
	return strings.EqualFold(ext, ".pdf") || mime == "application/pdf"
}

// MinTimeout allows for the rendering engine being compiled on first use,
// which takes much longer on a slow machine than any later page.
func (PDFHandler) MinTimeout() time.Duration { return time.Minute }

// PDFPage draws page index (from 0) of a PDF for display.
func PDFPage(path string, index int) (image.Image, error) {
	r, err := pdfrender.Page(path, index, maxPreviewDim)
	if err != nil {
		return nil, err
	}
	return r.Image, nil
}

func (PDFHandler) CreatePreview(path string) (Preview, error) {
	info, metaErr := media.ReadPDF(path, true)
	page, renderErr := pdfrender.Page(path, 0, maxPreviewDim)
	if metaErr != nil && renderErr != nil {
		return Preview{}, fmt.Errorf("cannot read PDF: %w", metaErr)
	}
	p := Preview{Kind: KindPDF}
	if renderErr == nil {
		p.Image, p.Pages, info.Pages = page.Image, page.Pages, page.Pages
	}
	add := func(l, v string) {
		if v = strings.TrimSpace(v); v != "" && utf8.ValidString(v) {
			p.Fields = append(p.Fields, Field{l, v})
		}
	}
	add("Pages", fmt.Sprint(info.Pages))
	add("Title", info.Title)
	add("Author", info.Author)
	add("Subject", info.Subject)
	add("Creator", info.Creator)
	add("Producer", info.Producer)
	if !info.Created.IsZero() {
		add("Created", info.Created.Format("2006-01-02 15:04"))
	}
	if renderErr == nil {
		return p, nil
	}
	p.Notes = append(p.Notes, "Page rendering unavailable: "+renderErr.Error())
	if t := info.FirstPageText; t != "" {
		if len(t) > 4000 {
			t = strings.ToValidUTF8(t[:4000], "") + "…"
		}
		p.Text = t
	} else {
		p.Notes = append(p.Notes, "No extractable text on the first page")
	}
	return p, nil
}
