//! Motor de filtrado y purga destructiva de operadores de texto PDF (incluyendo Form XObjects).
//!
//! Mantiene estado gráfico completo (`CTM`, pila `q`/`Q`, `Tm`, `Tlm`, `Tf`, `TL`, `Tc`, `Tw`, `Tz`)
//! para eliminar físicamente cualquier texto cuyo origen, punto medio o extremo intersecte una
//! zona de censura irreversible, propagando la purga de forma recursiva a sub-formularios (`/Form`).

use crate::error::{ScanError, ScanResult};
use crate::pdf_font_meta::{obj_num_f32, read_mat, Mat2D};
use crate::pdf_stamp::extract_page_resources_clone;
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

/// Elimina físicamente operadores de texto dentro de `pdf_rects` en la página y en Form XObjects.
/// Cuando `fail_closed == true`, cualquier fallo de decodificación aborta la censura con error explícito.
pub(crate) fn purge_text_ops_in_rects(
    doc: &mut Document,
    page_id: ObjectId,
    pdf_rects: &[(f32, f32, f32, f32)],
    fail_closed: bool,
) -> ScanResult<()> {
    let margin = if fail_closed { 6.0_f32 } else { 3.0_f32 };
    let raw_content = match doc.get_page_content(page_id) {
        Ok(bytes) => bytes,
        Err(_) if fail_closed => {
            return Err(ScanError::PdfCorrupto(
                "No se pudo decodificar el flujo de texto de la página para garantizar la censura irreversible.".to_string(),
            ));
        }
        Err(_) => return Ok(()),
    };
    let parsed = match Content::decode(&raw_content) {
        Ok(c) => c,
        Err(_) if fail_closed => {
            return Err(ScanError::PdfCorrupto(
                "El flujo interno de la página usa operadores no verificables; la censura se canceló por seguridad.".to_string(),
            ));
        }
        Err(_) => return Ok(()),
    };

    let form_map = collect_page_form_xobjects(doc, page_id);
    let (filtered_ops, touched_forms) =
        filter_ops_with_forms(parsed.operations, Mat2D::ID, pdf_rects, margin, &form_map);

    let reencoded = (Content { operations: filtered_ops }).encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo reescribir el flujo censurado: {e}"))
    })?;
    let new_stream_id = doc.add_object(Stream::new(dictionary! {}, reencoded));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Contents", Object::Reference(new_stream_id));
    }

    // Purga también texto dentro de Form XObjects invocados en la página (hasta profundidad 3)
    for (form_id, form_ctm) in touched_forms {
        purge_form_xobject_recursive(doc, form_id, form_ctm, pdf_rects, margin, fail_closed, 0)?;
    }
    Ok(())
}

fn purge_form_xobject_recursive(
    doc: &mut Document,
    form_id: ObjectId,
    parent_ctm: Mat2D,
    pdf_rects: &[(f32, f32, f32, f32)],
    margin: f32,
    fail_closed: bool,
    depth: u8,
) -> ScanResult<()> {
    if depth >= 3 {
        return Ok(());
    }
    let (raw_bytes, form_matrix, sub_forms) = {
        let Ok(Object::Stream(stream)) = doc.get_object(form_id) else {
            return Ok(());
        };
        let bytes = match stream.decompressed_content() {
            Ok(b) => b,
            Err(_) if !stream.dict.has(b"Filter") => stream.content.clone(),
            Err(_) if fail_closed => {
                return Err(ScanError::PdfCorrupto(
                    "No se pudo descomprimir un sub-formulario PDF durante la censura irreversible.".to_string(),
                ));
            }
            Err(_) => return Ok(()),
        };
        let mat = stream
            .dict
            .get(b"Matrix")
            .ok()
            .and_then(|o| o.as_array().ok())
            .filter(|a| a.len() >= 6)
            .map(|a| read_mat(a))
            .unwrap_or(Mat2D::ID);
        let subs = collect_dict_form_xobjects(doc, &stream.dict);
        (bytes, mat, subs)
    };
    let parsed = match Content::decode(&raw_bytes) {
        Ok(c) => c,
        Err(_) if fail_closed => {
            return Err(ScanError::PdfCorrupto(
                "No se pudo analizar un sub-formulario PDF durante la censura irreversible.".to_string(),
            ));
        }
        Err(_) => return Ok(()),
    };
    let eff_ctm = form_matrix.mul(parent_ctm);
    let (filtered_ops, nested) = filter_ops_with_forms(parsed.operations, eff_ctm, pdf_rects, margin, &sub_forms);
    if let Ok(reencoded) = (Content { operations: filtered_ops }).encode() {
        if let Ok(Object::Stream(stream)) = doc.get_object_mut(form_id) {
            stream.set_plain_content(reencoded);
        }
    }
    for (child_id, child_ctm) in nested {
        purge_form_xobject_recursive(doc, child_id, child_ctm, pdf_rects, margin, fail_closed, depth + 1)?;
    }
    Ok(())
}

fn filter_ops_with_forms(
    ops: Vec<Operation>,
    initial_ctm: Mat2D,
    pdf_rects: &[(f32, f32, f32, f32)],
    margin: f32,
    form_map: &[(Vec<u8>, ObjectId)],
) -> (Vec<Operation>, Vec<(ObjectId, Mat2D)>) {
    let mut out = Vec::with_capacity(ops.len());
    let mut touched_forms = Vec::new();
    let mut ctm = initial_ctm;
    let mut ctm_stack: Vec<Mat2D> = Vec::new();
    let mut tm = Mat2D::ID;
    let mut tlm = Mat2D::ID;
    let mut leading = 12.0_f32;
    let mut font_size = 11.0_f32;
    let mut char_space = 0.0_f32;
    let mut word_space = 0.0_f32;
    let mut h_scale = 1.0_f32;

    for op in ops {
        match op.operator.as_str() {
            "q" => { ctm_stack.push(ctm); out.push(op); }
            "Q" => { if let Some(prev) = ctm_stack.pop() { ctm = prev; } out.push(op); }
            "cm" if op.operands.len() >= 6 => { ctm = read_mat(&op.operands).mul(ctm); out.push(op); }
            "BT" => { tm = Mat2D::ID; tlm = Mat2D::ID; out.push(op); }
            "Tf" if op.operands.len() >= 2 => {
                let sz = obj_num_f32(&op.operands[1]).abs();
                if sz > 0.1 { font_size = sz; }
                out.push(op);
            }
            "TL" if !op.operands.is_empty() => { leading = obj_num_f32(&op.operands[0]); out.push(op); }
            "Tc" if !op.operands.is_empty() => { char_space = obj_num_f32(&op.operands[0]); out.push(op); }
            "Tw" if !op.operands.is_empty() => { word_space = obj_num_f32(&op.operands[0]); out.push(op); }
            "Tz" if !op.operands.is_empty() => {
                let pct = obj_num_f32(&op.operands[0]);
                if pct > 1.0 { h_scale = pct / 100.0; }
                out.push(op);
            }
            "Tm" if op.operands.len() >= 6 => { tm = read_mat(&op.operands); tlm = tm; out.push(op); }
            "Td" if op.operands.len() >= 2 => {
                tlm = Mat2D::tr(obj_num_f32(&op.operands[0]), obj_num_f32(&op.operands[1])).mul(tlm);
                tm = tlm;
                out.push(op);
            }
            "TD" if op.operands.len() >= 2 => {
                let dy = obj_num_f32(&op.operands[1]);
                leading = -dy;
                tlm = Mat2D::tr(obj_num_f32(&op.operands[0]), dy).mul(tlm);
                tm = tlm;
                out.push(op);
            }
            "T*" => { tlm = Mat2D::tr(0.0, -leading).mul(tlm); tm = tlm; out.push(op); }
            "Do" if !op.operands.is_empty() => {
                if let Ok(name) = op.operands[0].as_name() {
                    if let Some((_, fid)) = form_map.iter().find(|(n, _)| n.as_slice() == name) {
                        touched_forms.push((*fid, ctm));
                    }
                }
                out.push(op);
            }
            "Tj" | "TJ" | "'" | "\"" => {
                if op.operator == "'" || op.operator == "\"" {
                    tlm = Mat2D::tr(0.0, -leading).mul(tlm);
                    tm = tlm;
                }
                let start_w = tm.mul(ctm);
                let adv = estimate_text_op_advance(&op.operands, font_size, char_space, word_space, h_scale);
                let mid_w = Mat2D::tr(adv * 0.5, 0.0).mul(tm).mul(ctm);
                tm = Mat2D::tr(adv, 0.0).mul(tm);
                let end_w = tm.mul(ctm);
                let pts = [(start_w.0[4], start_w.0[5]), (mid_w.0[4], mid_w.0[5]), (end_w.0[4], end_w.0[5])];
                let hit = pdf_rects.iter().any(|&(rx0, ry0, rx1, ry1)| {
                    pts.iter().any(|&(px, py)| {
                        px >= rx0 - margin && px <= rx1 + margin && py >= ry0 - margin && py <= ry1 + margin
                    })
                });
                if !hit { out.push(op); }
            }
            _ => out.push(op),
        }
    }
    (out, touched_forms)
}

fn estimate_text_op_advance(operands: &[Object], fs: f32, cs: f32, ws: f32, hs: f32) -> f32 {
    let mut adv = 0.0_f32;
    for operand in operands {
        match operand {
            Object::String(bytes, _) => {
                for &b in bytes {
                    adv += (0.52 * fs + if b == b' ' { cs + ws } else { cs }) * hs;
                }
            }
            Object::Array(items) => {
                for item in items {
                    match item {
                        Object::String(bytes, _) => {
                            for &b in bytes {
                                adv += (0.52 * fs + if b == b' ' { cs + ws } else { cs }) * hs;
                            }
                        }
                        Object::Integer(k) => adv -= (*k as f32 / 1000.0) * fs * hs,
                        Object::Real(k) => adv -= (*k / 1000.0) * fs * hs,
                        _ => {}
                    }
                }
            }
            _ => {}
        }
    }
    adv
}

fn collect_page_form_xobjects(doc: &Document, page_id: ObjectId) -> Vec<(Vec<u8>, ObjectId)> {
    let res = extract_page_resources_clone(doc, page_id);
    collect_xobjects_from_resources(doc, &res)
}

fn collect_dict_form_xobjects(doc: &Document, stream_dict: &lopdf::Dictionary) -> Vec<(Vec<u8>, ObjectId)> {
    let res = match stream_dict.get(b"Resources") {
        Ok(Object::Dictionary(d)) => d.clone(),
        Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
        _ => return Vec::new(),
    };
    collect_xobjects_from_resources(doc, &res)
}

fn collect_xobjects_from_resources(doc: &Document, res: &lopdf::Dictionary) -> Vec<(Vec<u8>, ObjectId)> {
    let xobjs = match res.get(b"XObject") {
        Ok(Object::Dictionary(d)) => d,
        Ok(Object::Reference(r)) => match doc.get_dictionary(*r) {
            Ok(d) => d,
            Err(_) => return Vec::new(),
        },
        _ => return Vec::new(),
    };
    let mut forms = Vec::new();
    for (name, val) in xobjs.iter() {
        if let Ok(id) = val.as_reference() {
            if let Ok(Object::Stream(s)) = doc.get_object(id) {
                let is_form = s.dict.get(b"Subtype").ok().and_then(|o| o.as_name().ok()) == Some(b"Form");
                if is_form {
                    forms.push((name.clone(), id));
                }
            }
        }
    }
    forms
}
