//! Núcleo nativo en Rust de **NextScan** (`nextscan-core`).
//!
//! Responsabilidades:
//! - Recuperación óptica de documentos en condiciones difíciles (lentes sucias, rayadas o poca luz).
//! - Corrección de perspectiva homográfica de 4 esquinas con límites anti-OOM.
//! - Creación y edición estructural real de documentos PDF (`lopdf`) sin rasterización destructiva.

pub mod edge_detector;
pub mod error;
pub mod geometry;
pub mod jni_annotate;
pub mod jni_bridge;
pub mod jni_direct_edit;
pub mod jni_v2;
pub mod jni_vector_ext;
pub mod live_scan;
pub mod optics;
pub mod pdf_annotate;
pub mod pdf_builder;
pub mod pdf_cid_layout;
pub mod pdf_compress;
pub mod pdf_direct_edit;
pub mod pdf_editor;
pub mod pdf_font_meta;
pub mod pdf_layout;
pub mod pdf_page_geom;
pub(crate) mod pdf_redact_ops;
pub mod pdf_rich_spans;
pub(crate) mod pdf_rich_spans_layout;
pub mod pdf_searchable_redact;
pub mod pdf_shapes;
pub mod pdf_stamp;
pub mod pdf_text;
pub mod pdf_truetype;

use error::{ScanError, ScanResult};
use geometry::{suggest_document_quad, warp_perspective, DocumentQuad, MAX_INPUT_SIDE};
use image::codecs::jpeg::JpegEncoder;
use image::{ImageReader, RgbImage};
use optics::{analyze_optical_quality, apply_document_filter, OpticalQualityReport, ScanFilterMode};
use std::io::Cursor;

pub use live_scan::{detect_live_quad_luma, split_book_spread_jpeg};
pub use pdf_annotate::{
    add_highlight_on_pdf, add_highlights_batch_on_pdf, add_page_numbers_to_pdf,
    add_text_annotation_on_pdf, add_watermark_to_pdf, PdfHighlightRequest,
    PdfTextAnnotationRequest,
};
pub use pdf_builder::{build_id_card_pdf, build_pdf_from_jpegs};
pub use pdf_compress::compress_existing_pdf;
pub use pdf_direct_edit::{
    apply_rich_text_box_on_pdf, stamp_image_on_pdf, PdfImageOverlayRequest, RichTextBoxRequest,
};
pub use pdf_editor::{
    inspect_pdf_page_count, merge_pdfs, reorder_and_transform_pdf, split_pdf_range,
    strip_pdf_metadata, PageTransformSpec,
};
pub use pdf_layout::{
    inspect_pdf_page_layout, inspect_pdf_page_layout_json, PdfDetectedTextLine,
};
pub use pdf_rich_spans::{
    apply_rich_text_box_with_spans_dual_font_on_pdf, apply_rich_text_box_with_spans_on_pdf,
    parse_rich_spans_compact_json, RichTextSpan,
};
pub use pdf_searchable_redact::{
    embed_invisible_ocr_layer_on_pdf, redact_regions_destructively_on_pdf,
    sanitize_active_pdf_content, OcrWordBox, RedactionRectSpec,
};
pub use pdf_shapes::{
    stamp_quick_stamp_on_pdf, stamp_shape_on_pdf, PdfQuickStampRequest, PdfShapeRequest,
};
pub use pdf_stamp::{stamp_signature_on_pdf, PdfStampRequest};
pub use pdf_text::{build_blank_a4_pdf, build_blank_pdf_with_size, extract_pdf_page_text};
pub use pdf_truetype::{encode_winansi_bytes, validate_sfnt_font_bytes};

/// Límite máximo de archivo de imagen de entrada (25 MB) para evitar ataques o OOM.
pub const MAX_IMAGE_INPUT_BYTES: usize = 25 * 1024 * 1024;

/// Decodifica una imagen (JPEG/PNG/WebP) verificando límites de tamaño y dimensiones seguras.
pub fn decode_rgb_checked(input_bytes: &[u8]) -> ScanResult<RgbImage> {
    if input_bytes.is_empty() {
        return Err(ScanError::ImagenCorrupta(
            "La imagen está vacía; intenta capturar o elegir otro archivo.".to_string(),
        ));
    }
    if input_bytes.len() > MAX_IMAGE_INPUT_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(
            "La imagen supera el límite seguro de 25 MB.".to_string(),
        ));
    }
    let reader = ImageReader::new(Cursor::new(input_bytes))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("Formato de imagen no reconocido o archivo dañado.".to_string()))?;
    let (w, h) = reader
        .into_dimensions()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudieron leer las dimensiones de la imagen.".to_string()))?;
    if w > MAX_INPUT_SIDE || h > MAX_INPUT_SIDE {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "La imagen ({w}×{h}) supera el límite seguro de {MAX_INPUT_SIDE} px por lado."
        )));
    }
    let decoded = ImageReader::new(Cursor::new(input_bytes))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudo abrir la imagen.".to_string()))?
        .decode()
        .map_err(|_| ScanError::ImagenCorrupta("La imagen está dañada o incompleta.".to_string()))?;
    Ok(decoded.to_rgb8())
}

/// Codifica una imagen RGB a JPEG optimizado con la calidad solicitada (`45..=95`).
pub fn encode_rgb_jpeg(img: &RgbImage, quality: u8) -> ScanResult<Vec<u8>> {
    let mut out = Vec::new();
    let mut encoder = JpegEncoder::new_with_quality(&mut out, quality.clamp(45, 95));
    encoder
        .encode_image(img)
        .map_err(|e| ScanError::ErrorCodificacion(format!("No se pudo comprimir la página JPEG: {e}")))?;
    Ok(out)
}

/// Analiza la calidad óptica de una captura y sugiere un recorte inicial de 4 esquinas.
pub fn inspect_image_optical_state(input_bytes: &[u8]) -> ScanResult<(DocumentQuad, OpticalQualityReport)> {
    let rgb = decode_rgb_checked(input_bytes)?;
    let quality = analyze_optical_quality(&rgb);
    let quad = suggest_document_quad(&rgb);
    Ok((quad, quality))
}

/// Flujo completo de una página escaneada: decodificación segura → homografía 4 esquinas →
/// filtro «Realce Pro» → compresión JPEG lista para vista previa o PDF.
pub fn process_document_page(
    input_bytes: &[u8],
    quad: DocumentQuad,
    filter_mode: ScanFilterMode,
    max_side: u32,
    jpeg_quality: u8,
) -> ScanResult<Vec<u8>> {
    let rgb = decode_rgb_checked(input_bytes)?;
    let warped = warp_perspective(&rgb, &quad, max_side)?;
    let filtered = apply_document_filter(&warped, filter_mode);
    encode_rgb_jpeg(&filtered, jpeg_quality)
}
