//! Geometría proyectiva (homografía 4 puntos), recorte de perspectiva y detección de bordes.
//! Diseñado para funcionar con precisión sin depender de OpenCV ni consumir memoria excesiva.

use crate::error::{ScanError, ScanResult};
pub use crate::live_scan::{detect_live_quad_luma, split_book_spread_jpeg};
use image::{Rgb, RgbImage};

/// Límite máximo de lado de entrada aceptado para proteger dispositivos con poca RAM.
pub const MAX_INPUT_SIDE: u32 = 6000;
/// Tope de píxeles de salida (~10 MP) para evitar picos de memoria en equipos modestos.
pub const MAX_OUTPUT_PIXELS: u64 = 10_000_000;

/// Punto 2D en coordenadas normalizadas `[0.0, 1.0]` relativas al ancho y alto de la imagen.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct NormalizedPoint {
    pub x: f32,
    pub y: f32,
}

/// Cuadrilátero de recorte ordenado: superior-izquierda, superior-derecha, inferior-derecha, inferior-izquierda.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct DocumentQuad {
    pub top_left: NormalizedPoint,
    pub top_right: NormalizedPoint,
    pub bottom_right: NormalizedPoint,
    pub bottom_left: NormalizedPoint,
}

impl DocumentQuad {
    /// Cuadrilátero completo de la imagen sin recortar.
    pub const fn full_frame() -> Self {
        Self {
            top_left: NormalizedPoint { x: 0.0, y: 0.0 },
            top_right: NormalizedPoint { x: 1.0, y: 0.0 },
            bottom_right: NormalizedPoint { x: 1.0, y: 1.0 },
            bottom_left: NormalizedPoint { x: 0.0, y: 1.0 },
        }
    }

    /// Valida que las 4 esquinas sean finitas, estén en `[0, 1]` y formen un área real no degenerada.
    pub fn validate(&self) -> ScanResult<()> {
        let pts = [self.top_left, self.top_right, self.bottom_right, self.bottom_left];
        for p in pts {
            if !p.x.is_finite() || !p.y.is_finite() || p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0 {
                return Err(ScanError::EsquinasInvalidas(
                    "Las esquinas de recorte deben estar dentro de la imagen (0 a 1).".to_string(),
                ));
            }
        }
        // Fórmula del área del polígono (shoelace) para rechazar polígonos colapsados
        let mut area2 = 0.0_f64;
        for i in 0..4 {
            let a = pts[i];
            let b = pts[(i + 1) % 4];
            area2 += (a.x as f64) * (b.y as f64) - (b.x as f64) * (a.y as f64);
        }
        if area2.abs() * 0.5 < 0.01 {
            return Err(ScanError::EsquinasInvalidas(
                "El área seleccionada es demasiado pequeña o las esquinas están cruzadas.".to_string(),
            ));
        }
        Ok(())
    }
}

/// Calcula las dimensiones de salida óptimas respetando la relación real del documento y el tope de RAM.
pub fn compute_target_dimensions(src_w: u32, src_h: u32, quad: &DocumentQuad, max_side: u32) -> ScanResult<(u32, u32)> {
    quad.validate()?;
    if src_w < 16 || src_h < 16 {
        return Err(ScanError::ImagenCorrupta(
            "La imagen es demasiado pequeña para procesarse como documento.".to_string(),
        ));
    }
    let sx = (src_w - 1) as f64;
    let sy = (src_h - 1) as f64;
    let dist = |a: NormalizedPoint, b: NormalizedPoint| -> f64 {
        let dx = (a.x as f64 - b.x as f64) * sx;
        let dy = (a.y as f64 - b.y as f64) * sy;
        (dx * dx + dy * dy).sqrt()
    };
    let w_top = dist(quad.top_left, quad.top_right);
    let w_bot = dist(quad.bottom_left, quad.bottom_right);
    let h_left = dist(quad.top_left, quad.bottom_left);
    let h_right = dist(quad.top_right, quad.bottom_right);

    let mut out_w = w_top.max(w_bot).round().max(32.0);
    let mut out_h = h_left.max(h_right).round().max(32.0);

    let clamped_max = max_side.clamp(640, 3200) as f64;
    let longest = out_w.max(out_h);
    if longest > clamped_max {
        let scale = clamped_max / longest;
        out_w = (out_w * scale).round().max(32.0);
        out_h = (out_h * scale).round().max(32.0);
    }

    let pixels = (out_w as u64).saturating_mul(out_h as u64);
    if pixels > MAX_OUTPUT_PIXELS {
        let scale = (MAX_OUTPUT_PIXELS as f64 / pixels as f64).sqrt();
        out_w = (out_w * scale).floor().max(32.0);
        out_h = (out_h * scale).floor().max(32.0);
    }
    Ok((out_w as u32, out_h as u32))
}

/// Resuelve la homografía proyectiva 3×3 que mapea el rectángulo destino `(out_w, out_h)` a las
/// 4 esquinas origen en la imagen mediante eliminación gaussiana con pivoteo parcial.
fn solve_inverse_homography(
    src_w: u32,
    src_h: u32,
    out_w: u32,
    out_h: u32,
    quad: &DocumentQuad,
) -> ScanResult<[f64; 9]> {
    let sx = (src_w - 1) as f64;
    let sy = (src_h - 1) as f64;
    let dx = (out_w - 1).max(1) as f64;
    let dy = (out_h - 1).max(1) as f64;

    let dst_pts = [(0.0, 0.0), (dx, 0.0), (dx, dy), (0.0, dy)];
    let src_pts = [
        (quad.top_left.x as f64 * sx, quad.top_left.y as f64 * sy),
        (quad.top_right.x as f64 * sx, quad.top_right.y as f64 * sy),
        (quad.bottom_right.x as f64 * sx, quad.bottom_right.y as f64 * sy),
        (quad.bottom_left.x as f64 * sx, quad.bottom_left.y as f64 * sy),
    ];

    let mut a = [[0.0_f64; 9]; 8];
    for i in 0..4 {
        let (u, v) = dst_pts[i];
        let (x, y) = src_pts[i];
        a[2 * i] = [u, v, 1.0, 0.0, 0.0, 0.0, -u * x, -v * x, x];
        a[2 * i + 1] = [0.0, 0.0, 0.0, u, v, 1.0, -u * y, -v * y, y];
    }

    // Eliminación gaussiana con pivoteo parcial
    for col in 0..8 {
        let mut pivot_row = col;
        let mut max_val = a[col][col].abs();
        for (row, r_vals) in a.iter().enumerate().skip(col + 1) {
            let val = r_vals[col].abs();
            if val > max_val {
                max_val = val;
                pivot_row = row;
            }
        }
        if max_val < 1e-10 {
            return Err(ScanError::EsquinasInvalidas(
                "No se pudo enderezar la perspectiva: revisa que las 4 esquinas no estén alineadas.".to_string(),
            ));
        }
        if pivot_row != col {
            a.swap(col, pivot_row);
        }
        let pivot = a[col][col];
        for cell in a[col].iter_mut().skip(col) {
            *cell /= pivot;
        }
        for row in 0..8 {
            if row == col {
                continue;
            }
            let factor = a[row][col];
            if factor.abs() > 0.0 {
                for j in col..9 {
                    a[row][j] -= factor * a[col][j];
                }
            }
        }
    }

    Ok([a[0][8], a[1][8], a[2][8], a[3][8], a[4][8], a[5][8], a[6][8], a[7][8], 1.0])
}

/// Aplica corrección de perspectiva homográfica con interpolación bilineal suave.
pub fn warp_perspective(img: &RgbImage, quad: &DocumentQuad, max_side: u32) -> ScanResult<RgbImage> {
    let (src_w, src_h) = img.dimensions();
    if src_w > MAX_INPUT_SIDE || src_h > MAX_INPUT_SIDE {
        return Err(ScanError::LimiteMemoriaExcedido(
            "La imagen supera el límite seguro de 6000 px por lado; reduce la resolución antes de procesar.".to_string(),
        ));
    }
    let (out_w, out_h) = compute_target_dimensions(src_w, src_h, quad, max_side)?;
    let h = solve_inverse_homography(src_w, src_h, out_w, out_h, quad)?;

    let mut out = RgbImage::new(out_w, out_h);
    let max_x = (src_w - 1) as f64;
    let max_y = (src_h - 1) as f64;

    for y in 0..out_h {
        let yf = y as f64;
        for x in 0..out_w {
            let xf = x as f64;
            let denom = h[6] * xf + h[7] * yf + h[8];
            if denom.abs() < 1e-9 {
                out.put_pixel(x, y, Rgb([255, 255, 255]));
                continue;
            }
            let sx = ((h[0] * xf + h[1] * yf + h[2]) / denom).clamp(0.0, max_x);
            let sy = ((h[3] * xf + h[4] * yf + h[5]) / denom).clamp(0.0, max_y);
            out.put_pixel(x, y, sample_bilinear(img, sx, sy));
        }
    }
    Ok(out)
}

#[inline]
fn sample_bilinear(img: &RgbImage, x: f64, y: f64) -> Rgb<u8> {
    let x0 = x.floor() as u32;
    let y0 = y.floor() as u32;
    let x1 = (x0 + 1).min(img.width() - 1);
    let y1 = (y0 + 1).min(img.height() - 1);
    let fx = x - x0 as f64;
    let fy = y - y0 as f64;

    let p00 = img.get_pixel(x0, y0).0;
    let p10 = img.get_pixel(x1, y0).0;
    let p01 = img.get_pixel(x0, y1).0;
    let p11 = img.get_pixel(x1, y1).0;

    let mut rgb = [0u8; 3];
    for c in 0..3 {
        let top = p00[c] as f64 * (1.0 - fx) + p10[c] as f64 * fx;
        let bot = p01[c] as f64 * (1.0 - fx) + p11[c] as f64 * fx;
        rgb[c] = (top * (1.0 - fy) + bot * fy).round().clamp(0.0, 255.0) as u8;
    }
    Rgb(rgb)
}

/// Sugiere un rectángulo inicial de documento detectando la región brillante/de alto contraste
/// respecto al fondo (útil para precargar los 4 manejadores táctiles de recorte).
pub fn suggest_document_quad(img: &RgbImage) -> DocumentQuad {
    let (w, h) = img.dimensions();
    if w < 64 || h < 64 {
        return DocumentQuad::full_frame();
    }
    let step_x = (w / 96).max(1);
    let step_y = (h / 96).max(1);

    // Estima luminancia de borde exterior como referencia de fondo
    let mut border_sum = 0u64;
    let mut border_cnt = 0u64;
    for x in (0..w).step_by(step_x as usize) {
        border_sum += luma(img.get_pixel(x, 0).0) as u64;
        border_sum += luma(img.get_pixel(x, h - 1).0) as u64;
        border_cnt += 2;
    }
    let bg_luma = border_sum.checked_div(border_cnt).map_or(100, |v| v as i32);

    let mut min_x = w;
    let mut max_x = 0u32;
    let mut min_y = h;
    let mut max_y = 0u32;
    let mut hits = 0u32;

    for y in (0..h).step_by(step_y as usize) {
        for x in (0..w).step_by(step_x as usize) {
            let lum = luma(img.get_pixel(x, y).0) as i32;
            if (lum - bg_luma).abs() > 35 && lum > 110 {
                min_x = min_x.min(x);
                max_x = max_x.max(x);
                min_y = min_y.min(y);
                max_y = max_y.max(y);
                hits += 1;
            }
        }
    }

    if hits < 40 || max_x <= min_x + w / 5 || max_y <= min_y + h / 5 {
        return DocumentQuad {
            top_left: NormalizedPoint { x: 0.06, y: 0.06 },
            top_right: NormalizedPoint { x: 0.94, y: 0.06 },
            bottom_right: NormalizedPoint { x: 0.94, y: 0.94 },
            bottom_left: NormalizedPoint { x: 0.06, y: 0.94 },
        };
    }

    let lx = (min_x as f32 / w as f32).clamp(0.02, 0.40);
    let rx = (max_x as f32 / w as f32).clamp(0.60, 0.98);
    let ty = (min_y as f32 / h as f32).clamp(0.02, 0.40);
    let by = (max_y as f32 / h as f32).clamp(0.60, 0.98);
    DocumentQuad {
        top_left: NormalizedPoint { x: lx, y: ty },
        top_right: NormalizedPoint { x: rx, y: ty },
        bottom_right: NormalizedPoint { x: rx, y: by },
        bottom_left: NormalizedPoint { x: lx, y: by },
    }
}

#[inline]
fn luma(rgb: [u8; 3]) -> u8 {
    ((rgb[0] as u32 * 77 + rgb[1] as u32 * 150 + rgb[2] as u32 * 29) >> 8) as u8
}
