//! Inspección tipográfica y geométrica real de páginas PDF (`lopdf`) para edición directa
//! *Tap-to-Edit*: detecta coordenadas normalizadas, fuente, familia, peso, cursiva, tamaño (`pt`),
//! interlineado, espaciados y color de tinta.

use crate::error::{ScanError, ScanResult};
use crate::pdf_editor::load_pdf_checked;
use crate::pdf_font_meta::{
    obj_num_f32, parse_font_meta, read_mat, serialize_detected_lines_json, FontMeta, Mat2D,
};
pub use crate::pdf_font_meta::PdfDetectedTextLine;
use crate::pdf_page_geom::{resolve_page_visual_geom, PageVisualGeom};
use lopdf::content::{Content, Operation};
use lopdf::{Document, Encoding, Object};
use std::collections::BTreeMap;

struct RichSpan {
    x: f32,
    y: f32,
    end_x: f32,
    font_size: f32,
    char_space: f32,
    word_space: f32,
    rgb: [u8; 3],
    meta: FontMeta,
    text: String,
}

/// Inspecciona una página (`1-indexada`) devolviendo todas sus líneas de texto con estilo y geometría.
pub fn inspect_pdf_page_layout(
    pdf_bytes: &[u8],
    page_1based: u32,
) -> ScanResult<Vec<PdfDetectedTextLine>> {
    let doc = load_pdf_checked(pdf_bytes, "documento")?;
    let pages = doc.get_pages();
    let total = pages.len() as u32;
    if page_1based == 0 || page_1based > total {
        return Err(ScanError::PaginaFueraDeRango(format!(
            "La página {page_1based} está fuera de rango (el PDF tiene {total} páginas)."
        )));
    }
    let Some(&page_id) = pages.get(&page_1based) else {
        return Err(ScanError::PaginaFueraDeRango(format!("No se encontró la página {page_1based}.")));
    };
    let geom = resolve_page_visual_geom(&doc, page_id);

    let mut encodings = BTreeMap::new();
    let mut font_metas = BTreeMap::new();
    if let Ok(fonts) = doc.get_page_fonts(page_id) {
        for (name, dict) in fonts {
            if let Ok(enc) = dict.get_font_encoding(&doc) {
                encodings.insert(name.clone(), enc);
            }
            font_metas.insert(name, parse_font_meta(&doc, dict));
        }
    }

    let Ok(content_bytes) = doc.get_page_content(page_id) else {
        return Ok(Vec::new());
    };
    let Ok(content) = Content::decode(&content_bytes) else {
        return Ok(Vec::new());
    };

    let spans = collect_rich_spans(&content.operations, &encodings, &font_metas, &geom);
    Ok(group_spans_to_detected_lines(spans, geom.visual_w, geom.visual_h))
}

/// Serializa el mapa tipográfico de una página en JSON compacto y escapado para la frontera JNI.
pub fn inspect_pdf_page_layout_json(pdf_bytes: &[u8], page_1based: u32) -> ScanResult<String> {
    let lines = inspect_pdf_page_layout(pdf_bytes, page_1based)?;
    Ok(serialize_detected_lines_json(&lines))
}

fn collect_rich_spans<'a>(
    ops: &[Operation],
    encodings: &'a BTreeMap<Vec<u8>, Encoding<'a>>,
    metas: &'a BTreeMap<Vec<u8>, FontMeta>,
    geom: &PageVisualGeom,
) -> Vec<RichSpan> {
    let mut ctm = Mat2D::ID;
    let mut stack: Vec<(Mat2D, [u8; 3])> = Vec::new();
    let mut tm = Mat2D::ID;
    let mut tlm = Mat2D::ID;
    let mut leading = 12.0_f32;
    let mut font_size = 11.0_f32;
    let mut char_space = 0.0_f32;
    let mut word_space = 0.0_f32;
    let mut h_scale = 1.0_f32;
    let mut rgb = [17_u8, 17_u8, 20_u8];
    let mut active_enc: Option<&Encoding<'_>> = None;
    let mut active_meta = FontMeta::default();
    let mut spans = Vec::new();

    for op in ops {
        match op.operator.as_str() {
            "q" => stack.push((ctm, rgb)),
            "Q" => {
                if let Some((prev_c, prev_rgb)) = stack.pop() {
                    ctm = prev_c;
                    rgb = prev_rgb;
                }
            }
            "cm" if op.operands.len() >= 6 => ctm = read_mat(&op.operands).mul(ctm),
            "BT" => {
                tm = Mat2D::ID;
                tlm = Mat2D::ID;
            }
            "rg" if op.operands.len() >= 3 => {
                rgb = [
                    (obj_num_f32(&op.operands[0]).clamp(0.0, 1.0) * 255.0).round() as u8,
                    (obj_num_f32(&op.operands[1]).clamp(0.0, 1.0) * 255.0).round() as u8,
                    (obj_num_f32(&op.operands[2]).clamp(0.0, 1.0) * 255.0).round() as u8,
                ];
            }
            "g" if !op.operands.is_empty() => {
                let v = (obj_num_f32(&op.operands[0]).clamp(0.0, 1.0) * 255.0).round() as u8;
                rgb = [v, v, v];
            }
            "k" if op.operands.len() >= 4 => {
                let c = obj_num_f32(&op.operands[0]).clamp(0.0, 1.0);
                let m = obj_num_f32(&op.operands[1]).clamp(0.0, 1.0);
                let y = obj_num_f32(&op.operands[2]).clamp(0.0, 1.0);
                let k = obj_num_f32(&op.operands[3]).clamp(0.0, 1.0);
                rgb = [
                    ((1.0 - c) * (1.0 - k) * 255.0).round() as u8,
                    ((1.0 - m) * (1.0 - k) * 255.0).round() as u8,
                    ((1.0 - y) * (1.0 - k) * 255.0).round() as u8,
                ];
            }
            "Tf" if op.operands.len() >= 2 => {
                if let Ok(name) = op.operands[0].as_name() {
                    active_enc = encodings.get(name);
                    active_meta = metas.get(name).cloned().unwrap_or_default();
                }
                let sz = obj_num_f32(&op.operands[1]).abs();
                if sz > 0.1 {
                    font_size = sz;
                }
            }
            "TL" if !op.operands.is_empty() => leading = obj_num_f32(&op.operands[0]),
            "Tc" if !op.operands.is_empty() => char_space = obj_num_f32(&op.operands[0]),
            "Tw" if !op.operands.is_empty() => word_space = obj_num_f32(&op.operands[0]),
            "Tz" if !op.operands.is_empty() => {
                let pct = obj_num_f32(&op.operands[0]);
                if pct > 1.0 {
                    h_scale = pct / 100.0;
                }
            }
            "Tm" if op.operands.len() >= 6 => {
                tm = read_mat(&op.operands);
                tlm = tm;
            }
            "Td" if op.operands.len() >= 2 => {
                tlm = Mat2D::tr(obj_num_f32(&op.operands[0]), obj_num_f32(&op.operands[1])).mul(tlm);
                tm = tlm;
            }
            "TD" if op.operands.len() >= 2 => {
                let ty = obj_num_f32(&op.operands[1]);
                leading = -ty;
                tlm = Mat2D::tr(obj_num_f32(&op.operands[0]), ty).mul(tlm);
                tm = tlm;
            }
            "T*" => {
                tlm = Mat2D::tr(0.0, -leading).mul(tlm);
                tm = tlm;
            }
            "'" | "\"" | "Tj" | "TJ" => {
                if op.operator == "'" || op.operator == "\"" {
                    tlm = Mat2D::tr(0.0, -leading).mul(tlm);
                    tm = tlm;
                }
                let slice = if op.operator == "\"" && op.operands.len() >= 3 {
                    &op.operands[2..]
                } else {
                    &op.operands
                };
                for operand in slice {
                    emit_rich_operand(
                        operand, active_enc, &active_meta, &mut tm, ctm, font_size, char_space,
                        word_space, h_scale, rgb, geom, &mut spans,
                    );
                }
            }
            _ => {}
        }
    }
    spans
}

#[allow(clippy::too_many_arguments)]
fn emit_rich_operand(
    operand: &Object,
    enc: Option<&Encoding<'_>>,
    meta: &FontMeta,
    tm: &mut Mat2D,
    ctm: Mat2D,
    fs: f32,
    cs: f32,
    ws: f32,
    hs: f32,
    rgb: [u8; 3],
    geom: &PageVisualGeom,
    spans: &mut Vec<RichSpan>,
) {
    match operand {
        Object::String(bytes, _) => push_rich_span(bytes, enc, meta, tm, ctm, fs, cs, ws, hs, rgb, geom, spans),
        Object::Array(items) => {
            for item in items {
                match item {
                    Object::String(bytes, _) => {
                        push_rich_span(bytes, enc, meta, tm, ctm, fs, cs, ws, hs, rgb, geom, spans);
                    }
                    Object::Integer(k) => *tm = Mat2D::tr(-(*k as f32 / 1000.0) * fs * hs, 0.0).mul(*tm),
                    Object::Real(k) => *tm = Mat2D::tr(-(*k / 1000.0) * fs * hs, 0.0).mul(*tm),
                    _ => {}
                }
            }
        }
        _ => {}
    }
}

#[allow(clippy::too_many_arguments)]
fn push_rich_span(
    bytes: &[u8],
    enc: Option<&Encoding<'_>>,
    meta: &FontMeta,
    tm: &mut Mat2D,
    ctm: Mat2D,
    fs: f32,
    cs: f32,
    ws: f32,
    hs: f32,
    rgb: [u8; 3],
    geom: &PageVisualGeom,
    spans: &mut Vec<RichSpan>,
) {
    let decoded = enc
        .and_then(|e| Document::decode_text(e, bytes).ok())
        .unwrap_or_else(|| bytes.iter().map(|&b| b as char).collect());
    if decoded.is_empty() {
        return;
    }
    let world0 = tm.mul(ctm);
    let (vx0, vy0) = geom.pdf_to_visual_point(world0.0[4], world0.0[5]);
    let scale_y = world0.0[3].hypot(world0.0[2]).max(0.5);
    let eff_fs = (fs * scale_y).clamp(6.0, 200.0);
    let mut adv = 0.0_f32;
    let is_multibyte_cid = bytes.len() >= 2 && bytes.len() > decoded.chars().count() + 1 && !meta.has_explicit_widths;
    if !is_multibyte_cid && meta.has_explicit_widths {
        for &b in bytes {
            let em = meta.byte_widths[b as usize] as f32 / 1000.0;
            adv += (em * fs + if b == b' ' { cs + ws } else { cs }) * hs;
        }
    } else {
        for ch in decoded.chars() {
            let idx = (ch as u32).min(255) as usize;
            let em = meta.byte_widths[idx] as f32 / 1000.0;
            adv += (em * fs + if ch == ' ' { cs + ws } else { cs }) * hs;
        }
    }
    *tm = Mat2D::tr(adv, 0.0).mul(*tm);
    let world1 = tm.mul(ctm);
    let (vx1, _) = geom.pdf_to_visual_point(world1.0[4], world1.0[5]);
    let (x0, x1) = (vx0.min(vx1), vx0.max(vx1).max(vx0 + 1.0));
    if !decoded.chars().all(char::is_control) {
        spans.push(RichSpan {
            x: x0,
            y: vy0,
            end_x: x1,
            font_size: eff_fs,
            char_space: cs * scale_y,
            word_space: ws * scale_y,
            rgb,
            meta: meta.clone(),
            text: decoded.replace('\u{00A0}', " "),
        });
    }
}

fn group_spans_to_detected_lines(
    mut spans: Vec<RichSpan>,
    page_w: f32,
    page_h: f32,
) -> Vec<PdfDetectedTextLine> {
    spans.retain(|s| !s.text.trim().is_empty() && s.x.is_finite() && s.y.is_finite());
    spans.sort_by(|a, b| b.y.total_cmp(&a.y).then_with(|| a.x.total_cmp(&b.x)));
    let mut rows: Vec<(f32, f32, Vec<RichSpan>)> = Vec::new();
    for sp in spans {
        if let Some(r) = rows
            .iter_mut()
            .find(|(ry, rfs, _)| (sp.y - *ry).abs() <= (*rfs).max(sp.font_size) * 0.46)
        {
            let n = r.2.len() as f32;
            r.0 = (r.0 * n + sp.y) / (n + 1.0);
            r.1 = r.1.max(sp.font_size);
            r.2.push(sp);
        } else {
            rows.push((sp.y, sp.font_size, vec![sp]));
        }
    }
    rows.sort_by(|a, b| b.0.total_cmp(&a.0));

    let mut raw_lines: Vec<(f32, PdfDetectedTextLine)> = Vec::new();
    for (baseline_y, max_fs, mut row_spans) in rows {
        row_spans.sort_by(|a, b| a.x.total_cmp(&b.x));
        let mut clusters: Vec<Vec<RichSpan>> = Vec::new();
        for sp in row_spans {
            if let Some(last_cluster) = clusters.last_mut() {
                let prev_end = last_cluster.iter().map(|s| s.end_x).fold(f32::MIN, f32::max);
                if (sp.x - prev_end) <= max_fs * 2.8 {
                    last_cluster.push(sp);
                    continue;
                }
            }
            clusters.push(vec![sp]);
        }
        for cl in clusters {
            let Some(first) = cl.first() else { continue };
            let min_x = cl.iter().map(|s| s.x).fold(f32::MAX, f32::min).clamp(0.0, page_w);
            let max_x = cl.iter().map(|s| s.end_x).fold(f32::MIN, f32::max).clamp(min_x + 4.0, page_w);
            let mut txt = String::new();
            let mut prev_end: Option<f32> = None;
            for sp in &cl {
                if let Some(px) = prev_end {
                    if (sp.x - px) > sp.font_size * 0.16 && !txt.ends_with(' ') && !sp.text.starts_with(' ') {
                        txt.push(' ');
                    }
                }
                txt.push_str(&sp.text);
                prev_end = Some(prev_end.map_or(sp.end_x, |o| o.max(sp.end_x)));
            }
            let clean_txt = txt.split_whitespace().collect::<Vec<_>>().join(" ");
            if clean_txt.is_empty() {
                continue;
            }
            let top_pdf_y = (baseline_y + max_fs * 0.88).clamp(0.0, page_h);
            let box_h_pt = (max_fs * 1.24).max(8.0);
            let x_norm = (min_x / page_w).clamp(0.0, 0.98);
            let y_norm = ((page_h - top_pdf_y) / page_h).clamp(0.0, 0.98);
            let w_norm = ((max_x - min_x + max_fs * 0.35) / page_w).clamp(0.02, (1.0 - x_norm).max(0.02));
            let h_norm = (box_h_pt / page_h).clamp(0.009, (1.0 - y_norm).max(0.009));

            raw_lines.push((
                baseline_y,
                PdfDetectedTextLine {
                    x_norm,
                    y_norm,
                    width_norm: w_norm,
                    height_norm: h_norm,
                    font_size_pt: first.font_size,
                    line_spacing_pt: first.font_size * 1.22,
                    char_spacing_pt: first.char_space.clamp(-1.5, 8.0),
                    word_spacing_pt: first.word_space.clamp(-1.5, 16.0),
                    color_rgb: first.rgb,
                    font_family: first.meta.clean_family.clone(),
                    family_class: first.meta.family_class.clone(),
                    is_bold: first.meta.is_bold,
                    is_italic: first.meta.is_italic,
                    text: clean_txt,
                },
            ));
        }
    }

    for i in 0..raw_lines.len() {
        let (y_curr, ref ln_curr) = raw_lines[i];
        let fs = ln_curr.font_size_pt;
        let neighbor_dy = raw_lines
            .iter()
            .skip(i + 1)
            .find(|(_, other)| (other.x_norm - ln_curr.x_norm).abs() < 0.08)
            .map(|(y_next, _)| (y_curr - *y_next).abs());
        if let Some(dy) = neighbor_dy {
            if dy >= fs * 0.95 && dy <= fs * 2.3 {
                raw_lines[i].1.line_spacing_pt = dy;
            }
        }
    }
    raw_lines.into_iter().map(|(_, ln)| ln).collect()
}
