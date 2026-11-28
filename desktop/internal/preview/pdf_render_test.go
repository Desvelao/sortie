package preview

import (
	"os"
	"path/filepath"
	"testing"

	"sortie/internal/pdfrender/pdftest"
)

func TestPDFPreviewDrawsPages(t *testing.T) {
	path := filepath.Join(t.TempDir(), "doc.pdf")
	if err := os.WriteFile(path, pdftest.Document(3), 0o600); err != nil {
		t.Fatal(err)
	}
	p, err := PDFHandler{}.CreatePreview(path)
	if err != nil || p.Kind != KindPDF || p.Image == nil || p.Pages != 3 || p.Text != "" {
		t.Fatalf("%v %+v", err, p.Notes)
	}
	if img, err := PDFPage(path, 2); err != nil || img.Bounds().Dx() != maxPreviewDim {
		t.Fatalf("%v", err)
	}
}
