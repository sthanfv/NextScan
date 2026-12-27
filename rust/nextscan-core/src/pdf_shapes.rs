//! Estampado vectorial nativo de formas geométricas, flechas, casillas de verificación (`✓`/`✗`/`☑`)
//! y sellos rápidos profesionales con marco doble e inclinación opcional sobre PDFs existentes (`lopdf`)
//! sin rasterizar el documento original.

use crate::error::{ScanError, ScanResult};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_stamp::{append_content_stream, extract_page_resources_clone, resolve_page_media_box};
use crate::pdf_truetype::pdf_winansi_literal;
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

const BEZIER_KAPPA: f32 = 0.552_284_75;

/// Solicitud para estampar una forma vectorial o casilla en una página PDF.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfShapeRequest {
    pub page_1based: u32,
    pub kind_code: i32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub stroke_rgb: [u8; 3],
    pub stroke_width_pt: f32,
    pub filled: bool,
}

/// Solicitud para estampar un sello rápido profesional con marco doble, rotación opcional y fecha.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfQuickStampRequest {
    pub page_1based: u32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub color_rgb: [u8; 3],
    pub tilted: bool,
    pub label: String,
    pub date_label: String,
}

/// Estampa una forma geométrica, flecha o casilla (`0..=6`) sin rasterizar la página original.
pub fn stamp_shape_on_pdf(pdf_bytes: &[u8], req: PdfShapeRequest) -> ScanResult<Vec<u8>> {
    validate_rect(req.x_norm, req.y_norm, req.width_norm, req.height_norm)?;
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, req.page_1based)?;
    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let box_w = (page_w * req.width_norm).max(10.0);
    let box_h = (page_h * req.height_norm).max(10.0);
    let x = (mb_x0 + page_w * req.x_norm).clamp(mb_x0, (mb_x1 - box_w).max(mb_x0));
    let y = (mb_y1 - page_h * req.y_norm - box_h).clamp(mb_y0, (mb_y1 - box_h).max(mb_y0));
    let stroke_w = req.stroke_width_pt.clamp(1.0, 8.0);
    let pad = (stroke_w * 0.7 + 1.5).min(box_w.min(box_h) * 0.25);
    let rx = x + pad;
    let ry = y + pad;
    let rw = (box_w - pad * 2.0).max(4.0);
    let rh = (box_h - pad * 2.0).max(4.0);

    let gs_id = if req.filled { Some(add_fill_gstate(&mut doc, 0.16)) } else { None };
    if let Some(id) = gs_id {
        attach_resources(&mut doc, page_id, &[], Some(("GSNextScanFill", id)))?;
    }

    let (r, g, b) = to_rgb_f32(req.stroke_rgb);
    let mut ops = vec![
        Operation::new("q", vec![]),
        Operation::new("w", vec![stroke_w.into()]),
        Operation::new("J", vec![1.into()]),
        Operation::new("j", vec![1.into()]),
        Operation::new("RG", vec![r.into(), g.into(), b.into()]),
        Operation::new("rg", vec![r.into(), g.into(), b.into()]),
    ];

    match req.kind_code {
        1 => {
            if req.filled {
                ops.push(Operation::new("q", vec![]));
                ops.push(Operation::new("gs", vec![Object::Name(b"GSNextScanFill".to_vec())]));
                push_ellipse_ops(&mut ops, rx + rw * 0.5, ry + rh * 0.5, rw * 0.5, rh * 0.5);
                ops.push(Operation::new("f", vec![]));
                ops.push(Operation::new("Q", vec![]));
            }
            push_ellipse_ops(&mut ops, rx + rw * 0.5, ry + rh * 0.5, rw * 0.5, rh * 0.5);
            ops.push(Operation::new("S", vec![]));
        }
        2 => {
            let mid_y = ry + rh * 0.5;
            ops.push(Operation::new("m", vec![rx.into(), mid_y.into()]));
            ops.push(Operation::new("l", vec![(rx + rw).into(), mid_y.into()]));
            ops.push(Operation::new("S", vec![]));
        }
        3 => {
            let mid_y = ry + rh * 0.5;
            let head_len = (rw * 0.28).min((rh * 0.85).max(stroke_w * 3.8)).max(8.0);
            let head_half_h = (rh * 0.44).min(head_len * 0.65).max(4.0);
            let tip_x = rx + rw;
            let shaft_end = (tip_x - head_len * 0.72).max(rx);
            ops.push(Operation::new("m", vec![rx.into(), mid_y.into()]));
            ops.push(Operation::new("l", vec![shaft_end.into(), mid_y.into()]));
            ops.push(Operation::new("S", vec![]));
            ops.push(Operation::new("m", vec![tip_x.into(), mid_y.into()]));
            ops.push(Operation::new("l", vec![(tip_x - head_len).into(), (mid_y + head_half_h).into()]));
            ops.push(Operation::new("l", vec![(tip_x - head_len).into(), (mid_y - head_half_h).into()]));
            ops.push(Operation::new("h", vec![]));
            ops.push(Operation::new("f", vec![]));
        }
        4 => {
            ops.push(Operation::new("m", vec![(rx + rw * 0.14).into(), (ry + rh * 0.46).into()]));
            ops.push(Operation::new("l", vec![(rx + rw * 0.40).into(), (ry + rh * 0.16).into()]));
            ops.push(Operation::new("l", vec![(rx + rw * 0.88).into(), (ry + rh * 0.82).into()]));
            ops.push(Operation::new("S", vec![]));
        }
        5 => {
            ops.push(Operation::new("m", vec![(rx + rw * 0.16).into(), (ry + rh * 0.84).into()]));
            ops.push(Operation::new("l", vec![(rx + rw * 0.84).into(), (ry + rh * 0.16).into()]));
            ops.push(Operation::new("S", vec![]));
            ops.push(Operation::new("m", vec![(rx + rw * 0.84).into(), (ry + rh * 0.84).into()]));
            ops.push(Operation::new("l", vec![(rx + rw * 0.16).into(), (ry + rh * 0.16).into()]));
            ops.push(Operation::new("S", vec![]));
        }
        6 => {
            let side = rw.min(rh);
            let bx = rx + (rw - side) * 0.5;
            let by = ry + (rh - side) * 0.5;
            if req.filled {
                ops.push(Operation::new("q", vec![]));
                ops.push(Operation::new("gs", vec![Object::Name(b"GSNextScanFill".to_vec())]));
                ops.push(Operation::new("re", vec![bx.into(), by.into(), side.into(), side.into()]));
                ops.push(Operation::new("f", vec![]));
                ops.push(Operation::new("Q", vec![]));
            }
            ops.push(Operation::new("re", vec![bx.into(), by.into(), side.into(), side.into()]));
            ops.push(Operation::new("S", vec![]));
            ops.push(Operation::new("m", vec![(bx + side * 0.22).into(), (by + side * 0.46).into()]));
            ops.push(Operation::new("l", vec![(bx + side * 0.43).into(), (by + side * 0.24).into()]));
            ops.push(Operation::new("l", vec![(bx + side * 0.79).into(), (by + side * 0.72).into()]));
            ops.push(Operation::new("S", vec![]));
        }
        _ => {
            if req.filled {
                ops.push(Operation::new("q", vec![]));
                ops.push(Operation::new("gs", vec![Object::Name(b"GSNextScanFill".to_vec())]));
                ops.push(Operation::new("re", vec![rx.into(), ry.into(), rw.into(), rh.into()]));
                ops.push(Operation::new("f", vec![]));
                ops.push(Operation::new("Q", vec![]));
            }
            ops.push(Operation::new("re", vec![rx.into(), ry.into(), rw.into(), rh.into()]));
            ops.push(Operation::new("S", vec![]));
        }
    }
    ops.push(Operation::new("Q", vec![]));

    append_ops(&mut doc, page_id, ops)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Estampa un sello rápido profesional con marco doble, rotación `-12°`/`0°` y fecha opcional.
pub fn stamp_quick_stamp_on_pdf(pdf_bytes: &[u8], req: PdfQuickStampRequest) -> ScanResult<Vec<u8>> {
    validate_rect(req.x_norm, req.y_norm, req.width_norm, req.height_norm)?;
    let label = sanitize_short_text(&req.label, 24).to_uppercase();
    let final_label = if label.is_empty() { "APROBADO".to_string() } else { label };
    let clean_date = sanitize_short_text(&req.date_label, 18);

    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, req.page_1based)?;
    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let box_w = (page_w * req.width_norm).max(48.0);
    let box_h = (page_h * req.height_norm).max(24.0);
    let x = (mb_x0 + page_w * req.x_norm).clamp(mb_x0, (mb_x1 - box_w).max(mb_x0));
    let y = (mb_y1 - page_h * req.y_norm - box_h).clamp(mb_y0, (mb_y1 - box_h).max(mb_y0));
    let cx = x + box_w * 0.5;
    let cy = y + box_h * 0.5;
    let hw = box_w * 0.5;
    let hh = box_h * 0.5;
    let inset = box_w.min(box_h) * 0.085;

    let f_bold = add_font(&mut doc, true);
    let f_reg = add_font(&mut doc, false);
    let gs_id = add_fill_gstate(&mut doc, 0.14);
    attach_resources(
        &mut doc,
        page_id,
        &[("FNextScanStB", f_bold), ("FNextScanStR", f_reg)],
        Some(("GSNextScanFill", gs_id)),
    )?;

    let (r, g, b) = to_rgb_f32(req.color_rgb);
    let rad = if req.tilted { 12.0_f32.to_radians() } else { 0.0_f32 };
    let c = rad.cos();
    let s = rad.sin();

    let mut ops = vec![
        Operation::new("q", vec![]),
        Operation::new("cm", vec![c.into(), s.into(), (-s).into(), c.into(), cx.into(), cy.into()]),
        Operation::new("RG", vec![r.into(), g.into(), b.into()]),
        Operation::new("rg", vec![r.into(), g.into(), b.into()]),
        Operation::new("q", vec![]),
        Operation::new("gs", vec![Object::Name(b"GSNextScanFill".to_vec())]),
        Operation::new("re", vec![(-hw).into(), (-hh).into(), box_w.into(), box_h.into()]),
        Operation::new("f", vec![]),
        Operation::new("Q", vec![]),
        Operation::new("w", vec![2.2_f32.into()]),
        Operation::new("j", vec![1.into()]),
        Operation::new("re", vec![(-hw).into(), (-hh).into(), box_w.into(), box_h.into()]),
        Operation::new("S", vec![]),
        Operation::new("w", vec![0.9_f32.into()]),
        Operation::new(
            "re",
            vec![(-hw + inset).into(), (-hh + inset).into(), (box_w - inset * 2.0).into(), (box_h - inset * 2.0).into()],
        ),
        Operation::new("S", vec![]),
    ];

    let has_date = !clean_date.is_empty();
    let target_pt = (box_h * if has_date { 0.34 } else { 0.44 }).clamp(8.0, 26.0);
    let max_title_w = (box_w - inset * 3.2).max(24.0);
    let raw_w = (final_label.chars().count().max(1) as f32 * target_pt * 0.62).max(1.0);
    let title_pt = if raw_w > max_title_w { (target_pt * (max_title_w / raw_w)).max(6.5) } else { target_pt };
    let title_w = final_label.chars().count() as f32 * title_pt * 0.62;
    let title_y = if has_date { box_h * 0.04 } else { -title_pt * 0.34 };

    ops.push(Operation::new("BT", vec![]));
    ops.push(Operation::new("Tf", vec![Object::Name(b"FNextScanStB".to_vec()), title_pt.into()]));
    ops.push(Operation::new("Td", vec![(-title_w * 0.5).into(), title_y.into()]));
    ops.push(Operation::new("Tj", vec![pdf_winansi_literal(&final_label)]));
    ops.push(Operation::new("ET", vec![]));

    if has_date {
        let date_pt = (box_h * 0.21).clamp(6.5, 13.0);
        let date_w = clean_date.chars().count() as f32 * date_pt * 0.52;
        let date_y = -hh + inset + date_pt * 0.42;
        ops.push(Operation::new("BT", vec![]));
        ops.push(Operation::new("Tf", vec![Object::Name(b"FNextScanStR".to_vec()), date_pt.into()]));
        ops.push(Operation::new("Td", vec![(-date_w * 0.5).into(), date_y.into()]));
        ops.push(Operation::new("Tj", vec![pdf_winansi_literal(&clean_date)]));
        ops.push(Operation::new("ET", vec![]));
    }
    ops.push(Operation::new("Q", vec![]));

    append_ops(&mut doc, page_id, ops)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn push_ellipse_ops(ops: &mut Vec<Operation>, cx: f32, cy: f32, rx: f32, ry: f32) {
    let ox = rx * BEZIER_KAPPA;
    let oy = ry * BEZIER_KAPPA;
    ops.push(Operation::new("m", vec![(cx + rx).into(), cy.into()]));
    ops.push(Operation::new("c", vec![(cx + rx).into(), (cy + oy).into(), (cx + ox).into(), (cy + ry).into(), cx.into(), (cy + ry).into()]));
    ops.push(Operation::new("c", vec![(cx - ox).into(), (cy + ry).into(), (cx - rx).into(), (cy + oy).into(), (cx - rx).into(), cy.into()]));
    ops.push(Operation::new("c", vec![(cx - rx).into(), (cy - oy).into(), (cx - ox).into(), (cy - ry).into(), cx.into(), (cy - ry).into()]));
    ops.push(Operation::new("c", vec![(cx + ox).into(), (cy - ry).into(), (cx + rx).into(), (cy - oy).into(), (cx + rx).into(), cy.into()]));
    ops.push(Operation::new("h", vec![]));
}

fn validate_rect(x: f32, y: f32, w: f32, h: f32) -> ScanResult<()> {
    if ![x, y, w, h].iter().all(|v| v.is_finite())
        || !(0.0..=0.995).contains(&x)
        || !(0.0..=0.995).contains(&y)
        || !(0.01..=0.995).contains(&w)
        || !(0.01..=0.96).contains(&h)
    {
        return Err(ScanError::EsquinasInvalidas(
            "La ubicación de la forma o sello está fuera de la página.".to_string(),
        ));
    }
    Ok(())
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

fn to_rgb_f32(rgb: [u8; 3]) -> (f32, f32, f32) {
    (rgb[0] as f32 / 255.0, rgb[1] as f32 / 255.0, rgb[2] as f32 / 255.0)
}

fn add_font(doc: &mut Document, bold: bool) -> ObjectId {
    doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type1",
        "BaseFont" => if bold { "Helvetica-Bold" } else { "Helvetica" },
        "Encoding" => "WinAnsiEncoding",
    })
}

fn add_fill_gstate(doc: &mut Document, alpha: f32) -> ObjectId {
    doc.add_object(dictionary! { "Type" => "ExtGState", "ca" => alpha, "CA" => alpha })
}

fn attach_resources(
    doc: &mut Document,
    page_id: ObjectId,
    fonts: &[(&str, ObjectId)],
    gstate: Option<(&str, ObjectId)>,
) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);
    if !fonts.is_empty() {
        let mut font_dict = match res_dict.get(b"Font") {
            Ok(Object::Dictionary(d)) => d.clone(),
            Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
            _ => lopdf::Dictionary::new(),
        };
        for (name, id) in fonts {
            font_dict.set(*name, Object::Reference(*id));
        }
        res_dict.set("Font", Object::Dictionary(font_dict));
    }
    if let Some((name, gsid)) = gstate {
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

fn append_ops(doc: &mut Document, page_id: ObjectId, ops: Vec<Operation>) -> ScanResult<()> {
    let bytes = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar el elemento vectorial PDF: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, bytes));
    append_content_stream(doc, page_id, stream_id)
}

fn sanitize_short_text(raw: &str, max_len: usize) -> String {
    raw.trim()
        .chars()
        .filter(|c| !c.is_control() && (*c as u32) <= 0xFF)
        .take(max_len)
        .collect()
}
