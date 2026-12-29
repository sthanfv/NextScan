//! Validación binaria de fuentes SFNT (`.ttf` / `.otf`), codificación `WinAnsiEncoding` completa
//! para español, incrustación vectorial TrueType (`/FontFile2`) y ajuste multilínea exacto.

use crate::error::{ScanError, ScanResult};
use lopdf::{dictionary, Document, Object, ObjectId, Stream, StringFormat};
use ttf_parser::{name_id, Face};

/// Tamaño máximo seguro de una fuente `.ttf` / `.otf` aceptada por el motor (2 MB).
pub const MAX_SAFE_FONT_BYTES: usize = 2 * 1024 * 1024;
/// Tamaño mínimo estructural de un archivo SFNT válido.
const MIN_SAFE_FONT_BYTES: usize = 256;

/// Verifica la estructura binaria SFNT de una fuente `.ttf`/`.otf` descargada o importada
/// y devuelve su nombre tipográfico limpio si todas las tablas son seguras y legibles.
pub fn validate_sfnt_font_bytes(font_bytes: &[u8]) -> ScanResult<String> {
    if font_bytes.len() < MIN_SAFE_FONT_BYTES {
        return Err(ScanError::ErrorCodificacion(
            "El archivo de fuente está vacío o incompleto.".to_string(),
        ));
    }
    if font_bytes.len() > MAX_SAFE_FONT_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(
            "El archivo de fuente supera el límite seguro de 2 MB.".to_string(),
        ));
    }
    let magic = [font_bytes[0], font_bytes[1], font_bytes[2], font_bytes[3]];
    let valid_magic = magic == [0x00, 0x01, 0x00, 0x00]
        || &magic == b"OTTO"
        || &magic == b"true";
    if !valid_magic {
        return Err(ScanError::ErrorCodificacion(
            "El archivo recibido no tiene una firma TrueType/OpenType válida.".to_string(),
        ));
    }
    let face = Face::parse(font_bytes, 0).map_err(|_| {
        ScanError::ErrorCodificacion(
            "La estructura interna de tablas de la fuente es inválida o está dañada.".to_string(),
        )
    })?;
    if face.units_per_em() < 64 || face.number_of_glyphs() < 32 {
        return Err(ScanError::ErrorCodificacion(
            "La fuente no contiene métricas tipográficas utilizables.".to_string(),
        ));
    }
    if face.glyph_index('A').is_none() || face.glyph_index('a').is_none() {
        return Err(ScanError::ErrorCodificacion(
            "La fuente no incluye el alfabeto latino básico requerido.".to_string(),
        ));
    }
    let family = extract_clean_family_name(&face);
    Ok(if family.is_empty() { "Fuente Personalizada".to_string() } else { family })
}

fn extract_clean_family_name(face: &Face<'_>) -> String {
    for rec in face.names() {
        if rec.name_id == name_id::TYPOGRAPHIC_FAMILY || rec.name_id == name_id::FAMILY {
            if let Some(decoded) = rec.to_string() {
                let clean: String = decoded
                    .chars()
                    .filter(|c| c.is_alphanumeric() || matches!(c, ' ' | '-' | '_'))
                    .take(48)
                    .collect();
                let trimmed = clean.trim();
                if trimmed.len() >= 2 {
                    return trimmed.to_string();
                }
            }
        }
    }
    String::new()
}

/// Convierte texto UTF-8 (incluyendo tildes, `ñ`, `¿`, `¡`, `€`, comillas y guiones) a bytes
/// `WinAnsiEncoding` (Windows-1252) de 1 byte para operadores PDF `Tj`/`TJ`.
pub fn encode_winansi_bytes(text: &str) -> Vec<u8> {
    let mut out = Vec::with_capacity(text.len());
    for ch in text.chars() {
        if ch.is_control() {
            continue;
        }
        let code = ch as u32;
        let byte = match code {
            0x20..=0x7E | 0xA0..=0xFF => code as u8,
            0x20AC => 0x80, // €
            0x201A => 0x82, // ‚
            0x0192 => 0x83, // ƒ
            0x201E => 0x84, // „
            0x2026 => 0x85, // …
            0x2020 => 0x86, // †
            0x2021 => 0x87, // ‡
            0x02C6 => 0x88, // ˆ
            0x2030 => 0x89, // ‰
            0x0160 => 0x8A, // Š
            0x2039 => 0x8B, // ‹
            0x0152 => 0x8C, // Œ
            0x017D => 0x8E, // Ž
            0x2018 => 0x91, // ‘
            0x2019 => 0x92, // ’
            0x201C => 0x93, // “
            0x201D => 0x94, // ”
            0x2022 => 0x95, // •
            0x2013 => 0x96, // –
            0x2014 => 0x97, // —
            0x02DC => 0x98, // ˜
            0x2122 => 0x99, // ™
            0x0161 => 0x9A, // š
            0x203A => 0x9B, // ›
            0x0153 => 0x9C, // œ
            0x017E => 0x9E, // ž
            0x0178 => 0x9F, // Ÿ
            _ => b'?',
        };
        out.push(byte);
    }
    out
}

/// Construye un objeto `Object::String` literal en codificación `WinAnsiEncoding`.
pub fn pdf_winansi_literal(text: &str) -> Object {
    Object::String(encode_winansi_bytes(text), StringFormat::Literal)
}

fn winansi_byte_to_char(byte: u8) -> Option<char> {
    match byte {
        0x20..=0x7E | 0xA0..=0xFF => Some(byte as char),
        0x80 => Some('€'),
        0x82 => Some('‚'),
        0x84 => Some('„'),
        0x85 => Some('…'),
        0x8B => Some('‹'),
        0x8C => Some('Œ'),
        0x91 => Some('‘'),
        0x92 => Some('’'),
        0x93 => Some('“'),
        0x94 => Some('”'),
        0x95 => Some('•'),
        0x96 => Some('–'),
        0x97 => Some('—'),
        0x99 => Some('™'),
        0x9B => Some('›'),
        0x9C => Some('œ'),
        0x9F => Some('Ÿ'),
        _ => None,
    }
}

/// Incrusta una fuente `.ttf` real (`/Subtype /TrueType` + `/FontFile2` + `/Widths` reales) o
/// registra la variante Base-14 equivalente, devolviendo su `ObjectId` y anchos `32..=255` en milésimas de `em`.
pub fn embed_font_with_metrics(
    doc: &mut Document,
    family_class: &str,
    bold: bool,
    italic: bool,
    custom_ttf: Option<&[u8]>,
) -> ScanResult<(ObjectId, [u16; 224])> {
    if let Some(ttf_bytes) = custom_ttf.filter(|b| !b.is_empty()) {
        let family = validate_sfnt_font_bytes(ttf_bytes)?;
        let face = Face::parse(ttf_bytes, 0).map_err(|_| {
            ScanError::ErrorCodificacion("No se pudieron leer las métricas de la fuente.".to_string())
        })?;
        // `/Subtype /TrueType` exige contornos `glyf`; si es CFF (`OTTO`), usamos Base-14 seguro
        if &ttf_bytes[0..4] != b"OTTO" {
            return embed_real_truetype(doc, ttf_bytes, &face, &family, bold, italic);
        }
    }
    Ok(add_base14_font_with_metrics(doc, family_class, bold, italic))
}

fn embed_real_truetype(
    doc: &mut Document,
    ttf_bytes: &[u8],
    face: &Face<'_>,
    family: &str,
    bold: bool,
    italic: bool,
) -> ScanResult<(ObjectId, [u16; 224])> {
    let upem = face.units_per_em().max(64) as f32;
    let scale = 1000.0 / upem;
    let mut widths = [500_u16; 224];
    let mut widths_pdf = Vec::with_capacity(224);

    for code in 32_u8..=255_u8 {
        let adv = winansi_byte_to_char(code)
            .and_then(|ch| face.glyph_index(ch))
            .and_then(|gid| face.glyph_hor_advance(gid))
            .map(|w| ((w as f32) * scale).round().clamp(120.0, 1600.0) as u16)
            .unwrap_or(500);
        widths[(code - 32) as usize] = adv;
        widths_pdf.push(Object::Integer(adv as i64));
    }

    let bbox = face.global_bounding_box();
    let ascent = ((face.ascender() as f32) * scale).round() as i64;
    let descent = ((face.descender() as f32) * scale).round().min(-120.0) as i64;
    let cap_h = face
        .capital_height()
        .map(|c| ((c as f32) * scale).round() as i64)
        .unwrap_or((ascent * 7) / 10);
    let raw_angle = face.italic_angle();
    let italic_angle = if raw_angle.abs() > 0.1 { raw_angle } else if italic { -12.0 } else { 0.0 };
    let ps_base: String = family.chars().filter(|c| c.is_ascii_alphanumeric()).take(28).collect();
    let suffix = match (bold || face.is_bold(), italic || face.is_italic()) {
        (true, true) => "-BoldItalic",
        (true, false) => "-Bold",
        (false, true) => "-Italic",
        (false, false) => "-Regular",
    };
    let ps_name = format!("NextScan{}{}", if ps_base.is_empty() { "Custom" } else { &ps_base }, suffix);

    let font_hash = compute_fnv1a_hex(ttf_bytes);
    let font_file_id = find_existing_font_file_stream(doc, &font_hash).unwrap_or_else(|| {
        doc.add_object(Stream::new(
            dictionary! {
                "Length1" => ttf_bytes.len() as i64,
                "NextScanFontHash" => Object::String(font_hash.into_bytes(), StringFormat::Literal),
            },
            ttf_bytes.to_vec(),
        ))
    });
    let mut flags: i64 = 32; // Nonsymbolic (WinAnsi)
    if face.is_monospaced() {
        flags |= 1;
    }
    if italic || face.is_italic() {
        flags |= 64;
    }
    let descriptor_id = doc.add_object(dictionary! {
        "Type" => "FontDescriptor",
        "FontName" => ps_name.as_str(),
        "Flags" => flags,
        "FontBBox" => vec![
            ((bbox.x_min as f32 * scale).round() as i64).into(),
            ((bbox.y_min as f32 * scale).round() as i64).into(),
            ((bbox.x_max as f32 * scale).round() as i64).into(),
            ((bbox.y_max as f32 * scale).round() as i64).into(),
        ],
        "ItalicAngle" => italic_angle,
        "Ascent" => ascent,
        "Descent" => descent,
        "CapHeight" => cap_h,
        "StemV" => if bold || face.is_bold() { 132_i64 } else { 82_i64 },
        "FontFile2" => font_file_id,
    });
    let font_id = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "TrueType",
        "BaseFont" => ps_name.as_str(),
        "FirstChar" => 32_i64,
        "LastChar" => 255_i64,
        "Widths" => widths_pdf,
        "FontDescriptor" => descriptor_id,
        "Encoding" => "WinAnsiEncoding",
    });
    Ok((font_id, widths))
}

fn add_base14_font_with_metrics(
    doc: &mut Document,
    family_class: &str,
    bold: bool,
    italic: bool,
) -> (ObjectId, [u16; 224]) {
    let is_mono = family_class.eq_ignore_ascii_case("mono");
    let is_serif = family_class.eq_ignore_ascii_case("serif");
    let base_name = if is_mono {
        match (bold, italic) {
            (true, true) => "Courier-BoldOblique",
            (true, false) => "Courier-Bold",
            (false, true) => "Courier-Oblique",
            (false, false) => "Courier",
        }
    } else if is_serif {
        match (bold, italic) {
            (true, true) => "Times-BoldItalic",
            (true, false) => "Times-Bold",
            (false, true) => "Times-Italic",
            (false, false) => "Times-Roman",
        }
    } else {
        match (bold, italic) {
            (true, true) => "Helvetica-BoldOblique",
            (true, false) => "Helvetica-Bold",
            (false, true) => "Helvetica-Oblique",
            (false, false) => "Helvetica",
        }
    };
    let font_id = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type1",
        "BaseFont" => base_name,
        "Encoding" => "WinAnsiEncoding",
    });
    let mut widths = [520_u16; 224];
    for code in 32_u8..=255_u8 {
        let w = if is_mono {
            600
        } else {
            match code {
                b' ' => 278,
                b'i' | b'l' | b'I' | b'.' | b',' | b':' | b';' | b'!' | b'|' => 278,
                b'f' | b'j' | b'r' | b't' | b'(' | b')' | b'[' | b']' => 333,
                b'm' | b'w' | b'M' | b'W' => 833,
                b'A'..=b'Z' => if bold { 680 } else { 640 },
                _ => if bold { 556 } else if is_serif { 490 } else { 525 },
            }
        };
        widths[(code - 32) as usize] = w;
    }
    (font_id, widths)
}

/// Calcula el ancho exacto en puntos PDF de una línea codificada en `WinAnsiEncoding`.
pub fn measure_winansi_line_width(
    text: &str,
    font_size_pt: f32,
    char_spacing_pt: f32,
    word_spacing_pt: f32,
    widths: &[u16; 224],
) -> f32 {
    encode_winansi_bytes(text)
        .into_iter()
        .map(|b| {
            let idx = b.saturating_sub(32) as usize;
            let base = (widths.get(idx).copied().unwrap_or(500) as f32 / 1000.0) * font_size_pt;
            base + char_spacing_pt + if b == b' ' { word_spacing_pt } else { 0.0 }
        })
        .sum()
}

/// Divide un párrafo en líneas ajustadas al ancho máximo `max_width_pt` usando los anchos reales
/// `[u16; 224]`, tamaño de fuente y espaciados `Tc`/`Tw`.
pub fn wrap_text_lines_to_width(
    text: &str,
    max_width_pt: f32,
    font_size_pt: f32,
    char_spacing_pt: f32,
    word_spacing_pt: f32,
    widths: &[u16; 224],
) -> Vec<String> {
    let safe_max = max_width_pt.max(font_size_pt * 1.8);
    let measure = |s: &str| measure_winansi_line_width(s, font_size_pt, char_spacing_pt, word_spacing_pt, widths);
    let mut lines = Vec::new();
    for raw_line in text.split('\n') {
        let trimmed = raw_line.trim_end();
        if trimmed.is_empty() {
            lines.push(String::new());
            continue;
        }
        let mut current = String::new();
        for word in trimmed.split_whitespace() {
            if measure(word) > safe_max {
                if !current.is_empty() { lines.push(std::mem::take(&mut current)); }
                let mut piece = String::new();
                for ch in word.chars() {
                    let mut next = piece.clone();
                    next.push(ch);
                    if !piece.is_empty() && measure(&next) > safe_max { lines.push(std::mem::take(&mut piece)); }
                    piece.push(ch);
                }
                current = piece;
                continue;
            }
            let cand = if current.is_empty() { word.to_string() } else { format!("{current} {word}") };
            if current.is_empty() || measure(&cand) <= safe_max { current = cand; } else {
                lines.push(current);
                current = word.to_string();
            }
        }
        if !current.is_empty() { lines.push(current); }
    }
    lines
}

fn compute_fnv1a_hex(bytes: &[u8]) -> String {
    let mut hash: u64 = 0xcbf2_9ce4_8422_2325;
    for &b in bytes {
        hash ^= b as u64;
        hash = hash.wrapping_mul(0x0100_0000_01b3);
    }
    format!("{hash:016x}")
}

fn find_existing_font_file_stream(doc: &Document, expected_hash: &str) -> Option<ObjectId> {
    for (&id, obj) in &doc.objects {
        if let Object::Stream(stream) = obj {
            if let Ok(Object::String(raw, _)) = stream.dict.get(b"NextScanFontHash") {
                if raw.as_slice() == expected_hash.as_bytes() {
                    return Some(id);
                }
            }
        }
    }
    None
}
