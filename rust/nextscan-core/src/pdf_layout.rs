//! Inspección tipográfica y geométrica real de páginas PDF (`lopdf`) para edición directa
//! *Tap-to-Edit*: detecta coordenadas normalizadas, fuente, familia, peso, cursiva, tamaño (`pt`),
//! interlineado, espaciados y color de tinta.

use crate::error::{ScanError, ScanResult};
use crate::pdf_cid_layout::{group_spans_to_detected_lines, measure_text_advance, RichSpan};
use crate::pdf_editor::load_pdf_checked;
use crate::pdf_font_meta::{
    obj_num_f32, parse_font_meta, read_mat, serialize_detected_lines_json, FontMeta, Mat2D,
};
pub use crate::pdf_font_meta::PdfDetectedTextLine;
use crate::pdf_page_geom::{resolve_page_visual_geom, PageVisualGeom};
use lopdf::content::{Content, Operation};
use lopdf::{Document, Encoding, Object};
use std::collections::BTreeMap;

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
    let mut stack: Vec<(Mat2D, [u8; 3], i64)> = Vec::new();
    let mut tm = Mat2D::ID;
    let mut tlm = Mat2D::ID;
    let mut leading = 12.0_f32;
    let mut font_size = 11.0_f32;
    let mut char_space = 0.0_f32;
    let mut word_space = 0.0_f32;
    let mut h_scale = 1.0_f32;
    let mut rgb = [17_u8, 17_u8, 20_u8];
    let mut render_mode = 0_i64;
    let mut active_enc: Option<&Encoding<'_>> = None;
    let mut active_meta = FontMeta::default();
    let mut visible_spans = Vec::new();
    let mut invisible_ocr_spans = Vec::new();

    for op in ops {
        match op.operator.as_str() {
            "q" => stack.push((ctm, rgb, render_mode)),
            "Q" => {
                if let Some((prev_c, prev_rgb, prev_tr)) = stack.pop() {
                    ctm = prev_c;
                    rgb = prev_rgb;
                    render_mode = prev_tr;
                }
            }
            "Tr" if !op.operands.is_empty() => {
                render_mode = op.operands[0].as_i64().unwrap_or(render_mode);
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
                let target_spans = if render_mode == 3 {
                    &mut invisible_ocr_spans
                } else if render_mode == 7 {
                    continue;
                } else {
                    &mut visible_spans
                };
                for operand in slice {
                    emit_rich_operand(
                        operand, active_enc, &active_meta, &mut tm, ctm, font_size, char_space,
                        word_space, h_scale, rgb, geom, target_spans,
                    );
                }
            }
            _ => {}
        }
    }
    if !visible_spans.is_empty() { visible_spans } else { invisible_ocr_spans }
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
            let mut acc: Option<(f32, f32, f32, f32, f32, String)> = None;
            let flush = |acc_opt: &mut Option<(f32, f32, f32, f32, f32, String)>, out: &mut Vec<RichSpan>| {
                if let Some((sx, sy, ex, eff_fs, scale_y, text)) = acc_opt.take() {
                    if !text.chars().all(char::is_control) && !text.trim().is_empty() {
                        out.push(RichSpan {
                            x: sx.min(ex),
                            y: sy,
                            end_x: sx.max(ex).max(sx.min(ex) + 1.0),
                            font_size: eff_fs,
                            char_space: cs * scale_y,
                            word_space: ws * scale_y,
                            rgb,
                            meta: meta.clone(),
                            text: text.replace('\u{00A0}', " "),
                        });
                    }
                }
            };
            for item in items {
                match item {
                    Object::String(bytes, _) => {
                        let decoded = enc
                            .and_then(|e| Document::decode_text(e, bytes).ok())
                            .unwrap_or_else(|| bytes.iter().map(|&b| b as char).collect());
                        if decoded.is_empty() {
                            continue;
                        }
                        let world0 = tm.mul(ctm);
                        let (vx0, vy0) = geom.pdf_to_visual_point(world0.0[4], world0.0[5]);
                        let scale_y = world0.0[3].hypot(world0.0[2]).max(0.5);
                        let eff_fs = (fs * scale_y).clamp(6.0, 200.0);
                        let adv = measure_text_advance(meta, bytes, &decoded, fs, cs, ws, hs);
                        *tm = Mat2D::tr(adv, 0.0).mul(*tm);
                        let world1 = tm.mul(ctm);
                        let (vx1, _) = geom.pdf_to_visual_point(world1.0[4], world1.0[5]);
                        if let Some((_, _, ref mut ex, _, _, ref mut buf)) = acc {
                            buf.push_str(&decoded);
                            *ex = vx1;
                        } else {
                            acc = Some((vx0, vy0, vx1, eff_fs, scale_y, decoded));
                        }
                    }
                    Object::Integer(k) => {
                        let kf = *k as f32;
                        *tm = Mat2D::tr(-(kf / 1000.0) * fs * hs, 0.0).mul(*tm);
                        if kf <= -1200.0 || kf >= 900.0 {
                            flush(&mut acc, spans);
                        } else if kf <= -180.0 {
                            if let Some((_, _, _, _, _, ref mut buf)) = acc {
                                if !buf.ends_with(' ') {
                                    buf.push(' ');
                                }
                            }
                        }
                    }
                    Object::Real(k) => {
                        let kf = *k;
                        *tm = Mat2D::tr(-(kf / 1000.0) * fs * hs, 0.0).mul(*tm);
                        if kf <= -1200.0 || kf >= 900.0 {
                            flush(&mut acc, spans);
                        } else if kf <= -180.0 {
                            if let Some((_, _, _, _, _, ref mut buf)) = acc {
                                if !buf.ends_with(' ') {
                                    buf.push(' ');
                                }
                            }
                        }
                    }
                    _ => {}
                }
            }
            flush(&mut acc, spans);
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
    let adv = measure_text_advance(meta, bytes, &decoded, fs, cs, ws, hs);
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
