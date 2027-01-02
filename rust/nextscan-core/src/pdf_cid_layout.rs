//! Utilidades de medición tipográfica para fuentes compuestas `/Type0` (`CIDFont` / `Identity-H`)
//! usadas en documentos judiciales, formularios y exportaciones de oficina.
//!
//! Mantiene los anchos `/W` indexados por CID (`u16`) separados de la tabla `byte_widths: [u16; 256]`
//! para impedir que un ancho CID colisione con letras ASCII/WinAnsi y desplace o entrelace palabras.

use crate::pdf_font_meta::{obj_num_f32, FontMeta, PdfDetectedTextLine};
use lopdf::{Dictionary, Document, Object};
use std::collections::BTreeMap;

/// Fragmento tipográfico decodificado y posicionado en coordenadas visuales de página.
pub(crate) struct RichSpan {
    pub x: f32,
    pub y: f32,
    pub end_x: f32,
    pub font_size: f32,
    pub char_space: f32,
    pub word_space: f32,
    pub rgb: [u8; 3],
    pub meta: FontMeta,
    pub text: String,
}

/// Información CID extraída de `/DescendantFonts` de una fuente `/Type0`.
#[derive(Clone, Debug, Default)]
pub(crate) struct CidWidthTable {
    pub is_type0_cid: bool,
    pub default_width: u16,
    pub widths: BTreeMap<u16, u16>,
}

/// Resuelve si `dict` es una fuente compuesta `/Type0` y extrae su diccionario descendiente y `/W`.
pub(crate) fn parse_type0_cid_widths<'a>(
    doc: &'a Document,
    dict: &'a Dictionary,
) -> (Option<&'a Dictionary>, CidWidthTable) {
    let is_type0 = dict
        .get(b"Subtype")
        .ok()
        .and_then(|o| o.as_name().ok())
        .is_some_and(|s| s == b"Type0");
    let descendant = resolve_descendant_cid_font(doc, dict);
    let mut table = CidWidthTable {
        is_type0_cid: is_type0 || descendant.is_some(),
        default_width: 0,
        widths: BTreeMap::new(),
    };
    let Some(cid_dict) = descendant else {
        return (None, table);
    };
    if let Some(dw) = cid_dict
        .get(b"DW")
        .ok()
        .map(obj_num_f32)
        .filter(|&w| w > 40.0 && w <= 2400.0)
    {
        table.default_width = dw.round() as u16;
    }
    collect_cid_w_map(doc, cid_dict, &mut table.widths);
    (Some(cid_dict), table)
}

fn resolve_descendant_cid_font<'a>(doc: &'a Document, dict: &'a Dictionary) -> Option<&'a Dictionary> {
    let desc_arr = match dict.get(b"DescendantFonts").ok()? {
        Object::Array(arr) => arr,
        Object::Reference(r) => doc.get_object(*r).ok()?.as_array().ok()?,
        _ => return None,
    };
    match desc_arr.first()? {
        Object::Reference(r) => doc.get_dictionary(*r).ok(),
        Object::Dictionary(d) => Some(d),
        _ => None,
    }
}

fn collect_cid_w_map(doc: &Document, cid_dict: &Dictionary, out: &mut BTreeMap<u16, u16>) {
    let arr = match cid_dict.get(b"W").ok() {
        Some(Object::Array(a)) => a,
        Some(Object::Reference(r)) => match doc.get_object(*r).ok().and_then(|o| o.as_array().ok()) {
            Some(a) => a,
            None => return,
        },
        _ => return,
    };
    let mut i = 0_usize;
    while i + 1 < arr.len() {
        let start = arr[i].as_i64().unwrap_or(-1);
        match &arr[i + 1] {
            Object::Array(widths) => {
                if start >= 0 {
                    for (off, v) in widths.iter().enumerate() {
                        let cid = start + off as i64;
                        let w = obj_num_f32(v);
                        if (0..=65535).contains(&cid) && w > 40.0 && w <= 2400.0 {
                            out.insert(cid as u16, w.round() as u16);
                        }
                    }
                }
                i += 2;
            }
            _ if i + 2 < arr.len() => {
                let end = arr[i + 1].as_i64().unwrap_or(-1);
                let w = obj_num_f32(&arr[i + 2]);
                if start >= 0 && end >= start && w > 40.0 && w <= 2400.0 {
                    let w_u16 = w.round() as u16;
                    let capped_end = end.min(65535) as usize;
                    for cid in (start as usize)..=capped_end {
                        out.insert(cid as u16, w_u16);
                        if out.len() > 8192 {
                            return;
                        }
                    }
                }
                i += 3;
            }
            _ => break,
        }
    }
}

/// Calcula el avance horizontal exacto en espacio de texto para fuentes `/Type0` CID y simples.
pub(crate) fn measure_text_advance(
    meta: &FontMeta,
    raw_bytes: &[u8],
    decoded: &str,
    fs: f32,
    cs: f32,
    ws: f32,
    hs: f32,
) -> f32 {
    let mut adv = 0.0_f32;
    if meta.is_type0_cid && raw_bytes.len() >= 2 && raw_bytes.len().is_multiple_of(2) {
        let mut chars = decoded.chars();
        for pair in raw_bytes.as_chunks::<2>().0 {
            let cid = u16::from_be_bytes(*pair);
            let ch_opt = chars.next();
            let em_u16 = if let Some(&w) = meta.cid_widths.get(&cid) {
                w
            } else if let Some(ch) = ch_opt {
                meta.byte_widths[(ch as u32).min(255) as usize]
            } else if meta.cid_default_width > 0 && meta.cid_default_width < 950 {
                meta.cid_default_width
            } else {
                525
            };
            let is_space = ch_opt == Some(' ');
            adv += (em_u16 as f32 / 1000.0 * fs + if is_space { cs + ws } else { cs }) * hs;
        }
        return adv;
    }
    if meta.has_explicit_widths {
        for &b in raw_bytes {
            let em = meta.byte_widths[b as usize] as f32 / 1000.0;
            adv += (em * fs + if b == b' ' { cs + ws } else { cs }) * hs;
        }
    } else {
        for ch in decoded.chars() {
            let em = meta.byte_widths[(ch as u32).min(255) as usize] as f32 / 1000.0;
            adv += (em * fs + if ch == ' ' { cs + ws } else { cs }) * hs;
        }
    }
    adv
}

/// Agrupa fragmentos posicionales en líneas visuales ordenadas sin entrelazar palabras superpuestas.
pub(crate) fn group_spans_to_detected_lines(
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
            let mut prev_span: Option<(f32, &str)> = None;
            for sp in &cl {
                // Deduplicación defensiva frente a falso negrita por doble trazado superpuesto
                if let Some((px0, ptxt)) = prev_span {
                    if ptxt == sp.text.as_str() && (sp.x - px0).abs() <= sp.font_size * 0.35 {
                        continue;
                    }
                }
                if let Some(px) = prev_end {
                    if (sp.x - px) > sp.font_size * 0.16 && !txt.ends_with(' ') && !sp.text.starts_with(' ') {
                        txt.push(' ');
                    }
                }
                txt.push_str(&sp.text);
                prev_end = Some(prev_end.map_or(sp.end_x, |o| o.max(sp.end_x)));
                prev_span = Some((sp.x, sp.text.as_str()));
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
