//! Extracción posicional `(X, Y)` de texto digital embebido en PDFs (`lopdf`) sin partir palabras
//! en bloques `BT..ET` ni duplicar espacios de justificación, y creación de página A4 en blanco.

use crate::error::{ScanError, ScanResult};
use crate::pdf_builder::{A4_HEIGHT_PT, A4_WIDTH_PT};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Encoding, Object, ObjectId, Stream};
use std::collections::BTreeMap;

#[derive(Clone, Copy)]
struct Matrix2D([f32; 6]);

impl Matrix2D {
    const IDENTITY: Self = Self([1.0, 0.0, 0.0, 1.0, 0.0, 0.0]);

    fn multiply(self, rhs: Self) -> Self {
        let [a1, b1, c1, d1, e1, f1] = self.0;
        let [a2, b2, c2, d2, e2, f2] = rhs.0;
        Self([
            a1 * a2 + b1 * c2,
            a1 * b2 + b1 * d2,
            c1 * a2 + d1 * c2,
            c1 * b2 + d1 * d2,
            e1 * a2 + f1 * c2 + e2,
            e1 * b2 + f1 * d2 + f2,
        ])
    }

    fn translate(tx: f32, ty: f32) -> Self {
        Self([1.0, 0.0, 0.0, 1.0, tx, ty])
    }
}

struct TextSpan {
    x: f32,
    y: f32,
    end_x: f32,
    font_size: f32,
    text: String,
}

struct PdfTextState<'a, 'b> {
    ctm: Matrix2D,
    ctm_stack: Vec<Matrix2D>,
    tm: Matrix2D,
    tlm: Matrix2D,
    leading: f32,
    font_size: f32,
    char_space: f32,
    word_space: f32,
    horiz_scale: f32,
    encoding: Option<&'a Encoding<'b>>,
    spans: Vec<TextSpan>,
}

impl<'a, 'b> PdfTextState<'a, 'b> {
    fn new() -> Self {
        Self {
            ctm: Matrix2D::IDENTITY,
            ctm_stack: Vec::new(),
            tm: Matrix2D::IDENTITY,
            tlm: Matrix2D::IDENTITY,
            leading: 12.0,
            font_size: 11.0,
            char_space: 0.0,
            word_space: 0.0,
            horiz_scale: 1.0,
            encoding: None,
            spans: Vec::new(),
        }
    }

    fn apply_op(&mut self, op: &Operation, encodings: &'a BTreeMap<Vec<u8>, Encoding<'b>>) {
        match op.operator.as_str() {
            "q" => self.ctm_stack.push(self.ctm),
            "Q" => {
                if let Some(prev) = self.ctm_stack.pop() {
                    self.ctm = prev;
                }
            }
            "cm" if op.operands.len() >= 6 => {
                self.ctm = read_matrix(&op.operands).multiply(self.ctm);
            }
            "BT" => {
                self.tm = Matrix2D::IDENTITY;
                self.tlm = Matrix2D::IDENTITY;
            }
            "Tf" if op.operands.len() >= 2 => {
                if let Ok(name) = op.operands[0].as_name() {
                    self.encoding = encodings.get(name);
                }
                let sz = obj_f32(&op.operands[1]).abs();
                if sz > 0.1 {
                    self.font_size = sz;
                }
            }
            "TL" if !op.operands.is_empty() => self.leading = obj_f32(&op.operands[0]),
            "Tc" if !op.operands.is_empty() => self.char_space = obj_f32(&op.operands[0]),
            "Tw" if !op.operands.is_empty() => self.word_space = obj_f32(&op.operands[0]),
            "Tz" if !op.operands.is_empty() => {
                let pct = obj_f32(&op.operands[0]);
                if pct > 1.0 {
                    self.horiz_scale = pct / 100.0;
                }
            }
            "Tm" if op.operands.len() >= 6 => {
                let m = read_matrix(&op.operands);
                self.tm = m;
                self.tlm = m;
            }
            "Td" if op.operands.len() >= 2 => {
                self.tlm = Matrix2D::translate(obj_f32(&op.operands[0]), obj_f32(&op.operands[1])).multiply(self.tlm);
                self.tm = self.tlm;
            }
            "TD" if op.operands.len() >= 2 => {
                let ty = obj_f32(&op.operands[1]);
                self.leading = -ty;
                self.tlm = Matrix2D::translate(obj_f32(&op.operands[0]), ty).multiply(self.tlm);
                self.tm = self.tlm;
            }
            "T*" => self.next_line(),
            "'" if !op.operands.is_empty() => {
                self.next_line();
                self.emit_operands(&op.operands);
            }
            "\"" if op.operands.len() >= 3 => {
                self.word_space = obj_f32(&op.operands[0]);
                self.char_space = obj_f32(&op.operands[1]);
                self.next_line();
                self.emit_operands(&op.operands[2..]);
            }
            "Tj" | "TJ" => self.emit_operands(&op.operands),
            _ => {}
        }
    }

    fn next_line(&mut self) {
        self.tlm = Matrix2D::translate(0.0, -self.leading).multiply(self.tlm);
        self.tm = self.tlm;
    }

    fn emit_operands(&mut self, operands: &[Object]) {
        for operand in operands {
            match operand {
                Object::String(bytes, _) => self.push_segment(&decode_pdf_bytes(self.encoding, bytes)),
                Object::Array(items) => {
                    for item in items {
                        match item {
                            Object::String(bytes, _) => self.push_segment(&decode_pdf_bytes(self.encoding, bytes)),
                            Object::Integer(k) => self.advance_kern(*k as f32),
                            Object::Real(k) => self.advance_kern(*k),
                            _ => {}
                        }
                    }
                }
                _ => {}
            }
        }
    }

    fn advance_kern(&mut self, thousandths: f32) {
        let advance = -(thousandths / 1000.0) * self.font_size * self.horiz_scale;
        self.tm = Matrix2D::translate(advance, 0.0).multiply(self.tm);
    }

    fn push_segment(&mut self, decoded: &str) {
        if decoded.is_empty() {
            return;
        }
        let world_start = self.tm.multiply(self.ctm);
        let x0 = world_start.0[4];
        let y0 = world_start.0[5];
        let scale_y = world_start.0[3].hypot(world_start.0[2]).max(0.5);
        let eff_font = (self.font_size * scale_y).clamp(6.0, 72.0);

        let mut local_advance = 0.0_f32;
        for ch in decoded.chars() {
            let glyph_em = if ch == ' ' { 0.28 } else if ch.is_uppercase() { 0.58 } else { 0.48 };
            let extra = if ch == ' ' { self.char_space + self.word_space } else { self.char_space };
            local_advance += (glyph_em * self.font_size + extra) * self.horiz_scale;
        }
        self.tm = Matrix2D::translate(local_advance, 0.0).multiply(self.tm);
        let x1 = self.tm.multiply(self.ctm).0[4].max(x0);

        if !decoded.chars().all(char::is_control) {
            self.spans.push(TextSpan {
                x: x0,
                y: y0,
                end_x: x1,
                font_size: eff_font,
                text: decoded.replace('\u{00A0}', " "),
            });
        }
    }
}

/// Extrae el texto embebido de una página (`1-indexada`) reconstruyendo renglones reales por `(X, Y)`.
/// Devuelve cadena vacía si la página es puramente escaneada (solo imagen), permitiendo respaldo OCR.
pub fn extract_pdf_page_text(pdf_bytes: &[u8], page_1based: u32) -> ScanResult<String> {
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
    if let Some(reconstructed) = extract_positional_page_text(&doc, page_id) {
        if !reconstructed.is_empty() {
            return Ok(reconstructed);
        }
    }
    let fallback = doc.extract_text(&[page_1based]).unwrap_or_default();
    Ok(collapse_whitespace_lines(&fallback))
}

fn extract_positional_page_text(doc: &Document, page_id: ObjectId) -> Option<String> {
    let fonts = doc.get_page_fonts(page_id).ok()?;
    let mut encodings = BTreeMap::new();
    for (name, font) in fonts {
        if let Ok(enc) = font.get_font_encoding(doc) {
            encodings.insert(name, enc);
        }
    }
    let content_bytes = doc.get_page_content(page_id).ok()?;
    let content = Content::decode(&content_bytes).ok()?;
    let mut state = PdfTextState::new();
    for op in &content.operations {
        state.apply_op(op, &encodings);
    }
    if state.spans.is_empty() {
        return None;
    }
    Some(assemble_spans_into_lines(state.spans))
}

fn assemble_spans_into_lines(mut spans: Vec<TextSpan>) -> String {
    spans.retain(|s| !s.text.is_empty() && s.x.is_finite() && s.y.is_finite());
    if spans.is_empty() {
        return String::new();
    }
    spans.sort_by(|a, b| b.y.total_cmp(&a.y).then_with(|| a.x.total_cmp(&b.x)));

    let mut lines: Vec<(f32, f32, Vec<TextSpan>)> = Vec::new();
    for span in spans {
        if let Some(found) = lines.iter_mut().find(|(ly, lfs, _)| (span.y - *ly).abs() <= (*lfs).max(span.font_size) * 0.46) {
            let n = found.2.len() as f32;
            found.0 = (found.0 * n + span.y) / (n + 1.0);
            found.1 = found.1.max(span.font_size);
            found.2.push(span);
        } else {
            lines.push((span.y, span.font_size, vec![span]));
        }
    }
    lines.sort_by(|a, b| b.0.total_cmp(&a.0));

    let mut output = String::new();
    let mut prev_y: Option<(f32, f32)> = None;

    for (line_y, line_fs, mut line_spans) in lines {
        line_spans.sort_by(|a, b| a.x.total_cmp(&b.x));
        let mut row = String::new();
        let mut prev_end_x: Option<f32> = None;

        for sp in line_spans {
            if let Some(px) = prev_end_x {
                let needs_space = (sp.x - px) > sp.font_size * 0.16
                    && !row.ends_with(' ')
                    && !sp.text.starts_with(' ')
                    && !starts_with_closing_punct(&sp.text)
                    && !ends_with_opening_punct(&row);
                if needs_space {
                    row.push(' ');
                }
            }
            row.push_str(&sp.text);
            prev_end_x = Some(prev_end_x.map_or(sp.end_x, |old| old.max(sp.end_x)));
        }

        let clean_row = normalize_single_line(&row);
        if clean_row.is_empty() {
            continue;
        }
        if let Some((py, pfs)) = prev_y {
            output.push_str(if (py - line_y) > pfs.max(line_fs) * 1.95 { "\n\n" } else { "\n" });
        }
        output.push_str(&clean_row);
        prev_y = Some((line_y, line_fs));
    }
    output
}

fn read_matrix(ops: &[Object]) -> Matrix2D {
    Matrix2D([obj_f32(&ops[0]), obj_f32(&ops[1]), obj_f32(&ops[2]), obj_f32(&ops[3]), obj_f32(&ops[4]), obj_f32(&ops[5])])
}

fn starts_with_closing_punct(s: &str) -> bool {
    matches!(s.chars().next(), Some(',' | '.' | ';' | ':' | ')' | ']' | '?' | '!' | '”'))
}

fn ends_with_opening_punct(s: &str) -> bool {
    matches!(s.chars().last(), Some('(' | '[' | '¿' | '¡' | '“'))
}

fn normalize_single_line(s: &str) -> String {
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn collapse_whitespace_lines(raw: &str) -> String {
    raw.lines().map(normalize_single_line).filter(|l| !l.is_empty()).collect::<Vec<_>>().join("\n")
}

fn decode_pdf_bytes(encoding: Option<&Encoding>, bytes: &[u8]) -> String {
    encoding.and_then(|enc| Document::decode_text(enc, bytes).ok()).unwrap_or_else(|| bytes.iter().map(|&b| b as char).collect())
}

fn obj_f32(obj: &Object) -> f32 {
    match obj {
        Object::Real(v) => *v,
        Object::Integer(v) => *v as f32,
        _ => 0.0,
    }
}

/// Genera un documento PDF válido de 1 página A4 en blanco (ideal para anexar hoja de notas o firmas).
pub fn build_blank_a4_pdf() -> ScanResult<Vec<u8>> {
    build_blank_pdf_with_size(A4_WIDTH_PT, A4_HEIGHT_PT, 1)
}

/// Genera un documento PDF vectorial en blanco de `page_count` páginas (`1..=50`) con tamaño configurable.
pub fn build_blank_pdf_with_size(width_pt: f32, height_pt: f32, page_count: u32) -> ScanResult<Vec<u8>> {
    if !width_pt.is_finite() || !height_pt.is_finite() || width_pt < 144.0 || height_pt < 144.0 {
        return Err(ScanError::EsquinasInvalidas(
            "Las dimensiones de la página deben ser válidas (mínimo 144 pt).".to_string(),
        ));
    }
    let count = page_count.clamp(1, 50);
    let safe_w = width_pt.clamp(144.0, 2400.0);
    let safe_h = height_pt.clamp(144.0, 2400.0);
    let mut doc = Document::with_version("1.4");
    let pages_id = doc.new_object_id();
    let mut kids: Vec<Object> = Vec::with_capacity(count as usize);
    for _ in 0..count {
        let content_id = doc.add_object(Stream::new(dictionary! {}, Vec::new()));
        let page_id = doc.add_object(dictionary! {
            "Type" => "Page",
            "Parent" => pages_id,
            "MediaBox" => vec![0.into(), 0.into(), safe_w.into(), safe_h.into()],
            "Contents" => content_id,
            "Resources" => dictionary! {},
        });
        kids.push(page_id.into());
    }
    doc.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! {
            "Type" => "Pages",
            "Kids" => kids,
            "Count" => count as i64,
        }),
    );
    let catalog_id = doc.add_object(dictionary! { "Type" => "Catalog", "Pages" => pages_id });
    doc.trailer.set("Root", catalog_id);
    doc.compress();
    save_pdf_bytes(&mut doc)
}
