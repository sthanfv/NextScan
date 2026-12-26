//! Visión en vivo sobre el plano Y (luma) de cámara (`< 2 ms`) y división automática de páginas
//! para el Modo Libro (doble página izquierda + derecha en una sola captura).

use crate::error::{ScanError, ScanResult};
use crate::geometry::{DocumentQuad, NormalizedPoint};
use crate::{decode_rgb_checked, encode_rgb_jpeg};
use image::imageops::crop_imm;

/// Detecta el cuadrilátero de un documento directamente sobre el plano Y (luma) de `ImageProxy`
/// submuestreado a una rejilla rápida de `<= 160×120` para ofrecer trazado en vivo a 4 fps.
pub fn detect_live_quad_luma(luma: &[u8], w: u32, h: u32) -> Option<DocumentQuad> {
    if w < 32 || h < 32 {
        return None;
    }
    let total_expected = (w as usize).checked_mul(h as usize)?;
    if luma.len() < total_expected {
        return None;
    }

    let step_x = (w / 160).max(1) as usize;
    let step_y = (h / 120).max(1) as usize;
    let w_us = w as usize;
    let h_us = h as usize;

    // Estima luminancia de borde exterior como referencia de superficie de apoyo
    let mut border_sum: u64 = 0;
    let mut border_cnt: u64 = 0;
    for x in (0..w_us).step_by(step_x) {
        border_sum += luma[x] as u64;
        border_sum += luma[(h_us - 1) * w_us + x] as u64;
        border_cnt += 2;
    }
    for y in (0..h_us).step_by(step_y) {
        border_sum += luma[y * w_us] as u64;
        border_sum += luma[y * w_us + (w_us - 1)] as u64;
        border_cnt += 2;
    }
    let bg_luma = border_sum.checked_div(border_cnt)? as i32;

    // Busca los 4 extremos extremos (x+y min/max y x-y min/max) de la hoja iluminada
    let mut best_tl = (i64::MAX, 0usize, 0usize);
    let mut best_tr = (i64::MIN, 0usize, 0usize);
    let mut best_br = (i64::MIN, 0usize, 0usize);
    let mut best_bl = (i64::MAX, 0usize, 0usize);
    let mut hits: u32 = 0;

    for y in (0..h_us).step_by(step_y) {
        let row_off = y * w_us;
        for x in (0..w_us).step_by(step_x) {
            let lum = luma[row_off + x] as i32;
            if lum - bg_luma > 32 && lum > 105 {
                let sum = (x + y) as i64;
                let diff = (x as i64) - (y as i64);
                if sum < best_tl.0 {
                    best_tl = (sum, x, y);
                }
                if sum > best_br.0 {
                    best_br = (sum, x, y);
                }
                if diff > best_tr.0 {
                    best_tr = (diff, x, y);
                }
                if diff < best_bl.0 {
                    best_bl = (diff, x, y);
                }
                hits += 1;
            }
        }
    }

    let grid_total = ((w_us / step_x).max(1) * (h_us / step_y).max(1)) as u32;
    if hits < (grid_total / 14).max(30) || hits > (grid_total * 92) / 100 {
        return None;
    }

    let inv_w = 1.0 / (w_us.saturating_sub(1).max(1) as f32);
    let inv_h = 1.0 / (h_us.saturating_sub(1).max(1) as f32);
    let quad = DocumentQuad {
        top_left: NormalizedPoint {
            x: (best_tl.1 as f32 * inv_w).clamp(0.02, 0.98),
            y: (best_tl.2 as f32 * inv_h).clamp(0.02, 0.98),
        },
        top_right: NormalizedPoint {
            x: (best_tr.1 as f32 * inv_w).clamp(0.02, 0.98),
            y: (best_tr.2 as f32 * inv_h).clamp(0.02, 0.98),
        },
        bottom_right: NormalizedPoint {
            x: (best_br.1 as f32 * inv_w).clamp(0.02, 0.98),
            y: (best_br.2 as f32 * inv_h).clamp(0.02, 0.98),
        },
        bottom_left: NormalizedPoint {
            x: (best_bl.1 as f32 * inv_w).clamp(0.02, 0.98),
            y: (best_bl.2 as f32 * inv_h).clamp(0.02, 0.98),
        },
    };
    quad.validate().ok()?;
    Some(quad)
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
