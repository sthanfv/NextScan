//! Funciones estructurales PDF v2.0.0 en Rust (`lopdf`):
//! - Incrustación de capa de texto OCR invisible (`3 Tr`) para generar PDFs buscables sin alterar píxeles.
//! - Censura irreversible (redacción destructiva) que purga operadores de texto subyacentes y cubre en negro opaco.
//! - Saneamiento en Modo Lectura Segura que neutraliza contenido activo (`/JS`, `/AA`, `/XFA`, `/RichMedia`).

use crate::error::{ScanError, ScanResult};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_stamp::{
    append_content_stream, extract_page_resources_clone, resolve_page_media_box,
};
use crate::pdf_truetype::{encode_winansi_bytes, pdf_winansi_literal};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

/// Palabra OCR con su caja normalizada `[0..1]` desde la esquina superior izquierda de la página.
#[derive(Debug, Clone, PartialEq)]
pub struct OcrWordBox {
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub text: String,
}

/// Rectángulo normalizado `[0..1]` para censura irreversible sobre una página PDF.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct RedactionRectSpec {
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
}

/// Inserta una capa invisible de texto OCR (`3 Tr`) sobre la página indicada para volver el PDF
/// buscable y seleccionable en cualquier visor sin modificar la imagen escaneada original.
pub fn embed_invisible_ocr_layer_on_pdf(
    pdf_bytes: &[u8],
    page_1based: u32,
    words: &[OcrWordBox],
) -> ScanResult<Vec<u8>> {
    if words.is_empty() {
        return Ok(pdf_bytes.to_vec());
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, page_1based)?;
    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let font_id = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type1",
        "BaseFont" => "Helvetica",
        "Encoding" => "WinAnsiEncoding",
    });
    let font_res = format!("FNextScanOcr{}", font_id.0);
    attach_font_resource(&mut doc, page_id, &font_res, font_id)?;

    let mut ops = Vec::with_capacity(words.len() * 6 + 4);
    ops.push(Operation::new("q", vec![]));
    ops.push(Operation::new("BT", vec![]));
    ops.push(Operation::new("Tr", vec![3_i64.into()]));

    for word in words {
        let clean: String = word
            .text
            .chars()
            .filter(|c| !c.is_control())
            .take(128)
            .collect();
        let trimmed = clean.trim();
        if trimmed.is_empty() {
            continue;
        }
        if !word.x_norm.is_finite()
            || !word.y_norm.is_finite()
            || !word.width_norm.is_finite()
            || !word.height_norm.is_finite()
        {
            continue;
        }
        let target_w = (page_w * word.width_norm.clamp(0.004, 1.0)).max(2.0);
        let target_h = (page_h * word.height_norm.clamp(0.004, 0.5)).max(4.0);
        let font_pt = (target_h * 0.85).clamp(4.0, 96.0);
        let winansi_len = encode_winansi_bytes(trimmed).len().max(1) as f32;
        let est_w = (winansi_len * 0.52 * font_pt).max(1.0);
        let h_scale = ((target_w / est_w) * 100.0).clamp(25.0, 350.0);

        let x = (mb_x0 + page_w * word.x_norm.clamp(0.0, 0.99)).clamp(mb_x0, mb_x1 - 2.0);
        let y_top = mb_y1 - page_h * word.y_norm.clamp(0.0, 0.99);
        let baseline_y = (y_top - target_h * 0.82).clamp(mb_y0 + 1.0, mb_y1 - 1.0);

        ops.push(Operation::new(
            "Tf",
            vec![Object::Name(font_res.clone().into_bytes()), font_pt.into()],
        ));
        ops.push(Operation::new("Tz", vec![h_scale.into()]));
        ops.push(Operation::new(
            "Tm",
            vec![1.into(), 0.into(), 0.into(), 1.into(), x.into(), baseline_y.into()],
        ));
        ops.push(Operation::new("Tj", vec![pdf_winansi_literal(trimmed)]));
    }

    ops.push(Operation::new("Tr", vec![0_i64.into()]));
    ops.push(Operation::new("ET", vec![]));
    ops.push(Operation::new("Q", vec![]));

    let encoded = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la capa de texto OCR: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, stream_id)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Aplica censura irreversible sobre las zonas indicadas: elimina físicamente los operadores
/// de texto (`Tj`/`TJ`/`'`/`"`) ubicados dentro de cada zona redactada y pinta un bloque negro opaco.
pub fn redact_regions_destructively_on_pdf(
    pdf_bytes: &[u8],
    page_1based: u32,
    rects: &[RedactionRectSpec],
) -> ScanResult<Vec<u8>> {
    if rects.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Selecciona al menos una zona para aplicar censura irreversible.".to_string(),
        ));
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_page_id(&doc, page_1based)?;
    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let pdf_rects: Vec<(f32, f32, f32, f32)> = rects
        .iter()
        .filter(|r| {
            r.x_norm.is_finite()
                && r.y_norm.is_finite()
                && r.width_norm.is_finite()
                && r.height_norm.is_finite()
                && r.width_norm >= 0.005
                && r.height_norm >= 0.005
        })
        .map(|r| {
            let x0 = mb_x0 + page_w * r.x_norm.clamp(0.0, 0.99);
            let w = page_w * r.width_norm.clamp(0.005, 1.0);
            let top = mb_y1 - page_h * r.y_norm.clamp(0.0, 0.99);
            let h = page_h * r.height_norm.clamp(0.005, 1.0);
            let y0 = (top - h).max(mb_y0);
            (x0, y0, (x0 + w).min(mb_x1), top.min(mb_y1))
        })
        .collect();
    if pdf_rects.is_empty() {
        return Err(ScanError::EsquinasInvalidas(
            "Las zonas de censura están fuera de los márgenes válidos.".to_string(),
        ));
    }

    purge_text_ops_in_rects(&mut doc, page_id, &pdf_rects, true);
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Elimina físicamente del flujo de contenido PDF los operadores de texto (`Tj`/`TJ`/`'`/`"`)
/// cuyas coordenadas caen dentro de `pdf_rects`, evitando que texto borrado o movido reaparezca
/// oculto bajo capas blancas o se mezcle al re-editar la hoja.
pub(crate) fn purge_text_ops_in_rects(
    doc: &mut Document,
    page_id: ObjectId,
    pdf_rects: &[(f32, f32, f32, f32)],
    append_black_box: bool,
) {
    let margin = if append_black_box { 6.0_f32 } else { 3.0_f32 };
    if let Ok(raw_content) = doc.get_page_content(page_id) {
        if let Ok(parsed) = Content::decode(&raw_content) {
            let mut filtered_ops = Vec::with_capacity(parsed.operations.len() + pdf_rects.len() * 5);
            let mut tx = 0.0_f32;
            let mut ty = 0.0_f32;
            let mut leading = 12.0_f32;
            let mut ctm: [f32; 6] = [1.0, 0.0, 0.0, 1.0, 0.0, 0.0];
            let mut ctm_stack: Vec<[f32; 6]> = Vec::new();

            for op in parsed.operations {
                match op.operator.as_str() {
                    "q" => {
                        ctm_stack.push(ctm);
                        filtered_ops.push(op);
                    }
                    "Q" => {
                        if let Some(prev) = ctm_stack.pop() {
                            ctm = prev;
                        }
                        filtered_ops.push(op);
                    }
                    "cm" => {
                        if op.operands.len() >= 6 {
                            let m = [
                                obj_to_f32(&op.operands[0]).unwrap_or(1.0),
                                obj_to_f32(&op.operands[1]).unwrap_or(0.0),
                                obj_to_f32(&op.operands[2]).unwrap_or(0.0),
                                obj_to_f32(&op.operands[3]).unwrap_or(1.0),
                                obj_to_f32(&op.operands[4]).unwrap_or(0.0),
                                obj_to_f32(&op.operands[5]).unwrap_or(0.0),
                            ];
                            ctm = multiply_ctm(m, ctm);
                        }
                        filtered_ops.push(op);
                    }
                    "BT" => {
                        tx = 0.0;
                        ty = 0.0;
                        filtered_ops.push(op);
                    }
                    "TL" => {
                        if let Some(v) = op.operands.first().and_then(obj_to_f32) {
                            leading = v;
                        }
                        filtered_ops.push(op);
                    }
                    "Tm" => {
                        if op.operands.len() >= 6 {
                            tx = obj_to_f32(&op.operands[4]).unwrap_or(tx);
                            ty = obj_to_f32(&op.operands[5]).unwrap_or(ty);
                        }
                        filtered_ops.push(op);
                    }
                    "Td" | "TD" => {
                        if op.operands.len() >= 2 {
                            tx += obj_to_f32(&op.operands[0]).unwrap_or(0.0);
                            let dy = obj_to_f32(&op.operands[1]).unwrap_or(0.0);
                            ty += dy;
                            if op.operator == "TD" {
                                leading = -dy;
                            }
                        }
                        filtered_ops.push(op);
                    }
                    "T*" => {
                        ty -= leading;
                        filtered_ops.push(op);
                    }
                    "Tj" | "TJ" | "'" | "\"" => {
                        if op.operator == "'" || op.operator == "\"" {
                            ty -= leading;
                        }
                        let wx = ctm[0] * tx + ctm[2] * ty + ctm[4];
                        let wy = ctm[1] * tx + ctm[3] * ty + ctm[5];
                        let inside = pdf_rects.iter().any(|&(rx0, ry0, rx1, ry1)| {
                            wx >= (rx0 - margin)
                                && wx <= (rx1 + margin)
                                && wy >= (ry0 - margin)
                                && wy <= (ry1 + margin)
                        });
                        if !inside {
                            filtered_ops.push(op);
                        }
                    }
                    _ => filtered_ops.push(op),
                }
            }

            if append_black_box {
                append_black_redaction_ops(&mut filtered_ops, pdf_rects);
            }
            if let Ok(reencoded) = (Content { operations: filtered_ops }).encode() {
                let new_stream_id = doc.add_object(Stream::new(dictionary! {}, reencoded));
                if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
                    page_dict.set("Contents", Object::Reference(new_stream_id));
                }
            }
        }
    }
}

/// Neutraliza acciones activas (`/JS`, `/JavaScript`, `/AA`, `/OpenAction`, `/XFA`, `/RichMedia`,
/// `/Launch`, `/SubmitForm`) para permitir la apertura en Modo Lectura Segura sin perder páginas.
pub fn sanitize_active_pdf_content(pdf_bytes: &[u8]) -> ScanResult<Vec<u8>> {
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let active_keys: [&[u8]; 9] = [
        b"JavaScript",
        b"JS",
        b"AA",
        b"OpenAction",
        b"XFA",
        b"RichMedia",
        b"Launch",
        b"SubmitForm",
        b"ImportData",
    ];

    let ids: Vec<ObjectId> = doc.objects.keys().copied().collect();
    for id in ids {
        if let Ok(Object::Dictionary(dict)) = doc.get_object_mut(id) {
            for key in active_keys {
                dict.remove(key);
            }
            // Elimina diccionario de acción (/A) si es JavaScript, Launch o SubmitForm
            let drop_action = match dict.get(b"A") {
                Ok(Object::Dictionary(a_dict)) => is_dangerous_action_dict(a_dict),
                _ => false,
            };
            if drop_action {
                dict.remove(b"A");
            }
        }
    }

    doc.prune_objects();
    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn is_dangerous_action_dict(dict: &lopdf::Dictionary) -> bool {
    match dict.get(b"S") {
        Ok(Object::Name(n)) => matches!(
            n.as_slice(),
            b"JavaScript" | b"Launch" | b"SubmitForm" | b"ImportData" | b"URI"
        ),
        _ => dict.has(b"JS"),
    }
}

fn append_black_redaction_ops(ops: &mut Vec<Operation>, rects: &[(f32, f32, f32, f32)]) {
    ops.push(Operation::new("q", vec![]));
    ops.push(Operation::new("rg", vec![0.0_f32.into(), 0.0_f32.into(), 0.0_f32.into()]));
    for &(x0, y0, x1, y1) in rects {
        let w = (x1 - x0).max(2.0);
        let h = (y1 - y0).max(2.0);
        ops.push(Operation::new("re", vec![x0.into(), y0.into(), w.into(), h.into()]));
        ops.push(Operation::new("f", vec![]));
    }
    ops.push(Operation::new("Q", vec![]));
}

fn obj_to_f32(obj: &Object) -> Option<f32> {
    match obj {
        Object::Real(v) => Some(*v),
        Object::Integer(v) => Some(*v as f32),
        _ => None,
    }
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

fn attach_font_resource(
    doc: &mut Document,
    page_id: ObjectId,
    font_name: &str,
    font_id: ObjectId,
) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);
    let mut fonts = match res_dict.get(b"Font") {
        Ok(Object::Dictionary(d)) => d.clone(),
        Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
        _ => lopdf::Dictionary::new(),
    };
    fonts.set(font_name, Object::Reference(font_id));
    res_dict.set("Font", Object::Dictionary(fonts));
    let new_res_id = doc.add_object(Object::Dictionary(res_dict));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Resources", Object::Reference(new_res_id));
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))
    }
}

/// Compone la transformación `m` sobre la matriz CTM acumulada `cur` (orden estándar PDF `m * cur`).
fn multiply_ctm(m: [f32; 6], cur: [f32; 6]) -> [f32; 6] {
    [
        m[0] * cur[0] + m[1] * cur[2],
        m[0] * cur[1] + m[1] * cur[3],
        m[2] * cur[0] + m[3] * cur[2],
        m[2] * cur[1] + m[3] * cur[3],
        m[4] * cur[0] + m[5] * cur[2] + cur[4],
        m[4] * cur[1] + m[5] * cur[3] + cur[5],
    ]
}
