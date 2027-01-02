//! Exportación vectorial PDF en Rust con formato parcial por tramos (`RichTextSpan`):
//! permite alternar fuente (`Regular`, `Bold`, `Italic`, `BoldItalic`), color RGB y escala
//! tipográfica (`font_scale`) en una misma línea o párrafo manteniendo medición real de ancho
//! tipográfico, interlineado dinámico y alineación vectorial.

use crate::error::{ScanError, ScanResult};
use crate::pdf_direct_edit::{
    apply_rich_text_box_on_pdf, attach_resource_entry, resolve_target_page, RichTextBoxRequest,
};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_page_geom::resolve_page_visual_geom;
use crate::pdf_rich_spans_layout::{
    clamp_span_scale, measure_run, resolve_runs, run_font_pt, variant_index, wrap_styled_runs,
    FontVariantEntry,
};
use crate::pdf_stamp::append_content_stream;
use crate::pdf_truetype::{embed_font_with_metrics, measure_winansi_line_width, pdf_winansi_literal};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

/// Límite seguro de tramos parciales por cuadro de texto para evitar abuso de memoria.
pub const MAX_RICH_SPANS: usize = 512;
const MAX_SPANS_JSON_BYTES: usize = 65_536;

/// Tramo de estilo parcial aplicado al intervalo de caracteres `[start, end)` de un párrafo.
#[derive(Debug, Clone, PartialEq)]
pub struct RichTextSpan {
    pub start: usize,
    pub end: usize,
    pub is_bold: Option<bool>,
    pub is_italic: Option<bool>,
    pub text_rgb: Option<[u8; 3]>,
    pub font_scale: Option<f32>,
}

/// Parsea el JSON compacto emitido por Kotlin (`[{"s":0,"e":4,"b":true,"i":false,"c":14427686,"sc":1.3}]`)
/// sin dependencias externas y con cota estricta de seguridad.
pub fn parse_rich_spans_compact_json(raw: &str) -> Vec<RichTextSpan> {
    let trimmed = raw.trim();
    if trimmed.len() < 4 || trimmed.len() > MAX_SPANS_JSON_BYTES || !trimmed.starts_with('[') {
        return Vec::new();
    }
    let mut out = Vec::new();
    let bytes = trimmed.as_bytes();
    let mut idx = 0usize;
    while idx < bytes.len() && out.len() < MAX_RICH_SPANS {
        if bytes[idx] != b'{' {
            idx += 1;
            continue;
        }
        let start_obj = idx + 1;
        let mut end_obj = start_obj;
        while end_obj < bytes.len() && bytes[end_obj] != b'}' {
            end_obj += 1;
        }
        if end_obj >= bytes.len() {
            break;
        }
        if let Some(span) = parse_single_span_object(&trimmed[start_obj..end_obj]) {
            out.push(span);
        }
        idx = end_obj + 1;
    }
    out
}

fn parse_single_span_object(body: &str) -> Option<RichTextSpan> {
    let (mut start_opt, mut end_opt) = (None, None);
    let (mut is_bold, mut is_italic, mut text_rgb, mut font_scale) = (None, None, None, None);
    for pair in body.split(',') {
        let mut parts = pair.splitn(2, ':');
        let raw_key = parts.next()?.trim().trim_matches('"');
        let raw_val = parts.next()?.trim();
        match raw_key {
            "s" => start_opt = raw_val.parse::<usize>().ok(),
            "e" => end_opt = raw_val.parse::<usize>().ok(),
            "b" => is_bold = raw_val.parse::<bool>().ok(),
            "i" => is_italic = raw_val.parse::<bool>().ok(),
            "c" => {
                if let Ok(rgb) = raw_val.parse::<u32>() {
                    text_rgb = Some([
                        ((rgb >> 16) & 0xFF) as u8,
                        ((rgb >> 8) & 0xFF) as u8,
                        (rgb & 0xFF) as u8,
                    ]);
                }
            }
            "sc" => {
                if let Ok(sc) = raw_val.parse::<f32>() {
                    if sc.is_finite() {
                        let clamped = clamp_span_scale(sc);
                        font_scale = if (clamped - 1.0).abs() >= 0.01 {
                            Some(clamped)
                        } else {
                            None
                        };
                    }
                }
            }
            _ => {}
        }
    }
    let (s, e) = (start_opt?, end_opt?);
    if e <= s {
        return None;
    }
    Some(RichTextSpan {
        start: s,
        end: e,
        is_bold,
        is_italic,
        text_rgb,
        font_scale,
    })
}

/// Aplica un cuadro de texto con tramos parciales (`RichTextSpan`) usando una única fuente opcional.
pub fn apply_rich_text_box_with_spans_on_pdf(
    pdf_bytes: &[u8],
    req: RichTextBoxRequest,
    spans: &[RichTextSpan],
) -> ScanResult<Vec<u8>> {
    apply_rich_text_box_with_spans_dual_font_on_pdf(pdf_bytes, req, spans, None)
}

/// Aplica un cuadro de texto con tramos parciales (`RichTextSpan`) soportando doble fuente TrueType
/// real (`Regular` en `req.custom_ttf_bytes` y `Bold` opcional en `custom_bold_ttf_bytes`) con
/// sesgo oblicuo vectorial (`0.2126`) para tramos en cursiva.
pub fn apply_rich_text_box_with_spans_dual_font_on_pdf(
    pdf_bytes: &[u8],
    mut req: RichTextBoxRequest,
    spans: &[RichTextSpan],
    custom_bold_ttf_bytes: Option<&[u8]>,
) -> ScanResult<Vec<u8>> {
    if spans.is_empty() {
        if req.is_bold {
            if let Some(bold_bytes) = custom_bold_ttf_bytes.filter(|b| !b.is_empty()) {
                req.custom_ttf_bytes = Some(bold_bytes.to_vec());
            }
        }
        return apply_rich_text_box_on_pdf(pdf_bytes, req);
    }
    let coords = [req.x_norm, req.y_norm, req.width_norm, req.height_norm];
    if coords.iter().any(|v| !v.is_finite())
        || !(0.0..=0.99).contains(&req.x_norm)
        || !(0.0..=0.99).contains(&req.y_norm)
        || !(0.01..=0.995).contains(&req.width_norm)
        || !(0.008..=0.985).contains(&req.height_norm)
    {
        return Err(ScanError::EsquinasInvalidas(
            "El área de edición o corrector está fuera de la página.".to_string(),
        ));
    }
    let clean_text: String = req
        .text
        .replace("\r\n", "\n")
        .chars()
        .filter(|c| *c == '\n' || !c.is_control())
        .take(60_000)
        .collect();
    let has_text = !clean_text.trim().is_empty();
    if !req.cover_background && !has_text {
        return Err(ScanError::EsquinasInvalidas(
            "Escribe un texto o activa el cuadro corrector para cubrir un área.".to_string(),
        ));
    }

    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_target_page(&doc, req.page_1based)?;
    let geom = resolve_page_visual_geom(&doc, page_id);
    let page_w = geom.visual_w;
    let page_h = geom.visual_h;

    let box_w = (page_w * req.width_norm).max(8.0);
    let box_h = (page_h * req.height_norm).max(6.0);
    let box_x = (page_w * req.x_norm).clamp(0.0, (page_w - box_w).max(0.0));
    let box_top_y = (page_h - page_h * req.y_norm).clamp(box_h, page_h);
    let box_bottom_y = (box_top_y - box_h).max(0.0);

    let mut ops = vec![Operation::new("q", vec![]), geom.visual_cm_op()];
    if req.cover_background {
        let pdf_aabb = geom.visual_rect_to_pdf_aabb(box_x, box_bottom_y, box_x + box_w, box_top_y);
        let _ = crate::pdf_searchable_redact::purge_text_ops_in_rects(&mut doc, page_id, &[pdf_aabb], false);
        let (cr, cg, cb) = rgb_to_f32(req.cover_rgb);
        ops.push(Operation::new("q", vec![]));
        ops.push(Operation::new("rg", vec![cr.into(), cg.into(), cb.into()]));
        ops.push(Operation::new("re", vec![box_x.into(), box_bottom_y.into(), box_w.into(), box_h.into()]));
        ops.push(Operation::new("f", vec![]));
        ops.push(Operation::new("Q", vec![]));
    }

    if has_text {
        append_spanned_text_ops(
            &mut doc,
            page_id,
            &mut ops,
            &req,
            custom_bold_ttf_bytes,
            clean_text.trim_end(),
            spans,
            box_x,
            box_w,
            box_top_y,
            page_w,
            page_h,
        )?;
    }
    ops.push(Operation::new("Q", vec![]));

    let encoded = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la edición con estilos parciales: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, stream_id)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

#[allow(clippy::too_many_arguments)]
fn append_spanned_text_ops(
    doc: &mut Document,
    page_id: ObjectId,
    ops: &mut Vec<Operation>,
    req: &RichTextBoxRequest,
    custom_bold_ttf_bytes: Option<&[u8]>,
    text: &str,
    spans: &[RichTextSpan],
    box_x: f32,
    box_w: f32,
    box_top_y: f32,
    page_w: f32,
    page_h: f32,
) -> ScanResult<()> {
    let font_pt = finite_clamp(req.font_size_pt, 6.0, 200.0, 12.0);
    let line_mult = finite_clamp(req.line_spacing_mult, 0.9, 2.5, 1.25);
    let base_leading = (font_pt * line_mult).max(6.0);
    let cs_pt = finite_clamp(req.char_spacing_pt, -1.5, 8.0, 0.0);
    let ws_pt = finite_clamp(req.word_spacing_pt, -1.5, 16.0, 0.0);
    let pad_x = 2.0_f32;
    let inner_w = (box_w - pad_x * 2.0).max(font_pt * 1.5);
    let base_x = (box_x + pad_x).min((page_w - 8.0).max(0.0));

    let runs = resolve_runs(text, spans, req.is_bold, req.is_italic, req.text_rgb);
    let mut variants: [Option<FontVariantEntry>; 4] = [None, None, None, None];
    let primary_slice = req.custom_ttf_bytes.as_deref().filter(|b| !b.is_empty());
    let bold_slice = custom_bold_ttf_bytes.filter(|b| !b.is_empty());
    let reg_slice = if !req.is_bold || bold_slice.is_some() { primary_slice } else { None };

    for run in &runs {
        let idx = variant_index(run.is_bold, run.is_italic);
        if variants[idx].is_none() {
            let use_custom = if run.is_bold {
                bold_slice.or(if req.is_bold { primary_slice } else { None })
            } else {
                reg_slice
            };
            let (font_id, widths) =
                embed_font_with_metrics(doc, &req.family_class, run.is_bold, run.is_italic, use_custom)?;
            let res_name = format!("FNextScanSpan{}_{}", font_id.0, idx);
            attach_resource_entry(doc, page_id, "Font", &res_name, font_id)?;
            let skew = if run.is_italic && use_custom.is_some() { 0.2126_f32 } else { 0.0_f32 };
            variants[idx] = Some(FontVariantEntry { res_name, widths, synthetic_skew: skew });
        }
    }

    let wrapped_lines = wrap_styled_runs(&runs, inner_w, font_pt, cs_pt, ws_pt, &variants);
    ops.push(Operation::new("q", vec![]));
    ops.push(Operation::new("BT", vec![]));
    ops.push(Operation::new("Tc", vec![cs_pt.into()]));

    let mut current_top_y = box_top_y;
    for (line_idx, line_runs) in wrapped_lines.iter().enumerate() {
        if line_runs.is_empty() {
            current_top_y -= base_leading;
            continue;
        }
        let line_max_scale = line_runs
            .iter()
            .map(|r| clamp_span_scale(r.font_scale))
            .fold(1.0_f32, f32::max);
        let line_font_pt = run_font_pt(font_pt, line_max_scale);
        let raw_base_y = current_top_y - line_font_pt * 0.86;
        if raw_base_y < 2.0 {
            break;
        }
        let line_y = raw_base_y.min((page_h - 3.0).max(3.0));
        let line_w: f32 = line_runs
            .iter()
            .map(|r| measure_run(r, font_pt, cs_pt, ws_pt, &variants))
            .sum();
        let is_last = line_idx + 1 >= wrapped_lines.len()
            || wrapped_lines.get(line_idx + 1).is_some_and(|n| n.is_empty());
        let (mut cursor_x, line_tw) = match req.alignment_code {
            1 => (base_x + ((inner_w - line_w) * 0.5).max(0.0), ws_pt),
            2 => (base_x + (inner_w - line_w).max(0.0), ws_pt),
            3 if !is_last => {
                let spaces: usize = line_runs.iter().map(|r| r.text.chars().filter(|c| *c == ' ').count()).sum();
                let extra = if spaces >= 1 && inner_w > line_w {
                    ((inner_w - line_w) / spaces as f32).clamp(0.0, line_font_pt * 1.4)
                } else {
                    0.0
                };
                (base_x, ws_pt + extra)
            }
            _ => (base_x, ws_pt),
        };
        ops.push(Operation::new("Tw", vec![line_tw.into()]));
        for run in line_runs {
            if run.text.is_empty() {
                continue;
            }
            let idx = variant_index(run.is_bold, run.is_italic);
            if let Some(entry) = variants[idx].as_ref() {
                let run_pt = run_font_pt(font_pt, run.font_scale);
                let (tr, tg, tb) = rgb_to_f32(run.rgb);
                ops.push(Operation::new(
                    "Tf",
                    vec![Object::Name(entry.res_name.as_bytes().to_vec()), run_pt.into()],
                ));
                ops.push(Operation::new("rg", vec![tr.into(), tg.into(), tb.into()]));
                ops.push(Operation::new(
                    "Tm",
                    vec![1.into(), 0.into(), entry.synthetic_skew.into(), 1.into(), cursor_x.into(), line_y.into()],
                ));
                ops.push(Operation::new("Tj", vec![pdf_winansi_literal(&run.text)]));
                cursor_x += measure_winansi_line_width(&run.text, run_pt, cs_pt, line_tw, &entry.widths);
            }
        }
        current_top_y -= (line_font_pt * line_mult).max(base_leading);
    }
    ops.push(Operation::new("Tw", vec![0.0_f32.into()]));
    ops.push(Operation::new("ET", vec![]));
    ops.push(Operation::new("Q", vec![]));
    Ok(())
}

fn finite_clamp(v: f32, min: f32, max: f32, fallback: f32) -> f32 {
    if v.is_finite() { v.clamp(min, max) } else { fallback }
}

fn rgb_to_f32(rgb: [u8; 3]) -> (f32, f32, f32) {
    (rgb[0] as f32 / 255.0, rgb[1] as f32 / 255.0, rgb[2] as f32 / 255.0)
}
