//! Compresión inteligente de PDFs existentes en Rust (`lopdf` + `image`):
//! re-comprime únicamente los objetos `/Image` pesados (JPEG o RGB) respetando la relación de
//! aspecto y conservando intactos el texto vectorial, fuentes y trazos del documento original.

use crate::error::ScanResult;
use crate::geometry::MAX_INPUT_SIDE;
use crate::pdf_editor::{load_pdf_checked, save_pdf_bytes};
use crate::{decode_rgb_checked, encode_rgb_jpeg};
use image::imageops::FilterType;
use image::RgbImage;
use lopdf::{Dictionary, Object, ObjectId, Stream};

/// Límite máximo seguro para streams RGB crudos sin comprimir (~12 MP RGB).
const MAX_RAW_RGB_BYTES: usize = 36 * 1024 * 1024;

/// Comprime un PDF existente reduciendo la resolución y calidad JPEG de sus imágenes internas
/// sin rasterizar páginas vectoriales. Si el resultado no ahorra espacio, devuelve el más liviano.
pub fn compress_existing_pdf(
    pdf_bytes: &[u8],
    max_image_side: u32,
    jpeg_quality: u8,
) -> ScanResult<Vec<u8>> {
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let target_side = max_image_side.clamp(640, 2400);
    let target_quality = jpeg_quality.clamp(45, 92);

    let mut protected_masks = std::collections::HashSet::new();
    for obj in doc.objects.values() {
        let dict_opt = match obj {
            Object::Stream(s) => Some(&s.dict),
            Object::Dictionary(d) => Some(d),
            _ => None,
        };
        if let Some(d) = dict_opt {
            for key in [b"SMask".as_slice(), b"Mask".as_slice()] {
                if let Ok(Object::Reference(mask_id)) = d.get(key) {
                    protected_masks.insert(*mask_id);
                }
            }
        }
    }

    let image_ids: Vec<ObjectId> = doc
        .objects
        .iter()
        .filter_map(|(&id, obj)| match obj {
            Object::Stream(stream) if !protected_masks.contains(&id) && is_compressible_image_stream(stream) => Some(id),
            _ => None,
        })
        .collect();

    for id in image_ids {
        if let Ok(Object::Stream(stream)) = doc.get_object_mut(id) {
            recompress_image_stream(stream, target_side, target_quality);
        }
    }

    doc.prune_objects();
    doc.compress();
    let compressed = save_pdf_bytes(&mut doc)?;
    if compressed.len() < pdf_bytes.len() {
        Ok(compressed)
    } else {
        Ok(pdf_bytes.to_vec())
    }
}

fn is_compressible_image_stream(stream: &Stream) -> bool {
    let is_image = stream
        .dict
        .get(b"Subtype")
        .ok()
        .and_then(|o| o.as_name().ok())
        .is_some_and(|n| n == b"Image");
    if !is_image {
        return false;
    }
    // Preservamos máscaras de transparencia (como firmas PNG con SMask) intactas.
    if stream.dict.has(b"SMask") || stream.dict.has(b"ImageMask") || stream.dict.has(b"Mask") {
        return false;
    }
    true
}

fn recompress_image_stream(stream: &mut Stream, max_side: u32, quality: u8) {
    let Some(rgb) = extract_rgb_image(stream) else {
        return;
    };
    let (w, h) = rgb.dimensions();
    if w < 32 || h < 32 {
        return;
    }

    let resized = resize_preserving_aspect(&rgb, max_side);
    let Ok(new_jpeg) = encode_rgb_jpeg(&resized, quality) else {
        return;
    };

    let was_resized = resized.width() != w || resized.height() != h;
    if !was_resized && new_jpeg.len() >= stream.content.len() {
        return;
    }

    stream.set_content(new_jpeg);
    // Evita que doc.compress() envuelva el JPEG /DCTDecode con una segunda capa FlateDecode.
    stream.allows_compression = false;
    stream.dict.set("Width", resized.width() as i64);
    stream.dict.set("Height", resized.height() as i64);
    stream.dict.set("ColorSpace", Object::Name(b"DeviceRGB".to_vec()));
    stream.dict.set("BitsPerComponent", 8_i64);
    stream.dict.set("Filter", Object::Name(b"DCTDecode".to_vec()));
    stream.dict.remove(b"DecodeParms");
}

fn extract_single_filter_name(dict: &Dictionary) -> Option<&[u8]> {
    match dict.get(b"Filter").ok()? {
        Object::Name(name) => Some(name.as_slice()),
        Object::Array(items) if items.len() == 1 => items.first()?.as_name().ok(),
        _ => None,
    }
}

fn extract_rgb_image(stream: &Stream) -> Option<RgbImage> {
    if stream.dict.has(b"Filter") {
        let filter_name = extract_single_filter_name(&stream.dict)?;
        if filter_name == b"DCTDecode" {
            return decode_rgb_checked(&stream.content).ok();
        }
        // Evita descomprimir streams Flate sin cota (protección contra bombas de descompresión).
        return None;
    }

    let width = stream.dict.get(b"Width").ok()?.as_i64().ok()?;
    let height = stream.dict.get(b"Height").ok()?.as_i64().ok()?;
    let bpc = stream.dict.get(b"BitsPerComponent").ok()?.as_i64().ok()?;
    let color_space = stream.dict.get(b"ColorSpace").ok()?.as_name().ok()?;
    let max_side = MAX_INPUT_SIDE as i64;
    if width <= 0 || height <= 0 || width > max_side || height > max_side || bpc != 8 || color_space != b"DeviceRGB" {
        return None;
    }

    let expected = (width as usize).checked_mul(height as usize)?.checked_mul(3)?;
    if expected > MAX_RAW_RGB_BYTES || stream.content.len() != expected {
        return None;
    }
    RgbImage::from_raw(width as u32, height as u32, stream.content.clone())
}

fn resize_preserving_aspect(img: &RgbImage, max_side: u32) -> RgbImage {
    let (w, h) = img.dimensions();
    let longest = w.max(h);
    if longest <= max_side {
        return img.clone();
    }
    let scale = max_side as f64 / longest as f64;
    let new_w = ((w as f64 * scale).round() as u32).max(32);
    let new_h = ((h as f64 * scale).round() as u32).max(32);
    image::imageops::resize(img, new_w, new_h, FilterType::Triangle)
}
