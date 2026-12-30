//! Detección de contornos de documentos mediante suavizado gaussiano 3×3, gradientes Sobel
//! (`|Gx| + |Gy|`), envolvente convexa (cadena monótona de Andrew) y extracción de cuadrilátero
//! de 4 esquinas sin dependencias pesadas externas.

use crate::geometry::{DocumentQuad, NormalizedPoint};
use image::RgbImage;

/// Punto entero en coordenadas de la rejilla submuestreada.
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct GridPoint {
    x: i32,
    y: i32,
}

/// Detecta un cuadrilátero de documento sobre un plano de luminancia (`Y`) submuestreado a
/// `<= 160×120` combinando gradiente Sobel + envolvente convexa y respaldo por contraste.
pub fn detect_quad_sobel_luma(luma: &[u8], w: u32, h: u32) -> Option<DocumentQuad> {
    if w < 32 || h < 32 {
        return None;
    }
    let total = (w as usize).checked_mul(h as usize)?;
    if luma.len() < total {
        return None;
    }

    let step_x = (w / 140).max(1) as usize;
    let step_y = (h / 105).max(1) as usize;
    let gw = (w as usize) / step_x;
    let gh = (h as usize) / step_y;
    if gw < 20 || gh < 20 {
        return None;
    }

    let mut grid = vec![0u8; gw * gh];
    let w_us = w as usize;
    for gy in 0..gh {
        let src_row = (gy * step_y) * w_us;
        let dst_row = gy * gw;
        for gx in 0..gw {
            grid[dst_row + gx] = luma[src_row + gx * step_x];
        }
    }

    detect_quad_from_grid(&grid, gw, gh)
}

/// Detecta el cuadrilátero de un documento a partir de una imagen RGB completa (captura fija).
pub fn detect_quad_sobel_rgb(img: &RgbImage) -> Option<DocumentQuad> {
    let (w, h) = img.dimensions();
    if w < 64 || h < 64 {
        return None;
    }
    let step_x = (w / 140).max(1);
    let step_y = (h / 105).max(1);
    let gw = (w / step_x) as usize;
    let gh = (h / step_y) as usize;
    if gw < 20 || gh < 20 {
        return None;
    }

    let mut grid = vec![0u8; gw * gh];
    for gy in 0..gh {
        let sy = (gy as u32) * step_y;
        let row_off = gy * gw;
        for gx in 0..gw {
            let sx = (gx as u32) * step_x;
            let px = img.get_pixel(sx, sy).0;
            grid[row_off + gx] = ((px[0] as u32 * 77 + px[1] as u32 * 150 + px[2] as u32 * 29) >> 8) as u8;
        }
    }

    detect_quad_from_grid(&grid, gw, gh)
}

/// Núcleo compartido de detección: suavizado 3×3 → Sobel → percentil 85 → envolvente convexa →
/// selección de 4 esquinas con validación geométrica y respaldo de contraste absoluto.
fn detect_quad_from_grid(grid: &[u8], gw: usize, gh: usize) -> Option<DocumentQuad> {
    let smoothed = gaussian_blur_3x3(grid, gw, gh);
    let mags = sobel_magnitude(&smoothed, gw, gh);

    let threshold = adaptive_percentile_threshold(&mags, 86).max(52);
    let mut edge_pts = Vec::with_capacity(gw * 4);
    for y in 2..(gh.saturating_sub(2)) {
        let row = y * gw;
        for x in 2..(gw.saturating_sub(2)) {
            if mags[row + x] >= threshold {
                edge_pts.push(GridPoint { x: x as i32, y: y as i32 });
            }
        }
    }

    if let Some(quad) = quad_from_points(&edge_pts, gw, gh) {
        return Some(quad);
    }
    if let Some(quad) = detect_light_surface_quad(&smoothed, gw, gh) {
        return Some(quad);
    }
    // Respaldo adaptativo por diferencia absoluta respecto al borde (cubre hojas oscuras o claras)
    detect_contrast_quad_fallback(&smoothed, gw, gh)
}

/// Segundo pase para mesas claras (`border_bg >= 135`): estira contraste `p5..p95`, ejecuta Sobel
/// suave y exige al menos 2 vecinos 8-conectados continuos para descartar ruido de veta/sensor.
fn detect_light_surface_quad(smoothed: &[u8], gw: usize, gh: usize) -> Option<DocumentQuad> {
    let (bg, _) = compute_border_stats(smoothed, gw, gh)?;
    if bg < 135 {
        return None;
    }
    let stretched = stretch_contrast_p5_p95(smoothed);
    let mags = sobel_magnitude(&stretched, gw, gh);
    let threshold = adaptive_percentile_threshold(&mags, 88).max(30);
    let mut continuous_pts = Vec::with_capacity(gw * 3);
    for y in 2..(gh.saturating_sub(2)) {
        let row = y * gw;
        for x in 2..(gw.saturating_sub(2)) {
            if mags[row + x] >= threshold && count_edge_neighbors8(&mags, gw, x, y, threshold) >= 2 {
                continuous_pts.push(GridPoint { x: x as i32, y: y as i32 });
            }
        }
    }
    quad_from_points(&continuous_pts, gw, gh)
}

fn stretch_contrast_p5_p95(src: &[u8]) -> Vec<u8> {
    let mut hist = [0u32; 256];
    for &v in src {
        hist[v as usize] += 1;
    }
    let total = src.len().max(1) as u64;
    let p5_target = (total * 5) / 100;
    let p95_target = (total * 95) / 100;
    let (mut acc, mut p5, mut p95, mut found_p5) = (0u64, 0i32, 255i32, false);
    for (i, &cnt) in hist.iter().enumerate() {
        acc += cnt as u64;
        if !found_p5 && acc >= p5_target { p5 = i as i32; found_p5 = true; }
        if acc >= p95_target { p95 = i as i32; break; }
    }
    let span = p95 - p5;
    if span < 10 {
        return src.to_vec();
    }
    src.iter().map(|&v| (((v as i32 - p5) * 255) / span).clamp(0, 255) as u8).collect()
}

fn count_edge_neighbors8(mags: &[u16], gw: usize, x: usize, y: usize, threshold: u16) -> u8 {
    let mut count = 0u8;
    for dy in -1i32..=1 {
        let ny = (y as i32 + dy) as usize;
        let row = ny * gw;
        for dx in -1i32..=1 {
            if (dx != 0 || dy != 0) && mags[row + (x as i32 + dx) as usize] >= threshold {
                count += 1;
            }
        }
    }
    count
}

fn compute_border_stats(grid: &[u8], gw: usize, gh: usize) -> Option<(i32, i32)> {
    let (mut border_sum, mut border_cnt) = (0u64, 0u64);
    for x in 0..gw {
        border_sum += grid[x] as u64 + grid[(gh - 1) * gw + x] as u64;
        border_cnt += 2;
    }
    for y in 0..gh {
        border_sum += grid[y * gw] as u64 + grid[y * gw + (gw - 1)] as u64;
        border_cnt += 2;
    }
    let bg = border_sum.checked_div(border_cnt)? as i32;
    let mut mad_sum = 0u64;
    for x in 0..gw {
        mad_sum += (grid[x] as i32 - bg).unsigned_abs() as u64 + (grid[(gh - 1) * gw + x] as i32 - bg).unsigned_abs() as u64;
    }
    for y in 0..gh {
        mad_sum += (grid[y * gw] as i32 - bg).unsigned_abs() as u64 + (grid[y * gw + (gw - 1)] as i32 - bg).unsigned_abs() as u64;
    }
    Some((bg, mad_sum.checked_div(border_cnt)? as i32))
}

fn gaussian_blur_3x3(src: &[u8], w: usize, h: usize) -> Vec<u8> {
    let mut out = src.to_vec();
    for y in 1..(h.saturating_sub(1)) {
        let r0 = (y - 1) * w;
        let r1 = y * w;
        let r2 = (y + 1) * w;
        for x in 1..(w.saturating_sub(1)) {
            let sum = src[r0 + x - 1] as u32
                + (src[r0 + x] as u32) * 2
                + src[r0 + x + 1] as u32
                + (src[r1 + x - 1] as u32) * 2
                + (src[r1 + x] as u32) * 4
                + (src[r1 + x + 1] as u32) * 2
                + src[r2 + x - 1] as u32
                + (src[r2 + x] as u32) * 2
                + src[r2 + x + 1] as u32;
            out[r1 + x] = (sum >> 4) as u8;
        }
    }
    out
}

fn sobel_magnitude(src: &[u8], w: usize, h: usize) -> Vec<u16> {
    let mut mag = vec![0u16; w * h];
    for y in 1..(h.saturating_sub(1)) {
        let r0 = (y - 1) * w;
        let r1 = y * w;
        let r2 = (y + 1) * w;
        for x in 1..(w.saturating_sub(1)) {
            let tl = src[r0 + x - 1] as i32;
            let tc = src[r0 + x] as i32;
            let tr = src[r0 + x + 1] as i32;
            let ml = src[r1 + x - 1] as i32;
            let mr = src[r1 + x + 1] as i32;
            let bl = src[r2 + x - 1] as i32;
            let bc = src[r2 + x] as i32;
            let br = src[r2 + x + 1] as i32;

            let gx = -tl + tr - 2 * ml + 2 * mr - bl + br;
            let gy = -tl - 2 * tc - tr + bl + 2 * bc + br;
            mag[r1 + x] = (gx.abs() + gy.abs()).min(u16::MAX as i32) as u16;
        }
    }
    mag
}

fn adaptive_percentile_threshold(mags: &[u16], percentile: usize) -> u16 {
    let mut hist = [0u32; 256];
    let mut non_zero = 0u32;
    for &m in mags {
        if m > 0 {
            let bin = (m / 4).min(255) as usize;
            hist[bin] += 1;
            non_zero += 1;
        }
    }
    if non_zero < 24 {
        return 60;
    }
    let target = ((non_zero as u64 * percentile as u64) / 100) as u32;
    let mut acc = 0u32;
    for (bin, &cnt) in hist.iter().enumerate() {
        acc += cnt;
        if acc >= target {
            return (bin as u16) * 4;
        }
    }
    60
}

/// Construye la envolvente convexa (cadena monótona de Andrew) y extrae el cuadrilátero óptimo.
fn quad_from_points(points: &[GridPoint], gw: usize, gh: usize) -> Option<DocumentQuad> {
    if points.len() < 16 {
        return None;
    }
    let hull = convex_hull(points);
    if hull.len() < 4 {
        return None;
    }

    let mut tl = hull[0];
    let mut tr = hull[0];
    let mut br = hull[0];
    let mut bl = hull[0];

    for &p in &hull {
        if p.x + p.y < tl.x + tl.y {
            tl = p;
        }
        if p.x + p.y > br.x + br.y {
            br = p;
        }
        if p.x - p.y > tr.x - tr.y {
            tr = p;
        }
        if p.x - p.y < bl.x - bl.y {
            bl = p;
        }
    }

    let inv_w = 1.0 / (gw.saturating_sub(1).max(1) as f32);
    let inv_h = 1.0 / (gh.saturating_sub(1).max(1) as f32);
    let quad = DocumentQuad {
        top_left: NormalizedPoint {
            x: (tl.x as f32 * inv_w).clamp(0.02, 0.98),
            y: (tl.y as f32 * inv_h).clamp(0.02, 0.98),
        },
        top_right: NormalizedPoint {
            x: (tr.x as f32 * inv_w).clamp(0.02, 0.98),
            y: (tr.y as f32 * inv_h).clamp(0.02, 0.98),
        },
        bottom_right: NormalizedPoint {
            x: (br.x as f32 * inv_w).clamp(0.02, 0.98),
            y: (br.y as f32 * inv_h).clamp(0.02, 0.98),
        },
        bottom_left: NormalizedPoint {
            x: (bl.x as f32 * inv_w).clamp(0.02, 0.98),
            y: (bl.y as f32 * inv_h).clamp(0.02, 0.98),
        },
    };
    let area = normalized_quad_area(&quad);
    if !(0.08..=0.95).contains(&area) {
        return None;
    }
    quad.validate().ok()?;
    Some(quad)
}

fn convex_hull(points: &[GridPoint]) -> Vec<GridPoint> {
    let mut sorted = points.to_vec();
    sorted.sort_unstable();
    sorted.dedup();
    if sorted.len() <= 3 {
        return sorted;
    }

    let cross = |o: GridPoint, a: GridPoint, b: GridPoint| -> i64 {
        (a.x - o.x) as i64 * (b.y - o.y) as i64 - (a.y - o.y) as i64 * (b.x - o.x) as i64
    };

    let mut lower: Vec<GridPoint> = Vec::with_capacity(sorted.len());
    for &p in &sorted {
        while lower.len() >= 2 && cross(lower[lower.len() - 2], lower[lower.len() - 1], p) <= 0 {
            lower.pop();
        }
        lower.push(p);
    }

    let mut upper: Vec<GridPoint> = Vec::with_capacity(sorted.len());
    for &p in sorted.iter().rev() {
        while upper.len() >= 2 && cross(upper[upper.len() - 2], upper[upper.len() - 1], p) <= 0 {
            upper.pop();
        }
        upper.push(p);
    }

    lower.pop();
    upper.pop();
    lower.extend(upper);
    lower
}

fn detect_contrast_quad_fallback(grid: &[u8], gw: usize, gh: usize) -> Option<DocumentQuad> {
    let (bg, mad) = compute_border_stats(grid, gw, gh)?;
    let min_diff = if bg >= 145 { (mad * 2 + 10).clamp(14, 26) } else { 28 };

    let mut fg_pts = Vec::new();
    for y in 2..(gh.saturating_sub(2)) {
        let row = y * gw;
        for x in 2..(gw.saturating_sub(2)) {
            if (grid[row + x] as i32 - bg).abs() > min_diff {
                fg_pts.push(GridPoint { x: x as i32, y: y as i32 });
            }
        }
    }
    let total = (gw * gh).max(1);
    if fg_pts.len() < (total / 14).max(20) || fg_pts.len() > (total * 92) / 100 {
        return None;
    }
    quad_from_points(&fg_pts, gw, gh)
}

fn normalized_quad_area(q: &DocumentQuad) -> f64 {
    let pts = [q.top_left, q.top_right, q.bottom_right, q.bottom_left];
    let mut area2 = 0.0_f64;
    for i in 0..4 {
        let a = pts[i];
        let b = pts[(i + 1) % 4];
        area2 += (a.x as f64) * (b.y as f64) - (b.x as f64) * (a.y as f64);
    }
    area2.abs() * 0.5
}
