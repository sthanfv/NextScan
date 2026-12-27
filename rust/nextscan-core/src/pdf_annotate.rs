//! Anotaciones vectoriales sobre PDF existentes sin rasterizar el documento:
//! - Texto libre con corrector blanco opcional (tapa texto anterior y escribe encima).
//! - Resaltador translúcido (`ExtGState` `/ca`).
//! - Marca de agua diagonal translúcida en todas las páginas.
//! - Numeración automática `1 / N` centrada al pie de cada página.

use crate::error::{ScanError, ScanResult};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_stamp::{
    append_content_stream, extract_page_resources_clone, resolve_page_media_box, sanitize_pdf_text,
};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

/// Solicitud para insertar texto libre (con corrector blanco opcional) en una página PDF.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfTextAnnotationRequest {
    pub page_1based: u32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub font_size_pt: f32,
    pub rgb_color: [u8; 3],
    pub cover_background: bool,
    pub text: String,
}

/// Solicitud para resaltar un área rectangular translúcida sobre una página PDF.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfHighlightRequest {
    pub page_1based: u32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub rgb_color: [u8; 3],
}

/// Agrega texto vectorial (y opcionalmente un recuadro corrector blanco detrás) en la página dada.
pub fn add_text_annotation_on_pdf(
    pdf_bytes: &[u8],
    req: PdfTextAnnotationRequest,
) -> ScanResult<Vec<u8>> {
    let clean = sanitize_long_pdf_text(&req.text);
    if clean.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Escribe algún texto antes de aplicarlo al PDF.".to_string(),
        ));
    }
    if !req.x_norm.is_finite() || !req.y_norm.is_finite() || !(0.0..=0.96).contains(&req.x_norm) || !(0.0..=0.96).contains(&req.y_norm) {
        return Err(ScanError::EsquinasInvalidas(
            "La posición del texto debe estar dentro de la página.".to_string(),
        ));
    }
    let font_pt = req.font_size_pt.clamp(8.0, 42.0);
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, req.page_1based)?;
    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let x_pt = (mb_x0 + page_w * req.x_norm).clamp(mb_x0 + 6.0, (mb_x1 - 24.0).max(mb_x0 + 6.0));
    let y_pt = (mb_y1 - page_h * req.y_norm - font_pt).clamp(mb_y0 + 8.0, (mb_y1 - font_pt - 4.0).max(mb_y0 + 8.0));

    let font_id = add_helvetica_font(&mut doc, false);
    attach_annotation_resources(&mut doc, page_id, Some(("FNextScanTxt", font_id)), None)?;

    let mut ops = Vec::new();
    if req.cover_background {
        let est_w = (clean.chars().count() as f32 * font_pt * 0.56 + 10.0).min((mb_x1 - x_pt - 4.0).max(20.0));
        let est_h = font_pt * 1.38;
        ops.push(Operation::new("q", vec![]));
        ops.push(Operation::new("rg", vec![1.0_f32.into(), 1.0_f32.into(), 1.0_f32.into()]));
        ops.push(Operation::new(
            "re",
            vec![(x_pt - 4.0).into(), (y_pt - font_pt * 0.28).into(), est_w.into(), est_h.into()],
        ));
        ops.push(Operation::new("f", vec![]));
        ops.push(Operation::new("Q", vec![]));
    }

    let r = req.rgb_color[0] as f32 / 255.0;
    let g = req.rgb_color[1] as f32 / 255.0;
    let b = req.rgb_color[2] as f32 / 255.0;
    ops.push(Operation::new("q", vec![]));
    ops.push(Operation::new("BT", vec![]));
    ops.push(Operation::new("Tf", vec![Object::Name(b"FNextScanTxt".to_vec()), font_pt.into()]));
    ops.push(Operation::new("rg", vec![r.into(), g.into(), b.into()]));
    ops.push(Operation::new("Td", vec![x_pt.into(), y_pt.into()]));
    ops.push(Operation::new("Tj", vec![crate::pdf_truetype::pdf_winansi_literal(&clean)]));
    ops.push(Operation::new("ET", vec![]));
    ops.push(Operation::new("Q", vec![]));

    append_ops_to_page(&mut doc, page_id, ops)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Resalta un rectángulo semitransparente (`/ca 0.35`) sobre la página conservando el texto legible.
pub fn add_highlight_on_pdf(
    pdf_bytes: &[u8],
    req: PdfHighlightRequest,
) -> ScanResult<Vec<u8>> {
    add_highlights_batch_on_pdf(pdf_bytes, &[req])
}

/// Aplica uno o varios resaltados translúcidos (`/ca 0.35`) en una sola escritura atómica sin rasterizar.
pub fn add_highlights_batch_on_pdf(
    pdf_bytes: &[u8],
    requests: &[PdfHighlightRequest],
) -> ScanResult<Vec<u8>> {
    if requests.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Agrega al menos un área de resaltado antes de guardar.".to_string(),
        ));
    }
    for req in requests {
        let vals = [req.x_norm, req.y_norm, req.width_norm, req.height_norm];
        if vals.iter().any(|v| !v.is_finite())
            || !(0.0..=0.985).contains(&req.x_norm)
            || !(0.0..=0.985).contains(&req.y_norm)
            || !(0.015..=0.985).contains(&req.width_norm)
            || !(0.008..=0.85).contains(&req.height_norm)
        {
            return Err(ScanError::EsquinasInvalidas(
                "El área de resaltado está fuera del rango permitido.".to_string(),
            ));
        }
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let gs_id = add_alpha_gstate(&mut doc, 0.35);

    for req in requests {
        let page_id = resolve_page_id(&doc, req.page_1based)?;
        let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
        let page_w = (mb_x1 - mb_x0).max(72.0);
        let page_h = (mb_y1 - mb_y0).max(72.0);

        let rect_w = (page_w * req.width_norm).max(8.0);
        let rect_h = (page_h * req.height_norm).max(6.0);
        let rect_x = (mb_x0 + page_w * req.x_norm).clamp(mb_x0, (mb_x1 - rect_w).max(mb_x0));
        let rect_y = (mb_y1 - page_h * req.y_norm - rect_h).clamp(mb_y0, (mb_y1 - rect_h).max(mb_y0));

        attach_annotation_resources(&mut doc, page_id, None, Some(("GSNextScanHi", gs_id)))?;

        let r = req.rgb_color[0] as f32 / 255.0;
        let g = req.rgb_color[1] as f32 / 255.0;
        let b = req.rgb_color[2] as f32 / 255.0;
        let ops = vec![
            Operation::new("q", vec![]),
            Operation::new("gs", vec![Object::Name(b"GSNextScanHi".to_vec())]),
            Operation::new("rg", vec![r.into(), g.into(), b.into()]),
            Operation::new("re", vec![rect_x.into(), rect_y.into(), rect_w.into(), rect_h.into()]),
            Operation::new("f", vec![]),
            Operation::new("Q", vec![]),
        ];
        append_ops_to_page(&mut doc, page_id, ops)?;
    }

    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Aplica una marca de agua diagonal translúcida en todas las páginas del documento PDF.
pub fn add_watermark_to_pdf(
    pdf_bytes: &[u8],
    watermark_text: &str,
    opacity: f32,
) -> ScanResult<Vec<u8>> {
    let clean = sanitize_pdf_text(watermark_text);
    if clean.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Escribe un texto para la marca de agua (ej. COPIA o CONFIDENCIAL).".to_string(),
        ));
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_ids: Vec<ObjectId> = doc.get_pages().into_values().collect();
    if page_ids.is_empty() {
        return Err(ScanError::SinPaginas("El PDF no tiene páginas.".to_string()));
    }
    let font_id = add_helvetica_font(&mut doc, true);
    let gs_id = add_alpha_gstate(&mut doc, opacity.clamp(0.08, 0.45));
    let cos45 = std::f32::consts::FRAC_1_SQRT_2;
    let sin45 = std::f32::consts::FRAC_1_SQRT_2;

    for page_id in page_ids {
        let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
        let page_w = (mb_x1 - mb_x0).max(72.0);
        let page_h = (mb_y1 - mb_y0).max(72.0);
        let font_pt = (page_w * 0.085).clamp(24.0, 56.0);
        let text_len = clean.chars().count().max(1) as f32;
        let est_w = text_len * font_pt * 0.56;
        let cx = mb_x0 + page_w * 0.5;
        let cy = mb_y0 + page_h * 0.5;
        let tx = cx - (est_w * 0.5) * cos45;
        let ty = cy - (est_w * 0.5) * sin45;

        attach_annotation_resources(
            &mut doc,
            page_id,
            Some(("FNextScanWm", font_id)),
            Some(("GSNextScanWm", gs_id)),
        )?;

        let ops = vec![
            Operation::new("q", vec![]),
            Operation::new("gs", vec![Object::Name(b"GSNextScanWm".to_vec())]),
            Operation::new("BT", vec![]),
            Operation::new("Tf", vec![Object::Name(b"FNextScanWm".to_vec()), font_pt.into()]),
            Operation::new("rg", vec![0.35_f32.into(), 0.38_f32.into(), 0.45_f32.into()]),
            Operation::new(
                "Tm",
                vec![cos45.into(), sin45.into(), (-sin45).into(), cos45.into(), tx.into(), ty.into()],
            ),
            Operation::new("Tj", vec![crate::pdf_truetype::pdf_winansi_literal(&clean)]),
            Operation::new("ET", vec![]),
            Operation::new("Q", vec![]),
        ];
        append_ops_to_page(&mut doc, page_id, ops)?;
    }

    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Agrega numeración vectorial centrada (`1 / N`, `2 / N`, ...) al pie de todas las páginas.
pub fn add_page_numbers_to_pdf(pdf_bytes: &[u8]) -> ScanResult<Vec<u8>> {
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let pages: Vec<(u32, ObjectId)> = doc.get_pages().into_iter().collect();
    let total = pages.len();
    if total == 0 {
        return Err(ScanError::SinPaginas("El PDF no tiene páginas.".to_string()));
    }
    let font_id = add_helvetica_font(&mut doc, false);

    for (idx, (_, page_id)) in pages.into_iter().enumerate() {
        let (mb_x0, mb_y0, mb_x1, _) = resolve_page_media_box(&doc, page_id);
        let page_w = (mb_x1 - mb_x0).max(72.0);
        let label = format!("{} / {}", idx + 1, total);
        let font_pt = 10.0_f32;
        let est_w = label.len() as f32 * font_pt * 0.52;
        let x_pt = mb_x0 + (page_w - est_w) * 0.5;
        let y_pt = mb_y0 + 18.0;

        attach_annotation_resources(&mut doc, page_id, Some(("FNextScanNum", font_id)), None)?;
        let ops = vec![
            Operation::new("q", vec![]),
            Operation::new("BT", vec![]),
            Operation::new("Tf", vec![Object::Name(b"FNextScanNum".to_vec()), font_pt.into()]),
            Operation::new("rg", vec![0.25_f32.into(), 0.27_f32.into(), 0.32_f32.into()]),
            Operation::new("Td", vec![x_pt.into(), y_pt.into()]),
            Operation::new("Tj", vec![crate::pdf_truetype::pdf_winansi_literal(&label)]),
            Operation::new("ET", vec![]),
            Operation::new("Q", vec![]),
        ];
        append_ops_to_page(&mut doc, page_id, ops)?;
    }

    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn resolve_page_id(doc: &Document, page_1based: u32) -> ScanResult<ObjectId> {
    let map = doc.get_pages();
    let total = map.len() as u32;
    if page_1based == 0 || page_1based > total {
        return Err(ScanError::PaginaFueraDeRango(format!(
            "La página {page_1based} está fuera de rango (el PDF tiene {total} páginas)."
        )));
    }
    map.get(&page_1based)
        .copied()
        .ok_or_else(|| ScanError::PaginaFueraDeRango(format!("No se encontró la página {page_1based}.")))
}

fn add_helvetica_font(doc: &mut Document, bold: bool) -> ObjectId {
    let base = if bold { "Helvetica-Bold" } else { "Helvetica" };
    doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type1",
        "BaseFont" => base,
        "Encoding" => "WinAnsiEncoding",
    })
}

fn add_alpha_gstate(doc: &mut Document, alpha: f32) -> ObjectId {
    doc.add_object(dictionary! {
        "Type" => "ExtGState",
        "ca" => alpha,
        "CA" => alpha,
    })
}

fn attach_annotation_resources(
    doc: &mut Document,
    page_id: ObjectId,
    font_entry: Option<(&str, ObjectId)>,
    gstate_entry: Option<(&str, ObjectId)>,
) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);

    if let Some((name, fid)) = font_entry {
        let mut font_dict = match res_dict.get(b"Font") {
            Ok(Object::Dictionary(d)) => d.clone(),
            Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
            _ => lopdf::Dictionary::new(),
        };
        font_dict.set(name, Object::Reference(fid));
        res_dict.set("Font", Object::Dictionary(font_dict));
    }

    if let Some((name, gsid)) = gstate_entry {
        let mut gs_dict = match res_dict.get(b"ExtGState") {
            Ok(Object::Dictionary(d)) => d.clone(),
            Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
            _ => lopdf::Dictionary::new(),
        };
        gs_dict.set(name, Object::Reference(gsid));
        res_dict.set("ExtGState", Object::Dictionary(gs_dict));
    }

    let new_res_id = doc.add_object(Object::Dictionary(res_dict));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Resources", Object::Reference(new_res_id));
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))
    }
}

fn append_ops_to_page(doc: &mut Document, page_id: ObjectId, ops: Vec<Operation>) -> ScanResult<()> {
    let bytes = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la anotación PDF: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, bytes));
    append_content_stream(doc, page_id, stream_id)
}

fn sanitize_long_pdf_text(raw: &str) -> String {
    raw.trim()
        .chars()
        .filter(|c| !c.is_control() && (*c as u32) <= 0xFF)
        .take(180)
        .collect()
}
