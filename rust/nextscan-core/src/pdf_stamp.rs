//! Estampado vectorial de firma manuscrita PNG (con transparencia real `SMask`) y sello de fecha
//! sobre una página de un documento PDF existente sin rasterizar el contenido original.

use crate::error::{ScanError, ScanResult};
use crate::pdf_builder::{A4_HEIGHT_PT, A4_WIDTH_PT};
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use image::ImageReader;
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};
use std::io::Cursor;

/// Tope máximo de peso para una firma PNG local (4 MB).
pub const MAX_SIGNATURE_PNG_BYTES: usize = 4 * 1024 * 1024;
/// Tope máximo de lado de la imagen de firma para evitar picos de RAM.
const MAX_SIGNATURE_SIDE: u32 = 2048;

/// Parámetros de colocación normalizados (`[0.0..1.0]` desde arriba-izquierda) para estampar una firma.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfStampRequest {
    /// Página destino (1-indexada).
    pub page_1based: u32,
    /// Coordenada horizontal normalizada del borde izquierdo (`0.0..1.0`).
    pub x_norm: f32,
    /// Coordenada vertical normalizada del borde superior (`0.0..1.0`).
    pub y_norm: f32,
    /// Ancho normalizado de la firma (`0.05..0.95`).
    pub width_norm: f32,
    /// Alto normalizado de la firma (`0.03..0.85`).
    pub height_norm: f32,
    /// Etiqueta opcional de sello/fecha impresa en texto vectorial bajo la firma.
    pub date_label: Option<String>,
}

/// Inserta una firma manuscrita PNG transparente (y fecha opcional) como `XObject` sobre la página
/// indicada de un PDF real, manteniendo intacto el contenido vectorial original.
pub fn stamp_signature_on_pdf(
    pdf_bytes: &[u8],
    signature_png: &[u8],
    req: PdfStampRequest,
) -> ScanResult<Vec<u8>> {
    validate_stamp_request(&req)?;
    let (sig_w, sig_h, rgb_data, alpha_data) = decode_signature_rgba(signature_png)?;

    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let pages_map = doc.get_pages();
    let total = pages_map.len() as u32;
    if req.page_1based == 0 || req.page_1based > total {
        return Err(ScanError::PaginaFueraDeRango(format!(
            "La página {} está fuera de rango (el PDF tiene {total} páginas).",
            req.page_1based
        )));
    }
    let page_id = pages_map.get(&req.page_1based).copied().ok_or_else(|| {
        ScanError::PaginaFueraDeRango(format!("No se encontró la página {}.", req.page_1based))
    })?;

    let (mb_x0, mb_y0, mb_x1, mb_y1) = resolve_page_media_box(&doc, page_id);
    let page_w = (mb_x1 - mb_x0).max(72.0);
    let page_h = (mb_y1 - mb_y0).max(72.0);

    let box_w = page_w * req.width_norm;
    let box_h = page_h * req.height_norm;
    let scale = (box_w / sig_w as f32).min(box_h / sig_h as f32);
    let draw_w = (sig_w as f32 * scale).max(16.0);
    let draw_h = (sig_h as f32 * scale).max(10.0);

    let draw_x = (mb_x0 + page_w * req.x_norm + (box_w - draw_w) * 0.5)
        .clamp(mb_x0 + 4.0, (mb_x1 - draw_w - 4.0).max(mb_x0 + 4.0));
    let draw_y = (mb_y1 - page_h * req.y_norm - draw_h - (box_h - draw_h) * 0.5)
        .clamp(mb_y0 + 14.0, (mb_y1 - draw_h - 4.0).max(mb_y0 + 14.0));

    // Crea XObject de máscara alfa (SMask) y XObject RGB principal para transparencia real
    let smask_id = doc.add_object(Stream::new(
        dictionary! {
            "Type" => "XObject",
            "Subtype" => "Image",
            "Width" => sig_w as i64,
            "Height" => sig_h as i64,
            "ColorSpace" => "DeviceGray",
            "BitsPerComponent" => 8,
        },
        alpha_data,
    ));
    let sig_xobj_id = doc.add_object(Stream::new(
        dictionary! {
            "Type" => "XObject",
            "Subtype" => "Image",
            "Width" => sig_w as i64,
            "Height" => sig_h as i64,
            "ColorSpace" => "DeviceRGB",
            "BitsPerComponent" => 8,
            "SMask" => smask_id,
        },
        rgb_data,
    ));

    let clean_date = req
        .date_label
        .as_deref()
        .map(sanitize_pdf_text)
        .filter(|s| !s.is_empty());

    let font_id = if clean_date.is_some() {
        Some(doc.add_object(dictionary! {
            "Type" => "Font",
            "Subtype" => "Type1",
            "BaseFont" => "Helvetica",
            "Encoding" => "WinAnsiEncoding",
        }))
    } else {
        None
    };

    let sig_res_name = format!("ImNextScanSig{}", sig_xobj_id.0);
    attach_stamp_resources(&mut doc, page_id, &sig_res_name, sig_xobj_id, font_id)?;

    let mut ops = vec![
        Operation::new("q", vec![]),
        Operation::new(
            "cm",
            vec![draw_w.into(), 0.into(), 0.into(), draw_h.into(), draw_x.into(), draw_y.into()],
        ),
        Operation::new("Do", vec![Object::Name(sig_res_name.into_bytes())]),
        Operation::new("Q", vec![]),
    ];

    if let Some(date_text) = clean_date {
        let text_y = (draw_y - 11.0).max(mb_y0 + 4.0);
        ops.push(Operation::new("q", vec![]));
        ops.push(Operation::new("BT", vec![]));
        ops.push(Operation::new("Tf", vec![Object::Name(b"FNextScanSig".to_vec()), 9.into()]));
        ops.push(Operation::new("rg", vec![0.12_f32.into(), 0.16_f32.into(), 0.23_f32.into()]));
        ops.push(Operation::new("Td", vec![draw_x.into(), text_y.into()]));
        ops.push(Operation::new("Tj", vec![crate::pdf_truetype::pdf_winansi_literal(&date_text)]));
        ops.push(Operation::new("ET", vec![]));
        ops.push(Operation::new("Q", vec![]));
    }

    let overlay_bytes = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la capa de firma: {e}"))
    })?;
    let overlay_stream_id = doc.add_object(Stream::new(dictionary! {}, overlay_bytes));
    append_content_stream(&mut doc, page_id, overlay_stream_id)?;

    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn validate_stamp_request(req: &PdfStampRequest) -> ScanResult<()> {
    let vals = [req.x_norm, req.y_norm, req.width_norm, req.height_norm];
    if vals.iter().any(|v| !v.is_finite()) {
        return Err(ScanError::EsquinasInvalidas(
            "Las coordenadas de la firma no son válidas.".to_string(),
        ));
    }
    if !(0.0..=0.96).contains(&req.x_norm) || !(0.0..=0.96).contains(&req.y_norm) {
        return Err(ScanError::EsquinasInvalidas(
            "La posición de la firma debe estar dentro de la página.".to_string(),
        ));
    }
    if !(0.05..=0.95).contains(&req.width_norm) || !(0.03..=0.85).contains(&req.height_norm) {
        return Err(ScanError::EsquinasInvalidas(
            "El tamaño de la firma está fuera del rango permitido.".to_string(),
        ));
    }
    Ok(())
}

fn decode_signature_rgba(signature_png: &[u8]) -> ScanResult<(u32, u32, Vec<u8>, Vec<u8>)> {
    if signature_png.is_empty() {
        return Err(ScanError::ImagenCorrupta(
            "La firma está vacía; dibuja un trazo antes de estampar.".to_string(),
        ));
    }
    if signature_png.len() > MAX_SIGNATURE_PNG_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(
            "La imagen de firma supera el límite seguro de 4 MB.".to_string(),
        ));
    }
    let reader = ImageReader::new(Cursor::new(signature_png))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("Formato de firma no válido.".to_string()))?;
    let (w, h) = reader
        .into_dimensions()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudieron leer las dimensiones de la firma.".to_string()))?;
    if w < 4 || h < 4 || w > MAX_SIGNATURE_SIDE || h > MAX_SIGNATURE_SIDE {
        return Err(ScanError::LimiteMemoriaExcedido(
            "Las dimensiones de la firma están fuera del límite seguro.".to_string(),
        ));
    }
    let rgba = ImageReader::new(Cursor::new(signature_png))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudo abrir la firma.".to_string()))?
        .decode()
        .map_err(|_| ScanError::ImagenCorrupta("La imagen de firma está dañada.".to_string()))?
        .to_rgba8();

    let pixel_count = (w as usize).saturating_mul(h as usize);
    let mut rgb = Vec::with_capacity(pixel_count * 3);
    let mut alpha = Vec::with_capacity(pixel_count);
    for px in rgba.pixels() {
        rgb.push(px.0[0]);
        rgb.push(px.0[1]);
        rgb.push(px.0[2]);
        alpha.push(px.0[3]);
    }
    Ok((w, h, rgb, alpha))
}

pub(crate) fn resolve_page_media_box(doc: &Document, page_id: ObjectId) -> (f32, f32, f32, f32) {
    let mut cursor = Some(page_id);
    let mut depth = 0;
    while let Some(curr_id) = cursor {
        if depth > 16 {
            break;
        }
        depth += 1;
        let Ok(dict) = doc.get_dictionary(curr_id) else {
            break;
        };
        if let Ok(mb_obj) = dict.get(b"MediaBox") {
            let resolved = match mb_obj {
                Object::Reference(r) => doc.get_object(*r).ok(),
                other => Some(other),
            };
            if let Some(mb) = resolved.and_then(parse_media_box) {
                return mb;
            }
        }
        cursor = dict.get(b"Parent").ok().and_then(|o| o.as_reference().ok());
    }
    (0.0, 0.0, A4_WIDTH_PT, A4_HEIGHT_PT)
}

fn parse_media_box(obj: &Object) -> Option<(f32, f32, f32, f32)> {
    let Object::Array(arr) = obj else {
        return None;
    };
    if arr.len() != 4 {
        return None;
    }
    let nums: Vec<f32> = arr.iter().filter_map(pdf_obj_to_f32).collect();
    if nums.len() == 4 {
        Some((nums[0], nums[1], nums[2], nums[3]))
    } else {
        None
    }
}

fn pdf_obj_to_f32(obj: &Object) -> Option<f32> {
    match obj {
        Object::Real(v) => Some(*v),
        Object::Integer(v) => Some(*v as f32),
        _ => None,
    }
}

fn attach_stamp_resources(
    doc: &mut Document,
    page_id: ObjectId,
    sig_res_name: &str,
    sig_xobj_id: ObjectId,
    font_id: Option<ObjectId>,
) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);

    let mut xobj_dict = match res_dict.get(b"XObject") {
        Ok(Object::Dictionary(d)) => d.clone(),
        Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
        _ => lopdf::Dictionary::new(),
    };
    xobj_dict.set(sig_res_name, Object::Reference(sig_xobj_id));
    res_dict.set("XObject", Object::Dictionary(xobj_dict));

    if let Some(fid) = font_id {
        let mut font_dict = match res_dict.get(b"Font") {
            Ok(Object::Dictionary(d)) => d.clone(),
            Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
            _ => lopdf::Dictionary::new(),
        };
        font_dict.set("FNextScanSig", Object::Reference(fid));
        res_dict.set("Font", Object::Dictionary(font_dict));
    }

    let new_res_id = doc.add_object(Object::Dictionary(res_dict));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Resources", Object::Reference(new_res_id));
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))
    }
}

pub(crate) fn extract_page_resources_clone(doc: &Document, page_id: ObjectId) -> lopdf::Dictionary {
    let mut cursor = Some(page_id);
    let mut depth = 0;
    while let Some(curr_id) = cursor {
        if depth > 16 {
            break;
        }
        depth += 1;
        let Ok(dict) = doc.get_dictionary(curr_id) else {
            break;
        };
        if let Ok(res_obj) = dict.get(b"Resources") {
            match res_obj {
                Object::Dictionary(d) => return d.clone(),
                Object::Reference(r) => {
                    if let Ok(d) = doc.get_dictionary(*r) {
                        return d.clone();
                    }
                }
                _ => {}
            }
        }
        cursor = dict.get(b"Parent").ok().and_then(|o| o.as_reference().ok());
    }
    lopdf::Dictionary::new()
}

pub(crate) fn append_content_stream(doc: &mut Document, page_id: ObjectId, overlay_id: ObjectId) -> ScanResult<()> {
    let existing = doc
        .get_dictionary(page_id)
        .map_err(|_| ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))?
        .get(b"Contents")
        .ok()
        .cloned();

    let new_contents = match existing {
        None => Object::Reference(overlay_id),
        Some(Object::Reference(r)) => {
            if let Ok(Object::Array(mut arr)) = doc.get_object(r).cloned() {
                arr.push(Object::Reference(overlay_id));
                Object::Array(arr)
            } else {
                Object::Array(vec![Object::Reference(r), Object::Reference(overlay_id)])
            }
        }
        Some(Object::Array(mut arr)) => {
            arr.push(Object::Reference(overlay_id));
            Object::Array(arr)
        }
        Some(other) => Object::Array(vec![other, Object::Reference(overlay_id)]),
    };

    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Contents", new_contents);
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("No se pudo actualizar el contenido de la página.".to_string()))
    }
}

pub(crate) fn sanitize_pdf_text(raw: &str) -> String {
    raw.trim()
        .chars()
        .filter(|c| !c.is_control() && (*c as u32) <= 0xFF)
        .take(64)
        .collect()
}
