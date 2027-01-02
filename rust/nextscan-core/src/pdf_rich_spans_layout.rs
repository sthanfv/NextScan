//! Resolución de tramos multi-estilo (`RichTextSpan`) y ajuste de líneas por ancho real
//! con soporte de escala tipográfica independiente por fragmento (`font_scale`).

use crate::pdf_rich_spans::{RichTextSpan, MAX_RICH_SPANS};
use crate::pdf_truetype::measure_winansi_line_width;
use std::collections::BTreeSet;

/// Escala mínima permitida por fragmento de texto (65 % del tamaño base).
pub(crate) const MIN_SPAN_FONT_SCALE: f32 = 0.65;
/// Escala máxima permitida por fragmento de texto (220 % del tamaño base).
pub(crate) const MAX_SPAN_FONT_SCALE: f32 = 2.20;

/// Tramo contiguo de texto con estilo ya resuelto (peso, cursiva, color RGB y escala relativa).
#[derive(Debug, Clone)]
pub(crate) struct StyledRun {
    pub(crate) text: String,
    pub(crate) is_bold: bool,
    pub(crate) is_italic: bool,
    pub(crate) rgb: [u8; 3],
    pub(crate) font_scale: f32,
}

/// Variante tipográfica incrustada en la página junto con sus métricas de ancho WinAnsi.
pub(crate) struct FontVariantEntry {
    pub(crate) res_name: String,
    pub(crate) widths: [u16; 224],
    pub(crate) synthetic_skew: f32,
}

/// Calcula el índice de variante tipográfica (`0..=3`) combinando negrita y cursiva.
pub(crate) fn variant_index(is_bold: bool, is_italic: bool) -> usize {
    (if is_bold { 1 } else { 0 }) | (if is_italic { 2 } else { 0 })
}

/// Normaliza una escala parcial finita al rango seguro `[0.65..=2.20]`.
pub(crate) fn clamp_span_scale(raw: f32) -> f32 {
    if raw.is_finite() {
        raw.clamp(MIN_SPAN_FONT_SCALE, MAX_SPAN_FONT_SCALE)
    } else {
        1.0
    }
}

/// Calcula el tamaño efectivo en puntos PDF de un tramo combinando tamaño base y escala relativa.
pub(crate) fn run_font_pt(base_font_pt: f32, font_scale: f32) -> f32 {
    (base_font_pt * clamp_span_scale(font_scale)).clamp(5.0, 220.0)
}

/// Resuelve los intervalos solapados de `spans` en una lista lineal de tramos contiguos.
pub(crate) fn resolve_runs(
    text: &str,
    spans: &[RichTextSpan],
    base_bold: bool,
    base_italic: bool,
    base_rgb: [u8; 3],
) -> Vec<StyledRun> {
    let chars: Vec<char> = text.chars().collect();
    let total = chars.len();
    if total == 0 {
        return Vec::new();
    }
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
        if e <= s {
            continue;
        }
        let (mut bold, mut italic, mut rgb, mut scale) = (base_bold, base_italic, base_rgb, 1.0_f32);
        for (sp_s, sp_e, sp) in &valid {
            if *sp_s <= s && *sp_e >= e {
                if let Some(b) = sp.is_bold {
                    bold = b;
                }
                if let Some(i) = sp.is_italic {
                    italic = i;
                }
                if let Some(c) = sp.text_rgb {
                    rgb = c;
                }
                if let Some(sc) = sp.font_scale {
                    scale = clamp_span_scale(sc);
                }
            }
        }
        let segment: String = chars[s..e].iter().collect();
        if let Some(last) = runs.last_mut() {
            if same_run_style(last, bold, italic, rgb, scale) {
                last.text.push_str(&segment);
                continue;
            }
        }
        runs.push(StyledRun {
            text: segment,
            is_bold: bold,
            is_italic: italic,
            rgb,
            font_scale: scale,
        });
    }
    runs
}

/// Mide el ancho real en puntos PDF de un tramo aplicando su tamaño escalado propio.
pub(crate) fn measure_run(
    run: &StyledRun,
    base_font_pt: f32,
    cs_pt: f32,
    ws_pt: f32,
    variants: &[Option<FontVariantEntry>; 4],
) -> f32 {
    let eff_pt = run_font_pt(base_font_pt, run.font_scale);
    match variants[variant_index(run.is_bold, run.is_italic)].as_ref() {
        Some(v) => measure_winansi_line_width(&run.text, eff_pt, cs_pt, ws_pt, &v.widths),
        None => (run.text.chars().count() as f32) * eff_pt * 0.52,
    }
}

/// Ajusta los tramos estilizados en líneas respetando saltos explícitos y el ancho máximo útil.
pub(crate) fn wrap_styled_runs(
    runs: &[StyledRun],
    max_w: f32,
    font_pt: f32,
    cs_pt: f32,
    ws_pt: f32,
    variants: &[Option<FontVariantEntry>; 4],
) -> Vec<Vec<StyledRun>> {
    let mut paragraphs: Vec<Vec<StyledRun>> = vec![Vec::new()];
    for run in runs {
        let mut iter = run.text.split('\n').peekable();
        while let Some(part) = iter.next() {
            if !part.is_empty() {
                if let Some(curr) = paragraphs.last_mut() {
                    curr.push(StyledRun {
                        text: part.to_string(),
                        is_bold: run.is_bold,
                        is_italic: run.is_italic,
                        rgb: run.rgb,
                        font_scale: run.font_scale,
                    });
                }
            }
            if iter.peek().is_some() {
                paragraphs.push(Vec::new());
            }
        }
    }
    let mut lines: Vec<Vec<StyledRun>> = Vec::new();
    for para in paragraphs {
        if para.is_empty() {
            lines.push(Vec::new());
            continue;
        }
        let mut cur: Vec<StyledRun> = Vec::new();
        let mut cur_w = 0.0_f32;
        for tok in tokenize_paragraph(&para) {
            let tok_w: f32 = tok
                .iter()
                .map(|r| measure_run(r, font_pt, cs_pt, ws_pt, variants))
                .sum();
            let is_space = tok.iter().all(|r| r.text.chars().all(|c| c == ' '));
            if cur.is_empty() {
                if !is_space {
                    cur.extend(tok);
                    cur_w = tok_w;
                }
            } else if cur_w + tok_w <= max_w || is_space {
                cur.extend(tok);
                cur_w += tok_w;
            } else {
                lines.push(merge_line_runs(cur));
                cur = Vec::new();
                cur_w = 0.0;
                if !is_space {
                    cur.extend(tok);
                    cur_w = tok_w;
                }
            }
        }
        if !cur.is_empty() {
            lines.push(merge_line_runs(cur));
        }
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
            while j < chars.len() && (chars[j] == ' ' || chars[j] == '\t') == is_sp {
                j += 1;
            }
            let chunk: String = chars[i..j]
                .iter()
                .map(|c| if *c == '\t' { ' ' } else { *c })
                .collect();
            if cur_space.is_some_and(|prev| prev != is_sp) && !cur.is_empty() {
                out.push(cur);
                cur = Vec::new();
            }
            cur_space = Some(is_sp);
            cur.push(StyledRun {
                text: chunk,
                is_bold: run.is_bold,
                is_italic: run.is_italic,
                rgb: run.rgb,
                font_scale: run.font_scale,
            });
            i = j;
        }
    }
    if !cur.is_empty() {
        out.push(cur);
    }
    out
}

fn merge_line_runs(runs: Vec<StyledRun>) -> Vec<StyledRun> {
    let mut out: Vec<StyledRun> = Vec::new();
    for run in runs {
        if let Some(last) = out.last_mut() {
            if same_run_style(last, run.is_bold, run.is_italic, run.rgb, run.font_scale) {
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
            if trimmed.len() != last.text.len() {
                last.text = trimmed.to_string();
            }
            break;
        }
    }
    out
}

fn same_run_style(run: &StyledRun, is_bold: bool, is_italic: bool, rgb: [u8; 3], font_scale: f32) -> bool {
    run.is_bold == is_bold
        && run.is_italic == is_italic
        && run.rgb == rgb
        && (run.font_scale - font_scale).abs() < 0.01
}
