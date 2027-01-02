//! Edición directa sobre páginas PDF sin rasterizar el documento:
//! - Caja elástica de **Corrector + Texto Multilínea** con fuentes `.ttf` incrustadas o Base-14,
//!   color real del papel muestreado, interlineado (`TL`) y espaciados (`Tc`, `Tw`).
//! - **Estampado libre y redimensionable de imágenes** (JPEG `/DCTDecode` directo sin pérdida o
//!   PNG/WebP con máscara alfa `SMask`) sobre cualquier página existente.

use crate::error::{ScanError, ScanResult};
use crate::geometry::MAX_INPUT_SIDE;
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::pdf_page_geom::{
    centered_rotation_cm_op, normalize_overlay_rotation_deg, resolve_page_visual_geom,
};
use crate::pdf_stamp::{append_content_stream, extract_page_resources_clone};
use crate::pdf_truetype::{
    embed_font_with_metrics, measure_winansi_line_width, pdf_winansi_literal,
    wrap_text_lines_to_width,
};
use crate::MAX_IMAGE_INPUT_BYTES;
use image::{ColorType, ImageFormat, ImageReader};
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};
use std::io::Cursor;

/// Solicitud para aplicar una caja elástica de corrector y/o texto tipográfico multilínea.
#[derive(Debug, Clone)]
pub struct RichTextBoxRequest {
    pub page_1based: u32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub font_size_pt: f32,
    pub line_spacing_mult: f32,
    pub char_spacing_pt: f32,
    pub word_spacing_pt: f32,
    pub text_rgb: [u8; 3],
    pub cover_background: bool,
    pub cover_rgb: [u8; 3],
    pub family_class: String,
    pub is_bold: bool,
    pub is_italic: bool,
    pub alignment_code: i32,
    pub custom_ttf_bytes: Option<Vec<u8>>,
    pub text: String,
}

/// Solicitud para estampar y redimensionar una imagen libremente sobre una página PDF existente.
#[derive(Debug, Clone, PartialEq)]
pub struct PdfImageOverlayRequest {
    pub page_1based: u32,
    pub x_norm: f32,
    pub y_norm: f32,
    pub width_norm: f32,
    pub height_norm: f32,
    pub keep_aspect_ratio: bool,
    pub rotation_deg: f32,
}

/// Aplica un parche corrector elástico (del color exacto del papel o blanco) y/o texto vectorial
/// multilínea ajustado con su fuente, interlineado y espaciado sobre la página indicada.
pub fn apply_rich_text_box_on_pdf(
    pdf_bytes: &[u8],
    req: RichTextBoxRequest,
) -> ScanResult<Vec<u8>> {
    let coords = [req.x_norm, req.y_norm, req.width_norm, req.height_norm];
    if coords.iter().any(|v| !v.is_finite())
        || !(0.0..=0.99).contains(&req.x_norm)
        || !(0.0..=0.99).contains(&req.y_norm)
        || !(0.01..=0.995).contains(&req.width_norm)
        || !(0.008..=0.985).contains(&req.height_norm)
    {
        return Err(ScanError::EsquinasInvalidas("El área de edición o corrector está fuera de la página.".to_string()));
    }
    let clean_text: String = req.text.replace("\r\n", "\n").chars().filter(|c| *c == '\n' || !c.is_control()).take(60_000).collect();
    let has_text = !clean_text.trim().is_empty();
    if !req.cover_background && !has_text {
        return Err(ScanError::EsquinasInvalidas("Escribe un texto o activa el cuadro corrector para cubrir un área.".to_string()));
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
        let (cr, cg, cb) = (req.cover_rgb[0] as f32 / 255.0, req.cover_rgb[1] as f32 / 255.0, req.cover_rgb[2] as f32 / 255.0);
        ops.push(Operation::new("q", vec![]));
        ops.push(Operation::new("rg", vec![cr.into(), cg.into(), cb.into()]));
        ops.push(Operation::new("re", vec![box_x.into(), box_bottom_y.into(), box_w.into(), box_h.into()]));
        ops.push(Operation::new("f", vec![]));
        ops.push(Operation::new("Q", vec![]));
    }

    if has_text {
        let font_pt = req.font_size_pt.clamp(6.0, 200.0);
        let line_mult = req.line_spacing_mult.clamp(0.9, 2.5);
        let leading_pt = (font_pt * line_mult).max(6.0);
        let cs_pt = req.char_spacing_pt.clamp(-1.5, 8.0);
        let ws_pt = req.word_spacing_pt.clamp(-1.5, 16.0);

        let custom_slice = req.custom_ttf_bytes.as_deref().filter(|b| !b.is_empty());
        let (font_id, widths) = embed_font_with_metrics(&mut doc, &req.family_class, req.is_bold, req.is_italic, custom_slice)?;
        let font_res = format!("FNextScanDirect{}", font_id.0);
        attach_resource_entry(&mut doc, page_id, "Font", &font_res, font_id)?;

        // Inclinación sintética oblicua (12°) cuando el usuario solicita cursiva sobre un .ttf regular
        let italic_skew = if req.is_italic && custom_slice.is_some() { 0.2126_f32 } else { 0.0_f32 };
        let pad_x = 2.0_f32;
        let inner_w = (box_w - pad_x * 2.0).max(font_pt * 1.5);
        let wrapped = wrap_text_lines_to_width(clean_text.trim_end(), inner_w, font_pt, cs_pt, ws_pt, &widths);

        let tr = req.text_rgb[0] as f32 / 255.0;
        let tg = req.text_rgb[1] as f32 / 255.0;
        let tb = req.text_rgb[2] as f32 / 255.0;
        let base_x = (box_x + pad_x).min((page_w - 8.0).max(0.0));
        let first_baseline_y = (box_top_y - font_pt * 0.86).clamp(3.0, (page_h - 3.0).max(3.0));

        ops.push(Operation::new("q", vec![]));
        ops.push(Operation::new("BT", vec![]));
        ops.push(Operation::new("Tf", vec![Object::Name(font_res.into_bytes()), font_pt.into()]));
        ops.push(Operation::new("TL", vec![leading_pt.into()]));
        ops.push(Operation::new("Tc", vec![cs_pt.into()]));
        ops.push(Operation::new("Tw", vec![ws_pt.into()]));
        ops.push(Operation::new("rg", vec![tr.into(), tg.into(), tb.into()]));

        for (line_idx, line) in wrapped.iter().enumerate() {
            let line_y = first_baseline_y - (line_idx as f32) * leading_pt;
            if line_y < 2.0 {
                break;
            }
            if line.is_empty() {
                continue;
            }
            let line_w = measure_winansi_line_width(line, font_pt, cs_pt, ws_pt, &widths);
            let is_last = line_idx + 1 >= wrapped.len() || wrapped.get(line_idx + 1).is_some_and(|n| n.is_empty());
            let (line_x, line_tw) = match req.alignment_code {
                1 => (base_x + ((inner_w - line_w) * 0.5).max(0.0), ws_pt),
                2 => (base_x + (inner_w - line_w).max(0.0), ws_pt),
                3 if !is_last => {
                    let spaces = line.chars().filter(|c| *c == ' ').count() as f32;
                    let extra = if spaces >= 1.0 && inner_w > line_w {
                        ((inner_w - line_w) / spaces).clamp(0.0, font_pt * 1.4)
                    } else {
                        0.0
                    };
                    (base_x, ws_pt + extra)
                }
                _ => (base_x, ws_pt),
            };
            ops.push(Operation::new("Tw", vec![line_tw.into()]));
            ops.push(Operation::new(
                "Tm",
                vec![1.into(), 0.into(), italic_skew.into(), 1.into(), line_x.into(), line_y.into()],
            ));
            ops.push(Operation::new("Tj", vec![pdf_winansi_literal(line)]));
        }
        ops.push(Operation::new("Tw", vec![0.0_f32.into()]));
        ops.push(Operation::new("ET", vec![]));
        ops.push(Operation::new("Q", vec![]));
    }
    ops.push(Operation::new("Q", vec![]));

    let encoded = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la edición en la página: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, stream_id)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

/// Estampa cualquier imagen (JPEG en `/DCTDecode` sin pérdida hasta 4K, o PNG/WebP con transparencia
/// `SMask`) sobre una página existente redimensionándola al rectángulo elegido por el usuario.
pub fn stamp_image_on_pdf(
    pdf_bytes: &[u8],
    image_bytes: &[u8],
    req: PdfImageOverlayRequest,
) -> ScanResult<Vec<u8>> {
    if image_bytes.is_empty() {
        return Err(ScanError::ImagenCorrupta("La imagen seleccionada está vacía.".to_string()));
    }
    if image_bytes.len() > MAX_IMAGE_INPUT_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(
            "La imagen supera el límite seguro de 25 MB.".to_string(),
        ));
    }
    let vals = [req.x_norm, req.y_norm, req.width_norm, req.height_norm];
    if vals.iter().any(|v| !v.is_finite())
        || !(0.0..=0.97).contains(&req.x_norm)
        || !(0.0..=0.97).contains(&req.y_norm)
        || !(0.03..=1.0).contains(&req.width_norm)
        || !(0.03..=1.0).contains(&req.height_norm)
    {
        return Err(ScanError::EsquinasInvalidas(
            "La posición o tamaño de la imagen está fuera de la página.".to_string(),
        ));
    }

    let reader = ImageReader::new(Cursor::new(image_bytes))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("Formato de imagen no reconocido.".to_string()))?;
    let format = reader.format();
    let (img_w, img_h) = reader
        .into_dimensions()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudieron leer las dimensiones de la imagen.".to_string()))?;
    if img_w < 4 || img_h < 4 || img_w > MAX_INPUT_SIDE || img_h > MAX_INPUT_SIDE {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "Las dimensiones de la imagen ({img_w}×{img_h}) están fuera del límite seguro."
        )));
    }

    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let page_id = resolve_target_page(&doc, req.page_1based)?;
    let geom = resolve_page_visual_geom(&doc, page_id);
    let page_w = geom.visual_w;
    let page_h = geom.visual_h;

    let (xobj_id, final_w, final_h) = embed_overlay_image_xobject(&mut doc, image_bytes, format, img_w, img_h)?;

    let box_w = (page_w * req.width_norm).max(16.0);
    let box_h = (page_h * req.height_norm).max(16.0);
    let (draw_w, draw_h, dx, dy) = if req.keep_aspect_ratio {
        let scale = (box_w / final_w as f32).min(box_h / final_h as f32);
        let dw = (final_w as f32 * scale).max(12.0);
        let dh = (final_h as f32 * scale).max(12.0);
        (dw, dh, (box_w - dw) * 0.5, (box_h - dh) * 0.5)
    } else {
        (box_w, box_h, 0.0, 0.0)
    };

    let draw_x = (page_w * req.x_norm + dx).clamp(0.0, (page_w - draw_w).max(0.0));
    let draw_y = (page_h - page_h * req.y_norm - draw_h - dy).clamp(0.0, (page_h - draw_h).max(0.0));

    let res_name = format!("ImNextScanUser{}", xobj_id.0);
    attach_resource_entry(&mut doc, page_id, "XObject", &res_name, xobj_id)?;

    let rot_deg = normalize_overlay_rotation_deg(req.rotation_deg);
    let mut ops = vec![Operation::new("q", vec![]), geom.visual_cm_op()];
    if rot_deg.abs() > 0.1 {
        ops.push(centered_rotation_cm_op(draw_x + draw_w * 0.5, draw_y + draw_h * 0.5, rot_deg));
        ops.push(Operation::new(
            "cm",
            vec![draw_w.into(), 0.into(), 0.into(), draw_h.into(), (-draw_w * 0.5).into(), (-draw_h * 0.5).into()],
        ));
    } else {
        ops.push(Operation::new(
            "cm",
            vec![draw_w.into(), 0.into(), 0.into(), draw_h.into(), draw_x.into(), draw_y.into()],
        ));
    }
    ops.push(Operation::new("Do", vec![Object::Name(res_name.into_bytes())]));
    ops.push(Operation::new("Q", vec![]));
    let encoded = Content { operations: ops }.encode().map_err(|e| {
        ScanError::ErrorCodificacion(format!("No se pudo codificar la capa de imagen: {e}"))
    })?;
    let stream_id = doc.add_object(Stream::new(dictionary! {}, encoded));
    append_content_stream(&mut doc, page_id, stream_id)?;
    doc.compress();
    save_pdf_bytes(&mut doc)
}

fn embed_overlay_image_xobject(
    doc: &mut Document,
    image_bytes: &[u8],
    format: Option<ImageFormat>,
    img_w: u32,
    img_h: u32,
) -> ScanResult<(ObjectId, u32, u32)> {
    let decoded = ImageReader::new(Cursor::new(image_bytes))
        .with_guessed_format()
        .map_err(|_| ScanError::ImagenCorrupta("No se pudo abrir la imagen.".to_string()))?
        .decode()
        .map_err(|_| ScanError::ImagenCorrupta("La imagen está dañada o incompleta.".to_string()))?;

    // Vía rápida sin pérdida: JPEG RGB directo hasta 4096 px por lado
    if format == Some(ImageFormat::Jpeg) && img_w <= 4096 && img_h <= 4096 && matches!(decoded.color(), ColorType::Rgb8) {
        let mut s = Stream::new(
            dictionary! {
                "Type" => "XObject",
                "Subtype" => "Image",
                "Width" => img_w as i64,
                "Height" => img_h as i64,
                "ColorSpace" => "DeviceRGB",
                "BitsPerComponent" => 8,
                "Filter" => "DCTDecode",
            },
            image_bytes.to_vec(),
        );
        s.allows_compression = false;
        return Ok((doc.add_object(s), img_w, img_h));
    }

    let resized = if img_w > 2400 || img_h > 2400 {
        decoded.resize(2400, 2400, image::imageops::FilterType::Triangle)
    } else {
        decoded
    };
    let (w, h) = (resized.width(), resized.height());

    if resized.color().has_alpha() {
        let rgba = resized.to_rgba8();
        let mut rgb = Vec::with_capacity((w * h * 3) as usize);
        let mut alpha = Vec::with_capacity((w * h) as usize);
        for px in rgba.pixels() {
            rgb.extend_from_slice(&px.0[0..3]);
            alpha.push(px.0[3]);
        }
        let smask_id = doc.add_object(Stream::new(
            dictionary! {
                "Type" => "XObject",
                "Subtype" => "Image",
                "Width" => w as i64,
                "Height" => h as i64,
                "ColorSpace" => "DeviceGray",
                "BitsPerComponent" => 8,
            },
            alpha,
        ));
        let img_id = doc.add_object(Stream::new(
            dictionary! {
                "Type" => "XObject",
                "Subtype" => "Image",
                "Width" => w as i64,
                "Height" => h as i64,
                "ColorSpace" => "DeviceRGB",
                "BitsPerComponent" => 8,
                "SMask" => smask_id,
            },
            rgb,
        ));
        Ok((img_id, w, h))
    } else {
        let rgb_img = resized.to_rgb8();
        let jpeg_bytes = crate::encode_rgb_jpeg(&rgb_img, 90)?;
        let mut s = Stream::new(
            dictionary! {
                "Type" => "XObject",
                "Subtype" => "Image",
                "Width" => w as i64,
                "Height" => h as i64,
                "ColorSpace" => "DeviceRGB",
                "BitsPerComponent" => 8,
                "Filter" => "DCTDecode",
            },
            jpeg_bytes,
        );
        s.allows_compression = false;
        Ok((doc.add_object(s), w, h))
    }
}

pub(crate) fn resolve_target_page(doc: &Document, page_1based: u32) -> ScanResult<ObjectId> {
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

pub(crate) fn attach_resource_entry(
    doc: &mut Document,
    page_id: ObjectId,
    category: &str,
    entry_name: &str,
    target_id: ObjectId,
) -> ScanResult<()> {
    let mut res_dict = extract_page_resources_clone(doc, page_id);
    let mut sub_dict = match res_dict.get(category.as_bytes()) {
        Ok(Object::Dictionary(d)) => d.clone(),
        Ok(Object::Reference(r)) => doc.get_dictionary(*r).cloned().unwrap_or_default(),
        _ => lopdf::Dictionary::new(),
    };
    sub_dict.set(entry_name, Object::Reference(target_id));
    res_dict.set(category, Object::Dictionary(sub_dict));

    let new_res_id = doc.add_object(Object::Dictionary(res_dict));
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Resources", Object::Reference(new_res_id));
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))
    }
}
