//! Exportación vectorial PDF en Rust con formato parcial por tramos (`RichTextSpan`):
//! permite alternar fuente (`Regular`, `Bold`, `Italic`, `BoldItalic`) y color RGB en una misma
//! línea o párrafo manteniendo medición real de ancho tipográfico y alineación vectorial.

use crate::error::{ScanError, ScanResult};
use crate::pdf_direct_edit::{
    apply_rich_text_box_on_pdf, attach_resource_entry, resolve_target_page, RichTextBoxRequest,
};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_page_geom::resolve_page_visual_geom;
use crate::pdf_stamp::append_content_stream;
use crate::pdf_truetype::{embed_font_with_metrics, measure_winansi_line_width, pdf_winansi_literal};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};
use std::collections::BTreeSet;

/// Límite seguro de tramos parciales por cuadro de texto para evitar abuso de memoria.
pub const MAX_RICH_SPANS: usize = 512;
const MAX_SPANS_JSON_BYTES: usize = 65_536;

/// Tramo de estilo parcial aplicado al intervalo de caracteres `[start, end)` de un párrafo.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct RichTextSpan {
    pub start: usize,
    pub end: usize,
    pub is_bold: Option<bool>,
    pub is_italic: Option<bool>,
    pub text_rgb: Option<[u8; 3]>,
}

#[derive(Debug, Clone)]
struct StyledRun {
    text: String,
    is_bold: bool,
    is_italic: bool,
    rgb: [u8; 3],
}

struct FontVariantEntry {
    res_name: String,
    widths: [u16; 224],
    synthetic_skew: f32,
}

/// Parsea el JSON compacto emitido por Kotlin (`[{"s":0,"e":4,"b":true,"i":false,"c":14427686}]`)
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
        if bytes[idx] != b'{' { idx += 1; continue; }
        let start_obj = idx + 1;
        let mut end_obj = start_obj;
        while end_obj < bytes.len() && bytes[end_obj] != b'}' { end_obj += 1; }
        if end_obj >= bytes.len() { break; }
        if let Some(span) = parse_single_span_object(&trimmed[start_obj..end_obj]) { out.push(span); }
        idx = end_obj + 1;
    }
    out
}

fn parse_single_span_object(body: &str) -> Option<RichTextSpan> {
    let (mut start_opt, mut end_opt) = (None, None);
    let (mut is_bold, mut is_italic, mut text_rgb) = (None, None, None);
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
                    text_rgb = Some([((rgb >> 16) & 0xFF) as u8, ((rgb >> 8) & 0xFF) as u8, (rgb & 0xFF) as u8]);
                }
            }
            _ => {}
        }
    }
    let (s, e) = (start_opt?, end_opt?);
    if e <= s { return None; }
    Some(RichTextSpan { start: s, end: e, is_bold, is_italic, text_rgb })
}

/// Aplica un cuadro de texto con tramos parciales (`RichTextSpan`) sobre la página PDF indicada.
pub fn apply_rich_text_box_with_spans_on_pdf(
    pdf_bytes: &[u8],
    req: RichTextBoxRequest,
    spans: &[RichTextSpan],
) -> ScanResult<Vec<u8>> {
    if spans.is_empty() {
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
            &mut doc, page_id, &mut ops, &req, clean_text.trim_end(), spans,
            box_x, box_w, box_top_y, page_w, page_h,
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
    text: &str,
    spans: &[RichTextSpan],
    box_x: f32,
    box_w: f32,
    box_top_y: f32,
    page_w: f32,
    page_h: f32,
) -> ScanResult<()> {
    let font_pt = finite_clamp(req.font_size_pt, 6.0, 200.0, 12.0);
    let leading_pt = (font_pt * finite_clamp(req.line_spacing_mult, 0.9, 2.5, 1.25)).max(6.0);
    let cs_pt = finite_clamp(req.char_spacing_pt, -1.5, 8.0, 0.0);
    let ws_pt = finite_clamp(req.word_spacing_pt, -1.5, 16.0, 0.0);
    let pad_x = 2.0_f32;
    let inner_w = (box_w - pad_x * 2.0).max(font_pt * 1.5);
    let base_x = (box_x + pad_x).min((page_w - 8.0).max(0.0));
    let first_baseline_y = (box_top_y - font_pt * 0.86).clamp(3.0, (page_h - 3.0).max(3.0));

    let runs = resolve_runs(text, spans, req.is_bold, req.is_italic, req.text_rgb);
    let mut variants: [Option<FontVariantEntry>; 4] = [None, None, None, None];
    let custom_slice = req.custom_ttf_bytes.as_deref().filter(|b| !b.is_empty());

    for run in &runs {
        let idx = variant_index(run.is_bold, run.is_italic);
        if variants[idx].is_none() {
            let use_custom = if run.is_bold == req.is_bold && run.is_italic == req.is_italic { custom_slice } else { None };
            let (font_id, widths) = embed_font_with_metrics(doc, &req.family_class, run.is_bold, run.is_italic, use_custom)?;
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

    for (line_idx, line_runs) in wrapped_lines.iter().enumerate() {
        let line_y = first_baseline_y - (line_idx as f32) * leading_pt;
        if line_y < 2.0 { break; }
        if line_runs.is_empty() { continue; }
        let line_w: f32 = line_runs.iter().map(|r| measure_run(r, font_pt, cs_pt, ws_pt, &variants)).sum();
        let is_last = line_idx + 1 >= wrapped_lines.len()
            || wrapped_lines.get(line_idx + 1).is_some_and(|n| n.is_empty());
        let (mut cursor_x, line_tw) = match req.alignment_code {
            1 => (base_x + ((inner_w - line_w) * 0.5).max(0.0), ws_pt),
            2 => (base_x + (inner_w - line_w).max(0.0), ws_pt),
            3 if !is_last => {
                let spaces: usize = line_runs.iter().map(|r| r.text.chars().filter(|c| *c == ' ').count()).sum();
                let extra = if spaces >= 1 && inner_w > line_w {
                    ((inner_w - line_w) / spaces as f32).clamp(0.0, font_pt * 1.4)
                } else { 0.0 };
                (base_x, ws_pt + extra)
            }
            _ => (base_x, ws_pt),
        };
        ops.push(Operation::new("Tw", vec![line_tw.into()]));
        for run in line_runs {
            if run.text.is_empty() { continue; }
            let idx = variant_index(run.is_bold, run.is_italic);
            if let Some(entry) = variants[idx].as_ref() {
                let (tr, tg, tb) = rgb_to_f32(run.rgb);
                ops.push(Operation::new("Tf", vec![Object::Name(entry.res_name.as_bytes().to_vec()), font_pt.into()]));
                ops.push(Operation::new("rg", vec![tr.into(), tg.into(), tb.into()]));
                ops.push(Operation::new("Tm", vec![1.into(), 0.into(), entry.synthetic_skew.into(), 1.into(), cursor_x.into(), line_y.into()]));
                ops.push(Operation::new("Tj", vec![pdf_winansi_literal(&run.text)]));
                cursor_x += measure_winansi_line_width(&run.text, font_pt, cs_pt, line_tw, &entry.widths);
            }
        }
    }
    ops.push(Operation::new("Tw", vec![0.0_f32.into()]));
    ops.push(Operation::new("ET", vec![]));
    ops.push(Operation::new("Q", vec![]));
    Ok(())
}

fn finite_clamp(v: f32, min: f32, max: f32, fallback: f32) -> f32 {
    if v.is_finite() { v.clamp(min, max) } else { fallback }
}

fn variant_index(is_bold: bool, is_italic: bool) -> usize {
    (if is_bold { 1 } else { 0 }) | (if is_italic { 2 } else { 0 })
}

fn rgb_to_f32(rgb: [u8; 3]) -> (f32, f32, f32) {
    (rgb[0] as f32 / 255.0, rgb[1] as f32 / 255.0, rgb[2] as f32 / 255.0)
}

fn resolve_runs(text: &str, spans: &[RichTextSpan], base_bold: bool, base_italic: bool, base_rgb: [u8; 3]) -> Vec<StyledRun> {
    let chars: Vec<char> = text.chars().collect();
    let total = chars.len();
    if total == 0 { return Vec::new(); }
    let mut bounds = BTreeSet::from([0usize, total]);
    let mut valid = Vec::new();
    for sp in spans.iter().take(MAX_RICH_SPANS) {
        let (s, e) = (sp.start.min(total), sp.end.min(total));
        if e > s {
            bounds.insert(s);
            bounds.insert(e);
            valid.push((s, e, sp));
        }
    }
    let pts: Vec<usize> = bounds.into_iter().collect();
    let mut runs: Vec<StyledRun> = Vec::new();
    for pair in pts.windows(2) {
        let (s, e) = (pair[0], pair[1]);
        if e <= s { continue; }
        let (mut bold, mut italic, mut rgb) = (base_bold, base_italic, base_rgb);
        for (sp_s, sp_e, sp) in &valid {
            if *sp_s <= s && *sp_e >= e {
                if let Some(b) = sp.is_bold { bold = b; }
                if let Some(i) = sp.is_italic { italic = i; }
                if let Some(c) = sp.text_rgb { rgb = c; }
            }
        }
        let segment: String = chars[s..e].iter().collect();
        if let Some(last) = runs.last_mut() {
            if last.is_bold == bold && last.is_italic == italic && last.rgb == rgb {
                last.text.push_str(&segment);
                continue;
            }
        }
        runs.push(StyledRun { text: segment, is_bold: bold, is_italic: italic, rgb });
    }
    runs
}

fn measure_run(run: &StyledRun, font_pt: f32, cs_pt: f32, ws_pt: f32, variants: &[Option<FontVariantEntry>; 4]) -> f32 {
    match variants[variant_index(run.is_bold, run.is_italic)].as_ref() {
        Some(v) => measure_winansi_line_width(&run.text, font_pt, cs_pt, ws_pt, &v.widths),
        None => (run.text.chars().count() as f32) * font_pt * 0.52,
    }
}

fn wrap_styled_runs(runs: &[StyledRun], max_w: f32, font_pt: f32, cs_pt: f32, ws_pt: f32, variants: &[Option<FontVariantEntry>; 4]) -> Vec<Vec<StyledRun>> {
    let mut paragraphs: Vec<Vec<StyledRun>> = vec![Vec::new()];
    for run in runs {
        let mut iter = run.text.split('\n').peekable();
        while let Some(part) = iter.next() {
            if !part.is_empty() {
                if let Some(curr) = paragraphs.last_mut() {
                    curr.push(StyledRun { text: part.to_string(), is_bold: run.is_bold, is_italic: run.is_italic, rgb: run.rgb });
                }
            }
            if iter.peek().is_some() { paragraphs.push(Vec::new()); }
        }
    }
    let mut lines: Vec<Vec<StyledRun>> = Vec::new();
    for para in paragraphs {
        if para.is_empty() { lines.push(Vec::new()); continue; }
        let mut cur: Vec<StyledRun> = Vec::new();
        let mut cur_w = 0.0_f32;
        for tok in tokenize_paragraph(&para) {
            let tok_w: f32 = tok.iter().map(|r| measure_run(r, font_pt, cs_pt, ws_pt, variants)).sum();
            let is_space = tok.iter().all(|r| r.text.chars().all(|c| c == ' '));
            if cur.is_empty() {
                if !is_space { cur.extend(tok); cur_w = tok_w; }
            } else if cur_w + tok_w <= max_w || is_space {
                cur.extend(tok);
                cur_w += tok_w;
            } else {
                lines.push(merge_line_runs(cur));
                cur = Vec::new();
                cur_w = 0.0;
                if !is_space { cur.extend(tok); cur_w = tok_w; }
            }
        }
        if !cur.is_empty() { lines.push(merge_line_runs(cur)); }
    }
    lines
}

fn tokenize_paragraph(para: &[StyledRun]) -> Vec<Vec<StyledRun>> {
    let mut out: Vec<Vec<StyledRun>> = Vec::new();
    let mut cur: Vec<StyledRun> = Vec::new();
    let mut cur_space: Option<bool> = None;
    for run in para {
        let chars: Vec<char> = run.text.chars().collect();
        let mut i = 0usize;
        while i < chars.len() {
            let is_sp = chars[i] == ' ' || chars[i] == '\t';
            let mut j = i + 1;
            while j < chars.len() && (chars[j] == ' ' || chars[j] == '\t') == is_sp { j += 1; }
            let chunk: String = chars[i..j].iter().map(|c| if *c == '\t' { ' ' } else { *c }).collect();
            if cur_space.is_some_and(|prev| prev != is_sp) && !cur.is_empty() {
                out.push(cur);
                cur = Vec::new();
            }
            cur_space = Some(is_sp);
            cur.push(StyledRun { text: chunk, is_bold: run.is_bold, is_italic: run.is_italic, rgb: run.rgb });
            i = j;
        }
    }
    if !cur.is_empty() { out.push(cur); }
    out
}

fn merge_line_runs(runs: Vec<StyledRun>) -> Vec<StyledRun> {
    let mut out: Vec<StyledRun> = Vec::new();
    for run in runs {
        if let Some(last) = out.last_mut() {
            if last.is_bold == run.is_bold && last.is_italic == run.is_italic && last.rgb == run.rgb {
                last.text.push_str(&run.text);
                continue;
            }
        }
        out.push(run);
    }
    while let Some(last) = out.last_mut() {
        let trimmed = last.text.trim_end_matches(' ');
        if trimmed.is_empty() {
            out.pop();
        } else {
            if trimmed.len() != last.text.len() { last.text = trimmed.to_string(); }
            break;
        }
    }
    out
}
