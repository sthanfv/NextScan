//! Visión en vivo sobre el plano Y (luma) de cámara (`< 2 ms`) y división automática de páginas
//! para el Modo Libro (doble página izquierda + derecha en una sola captura).

use crate::error::{ScanError, ScanResult};
use crate::geometry::{DocumentQuad, NormalizedPoint};
use crate::{decode_rgb_checked, encode_rgb_jpeg};
use image::imageops::crop_imm;

/// Detecta el cuadrilátero de un documento directamente sobre el plano Y (luma) de `ImageProxy`
/// mediante suavizado gaussiano 3×3, gradiente Sobel y envolvente convexa (`< 3 ms`).
pub fn detect_live_quad_luma(luma: &[u8], w: u32, h: u32) -> Option<DocumentQuad> {
    crate::edge_detector::detect_quad_sobel_luma(luma, w, h)
}

/// Divide una fotografía horizontal de libro abierto exactamente por el centro en dos páginas
/// JPEG independientes (página izquierda y página derecha) listas para el lote del escáner.
pub fn split_book_spread_jpeg(jpeg_bytes: &[u8]) -> ScanResult<(Vec<u8>, Vec<u8>)> {
    let rgb = decode_rgb_checked(jpeg_bytes)?;
    let (w, h) = rgb.dimensions();
    if w < 64 || h < 32 {
        return Err(ScanError::ImagenCorrupta(
            "La captura es demasiado pequeña para dividirse en dos páginas de libro.".to_string(),
        ));
    }
    let mid = w / 2;
    let right_w = w - mid;
    let left_page = crop_imm(&rgb, 0, 0, mid, h).to_image();
    let right_page = crop_imm(&rgb, mid, 0, right_w, h).to_image();

    let left_jpeg = encode_rgb_jpeg(&left_page, 88)?;
    let right_jpeg = encode_rgb_jpeg(&right_page, 88)?;
    Ok((left_jpeg, right_jpeg))
}
