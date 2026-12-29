//! Modelos y clasificación tipográfica de diccionarios `/Font` y `/FontDescriptor` en PDFs (`lopdf`):
//! limpia prefijos de subconjunto (`ABCDEF+TimesNewRomanPS-BoldMT` → `Times New Roman`),
//! detecta familia (`sans`, `serif`, `mono`), peso (`bold`) y cursiva (`italic`), y serializa a JSON.

use lopdf::{Dictionary, Document, Object};

/// Línea o bloque de texto detectado en una página PDF con toda su huella tipográfica y geométrica.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfDetectedTextLine {
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub font_size_pt: f32,
    pub line_spacing_pt: f32,
    pub char_spacing_pt: f32,
    pub word_spacing_pt: f32,
    pub color_rgb: [u8; 3],
    pub font_family: String,
    pub family_class: String,
    pub is_bold: bool,
    pub is_italic: bool,
    pub text: String,
}

#[derive(Clone, Copy)]
pub(crate) struct Mat2D(pub [f32; 6]);

impl Mat2D {
    pub const ID: Self = Self([1.0, 0.0, 0.0, 1.0, 0.0, 0.0]);
    pub fn mul(self, r: Self) -> Self {
        let [a1, b1, c1, d1, e1, f1] = self.0;
        let [a2, b2, c2, d2, e2, f2] = r.0;
        Self([
            a1 * a2 + b1 * c2,
            a1 * b2 + b1 * d2,
            c1 * a2 + d1 * c2,
            c1 * b2 + d1 * d2,
            e1 * a2 + f1 * c2 + e2,
            e1 * b2 + f1 * d2 + f2,
        ])
    }
    pub fn tr(tx: f32, ty: f32) -> Self {
        Self([1.0, 0.0, 0.0, 1.0, tx, ty])
    }
}

pub(crate) fn read_mat(ops: &[Object]) -> Mat2D {
    Mat2D([
        obj_num_f32(&ops[0]),
        obj_num_f32(&ops[1]),
        obj_num_f32(&ops[2]),
        obj_num_f32(&ops[3]),
        obj_num_f32(&ops[4]),
        obj_num_f32(&ops[5]),
    ])
}

/// Huella tipográfica normalizada de un recurso `/Font` dentro de una página PDF,
/// incluyendo su tabla real `/Widths` en milésimas de `em` para encuadrar renglones sin recortes.
#[derive(Clone, Debug)]
pub(crate) struct FontMeta {
    pub clean_family: String,
    pub family_class: String,
    pub is_bold: bool,
    pub is_italic: bool,
    pub byte_widths: [u16; 256],
    pub has_explicit_widths: bool,
}

impl Default for FontMeta {
    fn default() -> Self {
        Self {
            clean_family: "Arial".to_string(),
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            byte_widths: build_fallback_widths(false, false),
            has_explicit_widths: false,
        }
    }
}

fn build_fallback_widths(is_mono: bool, is_bold: bool) -> [u16; 256] {
    let mut table = [if is_bold { 565_u16 } else { 525_u16 }; 256];
    for (code, slot) in table.iter_mut().enumerate() {
        *slot = if is_mono {
            600
        } else {
            match code as u8 {
                b' ' => 285,
                b'i' | b'l' | b'I' | b'.' | b',' | b':' | b';' | b'!' | b'|' | b'\'' => {
                    if is_bold { 315 } else { 280 }
                }
                b'f' | b'j' | b'r' | b't' | b'(' | b')' | b'[' | b']' => {
                    if is_bold { 375 } else { 340 }
                }
                b'm' | b'w' | b'M' | b'W' => if is_bold { 875 } else { 835 },
                b'A'..=b'Z' | 0xC0..=0xDD => if is_bold { 695 } else { 650 },
                _ => if is_bold { 565 } else { 525 },
            }
        };
    }
    table
}

pub(crate) fn parse_font_meta(doc: &Document, dict: &Dictionary) -> FontMeta {
    let raw_base = dict
        .get(b"BaseFont")
        .ok()
        .and_then(|o| o.as_name().ok())
        .map(|b| String::from_utf8_lossy(b).into_owned())
        .unwrap_or_default();

    let stripped = match raw_base.find('+') {
        Some(6) => &raw_base[7..],
        _ => raw_base.as_str(),
    };
    let lower = stripped.to_ascii_lowercase();

    let descendant_dict = resolve_descendant_cid_font(doc, dict);
    let desc_source = descendant_dict.unwrap_or(dict);
    let mut desc_bold = false;
    let mut desc_italic = false;
    let mut desc_serif = false;
    let mut desc_mono = false;
    if let Ok(desc_obj) = desc_source.get(b"FontDescriptor") {
        let desc_dict = match desc_obj {
            Object::Reference(r) => doc.get_dictionary(*r).ok(),
            Object::Dictionary(d) => Some(d),
            _ => None,
        };
        if let Some(d) = desc_dict {
            let flags = d.get(b"Flags").ok().and_then(|o| o.as_i64().ok()).unwrap_or(0);
            desc_mono = (flags & 1) != 0;
            desc_serif = (flags & 2) != 0;
            desc_italic =
                (flags & 64) != 0 || d.get(b"ItalicAngle").ok().map(obj_num_f32).unwrap_or(0.0).abs() > 1.0;
            desc_bold =
                (flags & (1 << 18)) != 0 || d.get(b"StemV").ok().map(obj_num_f32).unwrap_or(0.0) >= 125.0;
        }
    }

    let is_bold = desc_bold
        || lower.contains("bold")
        || lower.contains("black")
        || lower.contains("heavy")
        || lower.contains("demi")
        || lower.contains("semibold");
    let is_italic =
        desc_italic || lower.contains("italic") || lower.contains("oblique") || lower.contains("inclined");

    let family_part = stripped.split([',', '-']).next().unwrap_or(stripped).trim();
    let clean_family = prettify_family_name(family_part);
    let fam_low = clean_family.to_ascii_lowercase();
    let family_class = if desc_mono
        || fam_low.contains("courier")
        || fam_low.contains("consolas")
        || fam_low.contains("mono")
        || fam_low.contains("cousine")
    {
        "mono"
    } else if desc_serif
        || fam_low.contains("times")
        || fam_low.contains("georgia")
        || fam_low.contains("garamond")
        || fam_low.contains("cambria")
        || fam_low.contains("palatino")
        || fam_low.contains("serif")
        || fam_low.contains("tinos")
        || fam_low.contains("book")
    {
        "serif"
    } else {
        "sans"
    };

    let is_mono_cls = family_class == "mono";
    let mut byte_widths = build_fallback_widths(is_mono_cls, is_bold);
    let mut has_explicit_widths = false;

    let first_char = dict
        .get(b"FirstChar")
        .ok()
        .and_then(|o| match o {
            Object::Reference(r) => doc.get_object(*r).ok(),
            other => Some(other),
        })
        .and_then(|o| o.as_i64().ok())
        .unwrap_or(0)
        .clamp(0, 255) as usize;

    if let Ok(w_obj) = dict.get(b"Widths") {
        let resolved = match w_obj {
            Object::Reference(r) => doc.get_object(*r).ok(),
            other => Some(other),
        };
        if let Some(Object::Array(arr)) = resolved {
            for (offset, val) in arr.iter().enumerate() {
                let code = first_char + offset;
                if code >= 256 {
                    break;
                }
                let w = obj_num_f32(val);
                if w > 40.0 && w <= 2400.0 {
                    byte_widths[code] = w.round() as u16;
                    has_explicit_widths = true;
                }
            }
        }
    }
    if !has_explicit_widths {
        if let Some(cid_dict) = descendant_dict {
            if let Some(dw) = cid_dict.get(b"DW").ok().map(obj_num_f32).filter(|&w| w > 40.0 && w <= 2400.0) {
                let dw_u16 = dw.round() as u16;
                for slot in &mut byte_widths[32..256] {
                    *slot = dw_u16;
                }
            }
            apply_cid_w_array(doc, cid_dict, &mut byte_widths);
        }
    }

    FontMeta {
        clean_family,
        family_class: family_class.to_string(),
        is_bold,
        is_italic,
        byte_widths,
        has_explicit_widths,
    }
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

fn apply_cid_w_array(doc: &Document, cid_dict: &Dictionary, byte_widths: &mut [u16; 256]) {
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
                        let idx = start as usize + off;
                        let w = obj_num_f32(v);
                        if idx < 256 && w > 40.0 && w <= 2400.0 {
                            byte_widths[idx] = w.round() as u16;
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
                    for slot in byte_widths.iter_mut().take(end.min(255) as usize + 1).skip(start as usize) {
                        *slot = w_u16;
                    }
                }
                i += 3;
            }
            _ => break,
        }
    }
}

pub(crate) fn prettify_family_name(raw: &str) -> String {
    let trimmed = raw.trim_end_matches("PSMT").trim_end_matches("MT").trim_end_matches("PS");
    let low = trimmed.to_ascii_lowercase();
    if low.contains("timesnewroman") || low == "times" || low.contains("nextscantinos") {
        return "Times New Roman".to_string();
    }
    if low.contains("arial") || low.contains("helvetica") || low.contains("nextscanarimo") {
        return "Arial".to_string();
    }
    if low.contains("calibri") || low.contains("carlito") || low.contains("nextscancarlito") {
        return "Calibri".to_string();
    }
    if low.contains("courier") || low.contains("cousine") || low.contains("nextscancousine") {
        return "Courier New".to_string();
    }
    let without_prefix = trimmed.strip_prefix("NextScan").unwrap_or(trimmed);
    let mut spaced = String::new();
    let mut prev_lower = false;
    for ch in without_prefix.chars().filter(|c| c.is_ascii_alphanumeric() || *c == ' ') {
        if ch.is_ascii_uppercase() && prev_lower && !spaced.ends_with(' ') {
            spaced.push(' ');
        }
        prev_lower = ch.is_ascii_lowercase();
        spaced.push(ch);
    }
    let final_name = spaced.trim();
    if final_name.len() < 2 { "Arial".to_string() } else { final_name.to_string() }
}

pub(crate) fn obj_num_f32(obj: &Object) -> f32 {
    match obj {
        Object::Real(v) => *v,
        Object::Integer(v) => *v as f32,
        _ => 0.0,
    }
}

pub(crate) fn serialize_detected_lines_json(lines: &[PdfDetectedTextLine]) -> String {
    let mut out = String::from("[");
    for (idx, ln) in lines.iter().enumerate() {
        if idx > 0 {
            out.push(',');
        }
        let rgb_int = ((ln.color_rgb[0] as u32) << 16)
            | ((ln.color_rgb[1] as u32) << 8)
            | (ln.color_rgb[2] as u32);
        out.push_str(&format!(
            "{{\"x\":{:.5},\"y\":{:.5},\"w\":{:.5},\"h\":{:.5},\"fs\":{:.2},\"ls\":{:.2},\"cs\":{:.2},\"ws\":{:.2},\"rgb\":{},\"font\":\"{}\",\"cls\":\"{}\",\"bold\":{},\"italic\":{},\"text\":\"{}\"}}",
            ln.x_norm,
            ln.y_norm,
            ln.width_norm,
            ln.height_norm,
            ln.font_size_pt,
            ln.line_spacing_pt,
            ln.char_spacing_pt,
            ln.word_spacing_pt,
            rgb_int,
            escape_json_field(&ln.font_family),
            escape_json_field(&ln.family_class),
            ln.is_bold,
            ln.is_italic,
            escape_json_field(&ln.text),
        ));
    }
    out.push(']');
    out
}

fn escape_json_field(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for c in s.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if c.is_control() => {}
            other => out.push(other),
        }
    }
    out
}
