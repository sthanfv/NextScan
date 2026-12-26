//! Extracción nativa de texto embebido en PDFs digitales (`lopdf`) y creación de página A4 en blanco.

use crate::error::{ScanError, ScanResult};
use crate::pdf_builder::{A4_HEIGHT_PT, A4_WIDTH_PT};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use lopdf::{dictionary, Document, Object, Stream};

/// Extrae el texto embebido de una página (`1-indexada`) de un PDF digital sin necesidad de OCR.
/// Devuelve cadena vacía si la página es puramente escaneada (solo imagen), permitiendo respaldo OCR.
pub fn extract_pdf_page_text(pdf_bytes: &[u8], page_1based: u32) -> ScanResult<String> {
    let doc = load_pdf_checked(pdf_bytes, "documento")?;
    let total = doc.get_pages().len() as u32;
    if page_1based == 0 || page_1based > total {
        return Err(ScanError::PaginaFueraDeRango(format!(
            "La página {page_1based} está fuera de rango (el PDF tiene {total} páginas)."
        )));
    }
    let raw = doc.extract_text(&[page_1based]).unwrap_or_default();
    let cleaned = raw
        .lines()
        .map(str::trim)
        .filter(|line| !line.is_empty())
        .collect::<Vec<_>>()
        .join("\n");
    Ok(cleaned)
}

/// Genera un documento PDF válido de 1 página A4 en blanco (ideal para anexar hoja de notas o firmas).
pub fn build_blank_a4_pdf() -> ScanResult<Vec<u8>> {
    let mut doc = Document::with_version("1.4");
    let pages_id = doc.new_object_id();
    let content_id = doc.add_object(Stream::new(dictionary! {}, Vec::new()));
    let page_id = doc.add_object(dictionary! {
        "Type" => "Page",
        "Parent" => pages_id,
        "MediaBox" => vec![0.into(), 0.into(), A4_WIDTH_PT.into(), A4_HEIGHT_PT.into()],
        "Contents" => content_id,
        "Resources" => dictionary! {},
    });
    doc.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! {
            "Type" => "Pages",
            "Kids" => vec![page_id.into()],
            "Count" => 1,
        }),
    );
    let catalog_id = doc.add_object(dictionary! {
        "Type" => "Catalog",
        "Pages" => pages_id,
    });
    doc.trailer.set("Root", catalog_id);
    doc.compress();
    save_pdf_bytes(&mut doc)
}
