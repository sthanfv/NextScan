//! Funciones estructurales PDF v2 en Rust (`lopdf`):
//! - Capa de texto OCR invisible (`3 Tr`) con soporte `/CropBox` y `/Rotate`.
//! - Censura irreversible fail-closed: delega purga física de operadores de texto en `pdf_redact_ops`
//!   y pinta bloques negros opacos sobre la geometría visual normalizada.
//! - Saneamiento en Modo Lectura Segura contra `/JS`, `/AA`, `/XFA`, `/RichMedia`, `/Launch`.

use crate::error::{ScanError, ScanResult};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_page_geom::resolve_page_visual_geom;
use crate::pdf_stamp::{append_content_stream, extract_page_resources_clone};
use crate::pdf_truetype::{encode_winansi_bytes, pdf_winansi_literal};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

pub(crate) use crate::pdf_redact_ops::purge_text_ops_in_rects;

/// Palabra OCR con su caja normalizada `[0..1]` desde la esquina superior izquierda visual.
#[derive(Debug, Clone, PartialEq)]
pub struct OcrWordBox {
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub text: String,
}

/// Rectángulo normalizado `[0..1]` para censura irreversible sobre una página PDF.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct RedactionRectSpec {
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
}

/// Inserta una capa invisible de texto OCR (`3 Tr`) sobre la página indicada.
pub fn embed_invisible_ocr_layer_on_pdf(
    pdf_bytes: &[u8],
    page_1based: u32,
    words: &[OcrWordBox],
) -> ScanResult<Vec<u8>> {
    if words.is_empty() {
        return Ok(pdf_bytes.to_vec());
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, page_1based)?;
    let geom = resolve_page_visual_geom(&doc, page_id);
    let page_w = geom.visual_w;
    let page_h = geom.visual_h;

    let font_id = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type1",
        "BaseFont" => "Helvetica",
        "Encoding" => "WinAnsiEncoding",
    });
    let font_res = format!("FNextScanOcr{}", font_id.0);
    attach_font_resource(&mut doc, page_id, &font_res, font_id)?;

    let mut ops = Vec::with_capacity(words.len() * 5 + 6);
    ops.push(Operation::new("q", vec![]));
    ops.push(geom.visual_cm_op());
    ops.push(Operation::new("BT", vec![]));
    ops.push(Operation::new("Tr", vec![3_i64.into()]));

    for word in words {
        let clean: String = word.text.chars().filter(|c| !c.is_control()).take(128).collect();
        let trimmed = clean.trim();
        if trimmed.is_empty()
            || !word.x_norm.is_finite()
            || !word.y_norm.is_finite()
            || !word.width_norm.is_finite()
            || !word.height_norm.is_finite()
        {
            continue;
        }
        let target_w = (page_w * word.width_norm.clamp(0.004, 1.0)).max(2.0);
        let target_h = (page_h * word.height_norm.clamp(0.004, 0.5)).max(4.0);
        let font_pt = (target_h * 0.85).clamp(4.0, 96.0);
        let winansi_len = encode_winansi_bytes(trimmed).len().max(1) as f32;
        let est_w = (winansi_len * 0.52 * font_pt).max(1.0);
        let h_scale = ((target_w / est_w) * 100.0).clamp(25.0, 350.0);

        let x = (page_w * word.x_norm.clamp(0.0, 0.99)).clamp(0.0, (page_w - 2.0).max(0.0));
        let y_top = page_h - page_h * word.y_norm.clamp(0.0, 0.99);
        let baseline_y = (y_top - target_h * 0.82).clamp(1.0, (page_h - 1.0).max(1.0));

        ops.push(Operation::new("Tf", vec![Object::Name(font_res.clone().into_bytes()), font_pt.into()]));
        ops.push(Operation::new("Tz", vec![h_scale.into()]));
        ops.push(Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), x.into(), baseline_y.into()]));
        ops.push(Operation::new("Tj", vec![pdf_winansi_literal(trimmed)]));
    }

    ops.push(Operation::new("Tr", vec![0_i64.into()]));
    ops.push(Operation::new("ET", vec![]));
    ops.push(Operation::new("Q", vec![]));

    let encoded = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la capa de texto OCR: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, stream_id)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Censura irreversible fail-closed: purga texto subyacente y pinta bloques negros opacos.
pub fn redact_regions_destructively_on_pdf(
    pdf_bytes: &[u8],
    page_1based: u32,
    rects: &[RedactionRectSpec],
) -> ScanResult<Vec<u8>> {
    if rects.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Selecciona al menos una zona para aplicar censura irreversible.".to_string(),
        ));
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, page_1based)?;
    let geom = resolve_page_visual_geom(&doc, page_id);
    let page_w = geom.visual_w;
    let page_h = geom.visual_h;

    let visual_rects: Vec<(f32, f32, f32, f32)> = rects
        .iter()
        .filter(|r| {
            r.x_norm.is_finite()
                && r.y_norm.is_finite()
                && r.width_norm.is_finite()
                && r.height_norm.is_finite()
                && r.width_norm >= 0.005
                && r.height_norm >= 0.005
        })
        .map(|r| {
            let x0 = page_w * r.x_norm.clamp(0.0, 0.99);
            let w = page_w * r.width_norm.clamp(0.005, 1.0);
            let top = page_h - page_h * r.y_norm.clamp(0.0, 0.99);
            let h = page_h * r.height_norm.clamp(0.005, 1.0);
            let y0 = (top - h).max(0.0);
            (x0, y0, (x0 + w).min(page_w), top.min(page_h))
        })
        .collect();
    if visual_rects.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Las zonas de censura están fuera de los márgenes válidos.".to_string(),
        ));
    }

    let pdf_rects: Vec<(f32, f32, f32, f32)> = visual_rects
        .iter()
        .map(|&(vx0, vy0, vx1, vy1)| geom.visual_rect_to_pdf_aabb(vx0, vy0, vx1, vy1))
        .collect();

    purge_text_ops_in_rects(&mut doc, page_id, &pdf_rects, true)?;

    let mut black_ops = vec![
        Operation::new("q", vec![]),
        geom.visual_cm_op(),
        Operation::new("rg", vec![0.0_f32.into(), 0.0_f32.into(), 0.0_f32.into()]),
    ];
    for &(x0, y0, x1, y1) in &visual_rects {
        black_ops.push(Operation::new(
            "re",
            vec![x0.into(), y0.into(), (x1 - x0).max(2.0).into(), (y1 - y0).max(2.0).into()],
        ));
        black_ops.push(Operation::new("f", vec![]));
    }
    black_ops.push(Operation::new("Q", vec![]));
    let encoded = Content { operations: black_ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la capa de censura: {e}"))
    })?;
    let overlay_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, overlay_id)?;

    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Neutraliza acciones activas (`/JS`, `/JavaScript`, `/AA`, `/OpenAction`, `/XFA`, `/RichMedia`, `/Launch`).
pub fn sanitize_active_pdf_content(pdf_bytes: &[u8]) -> ScanResult<Vec<u8>> {
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let active_keys: [&[u8]; 9] = [
        b"JavaScript", b"JS", b"AA", b"OpenAction", b"XFA", b"RichMedia", b"Launch", b"SubmitForm", b"ImportData",
    ];
    let ids: Vec<ObjectId> = doc.objects.keys().copied().collect();
    for id in ids {
        if let Ok(Object::Dictionary(dict)) = doc.get_object_mut(id) {
            for key in active_keys { dict.remove(key); }
            let drop_action = matches!(dict.get(b"A"), Ok(Object::Dictionary(a_dict)) if is_dangerous_action_dict(a_dict));
            if drop_action { dict.remove(b"A"); }
        }
    }
    doc.prune_objects();
    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn is_dangerous_action_dict(dict: &lopdf::Dictionary) -> bool {
    match dict.get(b"S") {
        Ok(Object::Name(n)) => matches!(n.as_slice(), b"JavaScript" | b"Launch" | b"SubmitForm" | b"ImportData" | b"URI"),
        _ => dict.has(b"JS"),
    }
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

fn attach_font_resource(doc: &mut Document, page_id: ObjectId, font_name: &str, font_id: ObjectId) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);
    let mut fonts = match res_dict.get(b"Font") {
        Ok(Object::Dictionary(d)) => d.clone(),
        Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
        _ => lopdf::Dictionary::new(),
    };
    fonts.set(font_name, Object::Reference(font_id));
    res_dict.set("Font", Object::Dictionary(fonts));
    let new_res_id = doc.add_object(Object::Dictionary(res_dict));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Resources", Object::Reference(new_res_id));
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))
    }
}
