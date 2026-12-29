//! Motor óptico «Realce Pro» en Rust: recuperación de documentos capturados con lentes
//! viejas, sucias, rayadas, poca luz o sombras duras, en tiempo lineal `O(N)` mediante imágenes integrales.

use image::{Rgb, RgbImage};

/// Modos de realce documental disponibles para el usuario.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ScanFilterMode {
    /// Imagen recortada tal cual, sin alteración tonal.
    Original = 0,
    /// Documento a color: limpia sombras y velo gris preservando firmas y sellos.
    DocumentoColor = 1,
    /// Blanco y negro nítido (umbral adaptativo local tipo Bradley/Sauvola).
    DocumentoBlancoNegro = 2,
    /// Modo Lente Difícil: elimina neblina/velo de lente sucia/rayada + nitidez sin ruido.
    ModoLenteDificil = 3,
    /// Escala de grises con contraste editorial equilibrado.
    EscalaGrises = 4,
}

impl ScanFilterMode {
    /// Convierte el código entero proveniente de Kotlin/JNI a un modo seguro.
    pub fn from_code(code: i32) -> Self {
        match code {
            0 => Self::Original,
            1 => Self::DocumentoColor,
            2 => Self::DocumentoBlancoNegro,
            3 => Self::ModoLenteDificil,
            4 => Self::EscalaGrises,
            _ => Self::ModoLenteDificil,
        }
    }
}

/// Diagnóstico óptico rápido de una captura para advertir al usuario sin fallas silenciosas.
#[derive(Debug, Clone, PartialEq)]
pub struct OpticalQualityReport {
    /// Brillo promedio en rango `0.0..=255.0`.
    pub mean_brightness: f32,
    /// Contraste efectivo (diferencia entre percentil 95 y percentil 5).
    pub effective_contrast: f32,
    /// Índice de nitidez (varianza del Laplaciano; bajo indica desenfoque o lente empañada).
    pub sharpness_score: f32,
    /// `true` si hay poca luz y conviene activar la linterna.
    pub is_low_light: bool,
    /// `true` si la imagen parece desenfocada o con velo de lente sucia/rayada.
    pub is_hazy_or_blurry: bool,
    /// Recomendación breve en español cotidiano (vacía si la captura es óptima).
    pub advice_es: String,
}

/// Evalúa la calidad óptica real de la imagen (brillo, contraste y nitidez) en una sola pasada rápida.
pub fn analyze_optical_quality(img: &RgbImage) -> OpticalQualityReport {
    let (w, h) = img.dimensions();
    if w < 16 || h < 16 {
        return OpticalQualityReport {
            mean_brightness: 0.0,
            effective_contrast: 0.0,
            sharpness_score: 0.0,
            is_low_light: true,
            is_hazy_or_blurry: true,
            advice_es: "Imagen demasiado pequeña; acércate al documento y vuelve a capturar.".to_string(),
        };
    }

    let step = ((w.max(h)) / 240).max(1);
    let mut hist = [0u32; 256];
    let mut sum_luma = 0u64;
    let mut count = 0u64;

    for y in (0..h).step_by(step as usize) {
        for x in (0..w).step_by(step as usize) {
            let l = luma_u8(img.get_pixel(x, y).0);
            hist[l as usize] += 1;
            sum_luma += l as u64;
            count += 1;
        }
    }

    let mean_brightness = if count > 0 { sum_luma as f32 / count as f32 } else { 0.0 };
    let p05 = percentile_from_hist(&hist, count, 0.05) as f32;
    let p95 = percentile_from_hist(&hist, count, 0.95) as f32;
    let effective_contrast = (p95 - p05).max(0.0);

    // Varianza del Laplaciano en muestreo interior para detectar desenfoque/lente empañada
    let mut lap_sum = 0.0_f64;
    let mut lap_sq_sum = 0.0_f64;
    let mut lap_cnt = 0u64;
    let s = step.max(1);
    let mut y = s;
    while y + s < h {
        let mut x = s;
        while x + s < w {
            let c = luma_u8(img.get_pixel(x, y).0) as f64;
            let l = luma_u8(img.get_pixel(x - s, y).0) as f64;
            let r = luma_u8(img.get_pixel(x + s, y).0) as f64;
            let u = luma_u8(img.get_pixel(x, y - s).0) as f64;
            let d = luma_u8(img.get_pixel(x, y + s).0) as f64;
            let lap = 4.0 * c - l - r - u - d;
            lap_sum += lap;
            lap_sq_sum += lap * lap;
            lap_cnt += 1;
            x += s;
        }
        y += s;
    }
    let sharpness_score = if lap_cnt > 1 {
        let mean = lap_sum / lap_cnt as f64;
        ((lap_sq_sum / lap_cnt as f64) - mean * mean).max(0.0) as f32
    } else {
        0.0
    };

    let is_low_light = mean_brightness < 65.0;
    let is_hazy_or_blurry = effective_contrast < 55.0 || sharpness_score < 38.0;
    let advice_es = match (is_low_light, is_hazy_or_blurry) {
        (true, _) => "Poca luz detectada: enciende la linterna o prueba el filtro «Realce Pro».".to_string(),
        (false, true) => "Imagen poco nítida o con reflejo: prueba el filtro «Realce Pro».".to_string(),
        (false, false) => String::new(),
    };

    OpticalQualityReport {
        mean_brightness,
        effective_contrast,
        sharpness_score,
        is_low_light,
        is_hazy_or_blurry,
        advice_es,
    }
}

/// Aplica el filtro documental seleccionado sobre una imagen ya recortada.
pub fn apply_document_filter(img: &RgbImage, mode: ScanFilterMode) -> RgbImage {
    match mode {
        ScanFilterMode::Original => img.clone(),
        ScanFilterMode::DocumentoColor => enhance_color_document(img, false),
        ScanFilterMode::ModoLenteDificil => enhance_color_document(img, true),
        ScanFilterMode::DocumentoBlancoNegro => adaptive_binarize_document(img),
        ScanFilterMode::EscalaGrises => enhance_grayscale_document(img),
    }
}

/// Normalización de iluminación local (elimina sombras y velo gris de lentes sucias/rayadas)
/// + estiramiento de contraste por percentiles + desruido preservador de bordes adaptativo.
fn enhance_color_document(img: &RgbImage, hard_lens_mode: bool) -> RgbImage {
    let quality = analyze_optical_quality(img);
    let source = if hard_lens_mode && (quality.is_low_light || estimate_paper_noise(img) > 13.5) {
        // Sensor con ruido alto / poca luz: suavizado bilateral 3x3 antes de dividir fondo
        apply_edge_preserving_denoise(img, 24.0)
    } else {
        img.clone()
    };

    let (w, h) = source.dimensions();
    let radius = ((w.min(h) / 16) as i32).clamp(12, 64);

    // Imagen integral por canal RGB para estimar el fondo de iluminación en O(1) por píxel
    let int_r = build_integral_channel(&source, 0);
    let int_g = build_integral_channel(&source, 1);
    let int_b = build_integral_channel(&source, 2);

    let mut stage = RgbImage::new(w, h);
    let mut hist = [0u32; 256];
    let boost = if hard_lens_mode { 248.0_f32 } else { 242.0_f32 };

    for y in 0..h {
        for x in 0..w {
            let p = source.get_pixel(x, y).0;
            let bg_r = box_mean(&int_r, w, h, x, y, radius).max(20.0);
            let bg_g = box_mean(&int_g, w, h, x, y, radius).max(20.0);
            let bg_b = box_mean(&int_b, w, h, x, y, radius).max(20.0);

            // División por iluminación local: neutraliza sombras duras y velo de lente rayada
            let nr = ((p[0] as f32 / bg_r) * boost).clamp(0.0, 255.0) as u8;
            let ng = ((p[1] as f32 / bg_g) * boost).clamp(0.0, 255.0) as u8;
            let nb = ((p[2] as f32 / bg_b) * boost).clamp(0.0, 255.0) as u8;
            hist[luma_u8([nr, ng, nb]) as usize] += 1;
            stage.put_pixel(x, y, Rgb([nr, ng, nb]));
        }
    }

    // Estiramiento robusto por percentiles (2% .. 96%) para devolver negros profundos y fondo blanco
    let total = (w as u64) * (h as u64);
    let low = percentile_from_hist(&hist, total, if hard_lens_mode { 0.03 } else { 0.02 }) as f32;
    let high = percentile_from_hist(&hist, total, if hard_lens_mode { 0.92 } else { 0.96 }) as f32;
    let span = (high - low).max(24.0);

    for px in stage.pixels_mut() {
        for ch in &mut px.0 {
            let stretched = ((*ch as f32 - low) * 255.0 / span).clamp(0.0, 255.0);
            *ch = stretched as u8;
        }
    }

    if hard_lens_mode {
        // Dosificación adaptativa del enfoque: suave si hubo poca luz/ruido, firme si hubo velo/blur
        let (amount, threshold) = if quality.is_low_light {
            (0.42, 14)
        } else if quality.is_hazy_or_blurry {
            (0.78, 9)
        } else {
            (0.55, 11)
        };
        apply_clamped_unsharp_mask(&stage, amount, threshold)
    } else {
        stage
    }
}

/// Estima el nivel de ruido granuloso del sensor muestreando diferencias en zonas planas.
fn estimate_paper_noise(img: &RgbImage) -> f32 {
    let (w, h) = img.dimensions();
    if w < 16 || h < 16 { return 0.0; }
    let step = ((w.max(h)) / 180).max(2);
    let (mut diff_sum, mut flat_samples) = (0u64, 0u64);
    let mut y = step;
    while y + step < h {
        let mut x = step;
        while x + step < w {
            let d = (luma_u8(img.get_pixel(x, y).0) as i32 - luma_u8(img.get_pixel(x + 1, y).0) as i32).abs();
            if d < 36 { diff_sum += d as u64; flat_samples += 1; }
            x += step;
        }
        y += step;
    }
    if flat_samples == 0 { 0.0 } else { diff_sum as f32 / flat_samples as f32 }
}

/// Filtro bilateral rápido 3×3 preservador de bordes: aplana ruido ISO sin difuminar letras.
fn apply_edge_preserving_denoise(img: &RgbImage, range_sigma: f32) -> RgbImage {
    let (w, h) = img.dimensions();
    if w < 3 || h < 3 { return img.clone(); }
    let mut out = img.clone();
    let inv_range = 1.0 / range_sigma.max(8.0);
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let c = img.get_pixel(x, y).0;
            let c_luma = luma_u8(c) as f32;
            let mut acc = [c[0] as f32 * 2.0, c[1] as f32 * 2.0, c[2] as f32 * 2.0];
            let mut w_sum = 2.0_f32;
            for dy in -1i32..=1 {
                for dx in -1i32..=1 {
                    if dx == 0 && dy == 0 { continue; }
                    let n = img.get_pixel((x as i32 + dx) as u32, (y as i32 + dy) as u32).0;
                    let dl = (luma_u8(n) as f32 - c_luma).abs() * inv_range;
                    let weight = 1.0 / (1.0 + dl * dl);
                    acc[0] += n[0] as f32 * weight; acc[1] += n[1] as f32 * weight; acc[2] += n[2] as f32 * weight;
                    w_sum += weight;
                }
            }
            out.put_pixel(x, y, Rgb([
                (acc[0] / w_sum).round().clamp(0.0, 255.0) as u8,
                (acc[1] / w_sum).round().clamp(0.0, 255.0) as u8,
                (acc[2] / w_sum).round().clamp(0.0, 255.0) as u8,
            ]));
        }
    }
    out
}

/// Binarización adaptativa local tipo Bradley (imagen integral): letras negras nítidas sobre blanco puro.
fn adaptive_binarize_document(img: &RgbImage) -> RgbImage {
    let (w, h) = img.dimensions();
    let radius = ((w.min(h) / 20) as i32).clamp(10, 48);
    let luma_img: Vec<u8> = img.pixels().map(|p| luma_u8(p.0)).collect();
    let integral = build_integral_u8(&luma_img, w, h);

    let mut out = RgbImage::new(w, h);
    for y in 0..h {
        for x in 0..w {
            let idx = (y * w + x) as usize;
            let val = luma_img[idx] as f32;
            let local_mean = box_mean(&integral, w, h, x, y, radius);
            // Umbral adaptativo con margen del 12 % para tolerar sombras y papel manchado
            let is_ink = val < local_mean * 0.88 && val < 215.0;
            let tone = if is_ink { 18u8 } else { 255u8 };
            out.put_pixel(x, y, Rgb([tone, tone, tone]));
        }
    }
    out
}

/// Escala de grises limpia con compensación de sombras y contraste legible.
fn enhance_grayscale_document(img: &RgbImage) -> RgbImage {
    let cleaned = enhance_color_document(img, false);
    let (w, h) = cleaned.dimensions();
    let mut out = RgbImage::new(w, h);
    for y in 0..h {
        for x in 0..w {
            let g = luma_u8(cleaned.get_pixel(x, y).0);
            out.put_pixel(x, y, Rgb([g, g, g]));
        }
    }
    out
}

/// Máscara de enfoque acotada (`Unsharp Mask` con umbral de ruido) para lentes viejas o borrosas.
fn apply_clamped_unsharp_mask(img: &RgbImage, amount: f32, noise_threshold: i32) -> RgbImage {
    let (w, h) = img.dimensions();
    if w < 3 || h < 3 {
        return img.clone();
    }
    let mut out = img.clone();
    for y in 1..(h - 1) {
        for x in 1..(w - 1) {
            let c = img.get_pixel(x, y).0;
            let u = img.get_pixel(x, y - 1).0;
            let d = img.get_pixel(x, y + 1).0;
            let l = img.get_pixel(x - 1, y).0;
            let r = img.get_pixel(x + 1, y).0;
            let mut dst = [0u8; 3];
            for ch in 0..3 {
                let blur = (c[ch] as i32 * 4 + u[ch] as i32 + d[ch] as i32 + l[ch] as i32 + r[ch] as i32) / 8;
                let diff = c[ch] as i32 - blur;
                let val = if diff.abs() >= noise_threshold {
                    (c[ch] as f32 + diff as f32 * amount).round().clamp(0.0, 255.0) as u8
                } else {
                    c[ch]
                };
                dst[ch] = val;
            }
            out.put_pixel(x, y, Rgb(dst));
        }
    }
    out
}

fn build_integral_channel(img: &RgbImage, ch: usize) -> Vec<u64> {
    let (w, h) = img.dimensions();
    let stride = (w + 1) as usize;
    let mut integral = vec![0u64; stride * (h + 1) as usize];
    for y in 0..h {
        let mut row_sum = 0u64;
        for x in 0..w {
            row_sum += img.get_pixel(x, y).0[ch] as u64;
            let idx = (y as usize + 1) * stride + (x as usize + 1);
            let above = (y as usize) * stride + (x as usize + 1);
            integral[idx] = integral[above] + row_sum;
        }
    }
    integral
}

fn build_integral_u8(data: &[u8], w: u32, h: u32) -> Vec<u64> {
    let stride = (w + 1) as usize;
    let mut integral = vec![0u64; stride * (h + 1) as usize];
    for y in 0..h {
        let mut row_sum = 0u64;
        for x in 0..w {
            row_sum += data[(y * w + x) as usize] as u64;
            let idx = (y as usize + 1) * stride + (x as usize + 1);
            let above = (y as usize) * stride + (x as usize + 1);
            integral[idx] = integral[above] + row_sum;
        }
    }
    integral
}

#[inline]
fn box_mean(integral: &[u64], w: u32, h: u32, x: u32, y: u32, radius: i32) -> f32 {
    let stride = (w + 1) as usize;
    let x0 = (x as i32 - radius).max(0) as usize;
    let y0 = (y as i32 - radius).max(0) as usize;
    let x1 = ((x as i32 + radius + 1).min(w as i32)) as usize;
    let y1 = ((y as i32 + radius + 1).min(h as i32)) as usize;
    let area = ((x1 - x0) * (y1 - y0)).max(1) as f32;
    let sum = integral[y1 * stride + x1] + integral[y0 * stride + x0]
        - integral[y0 * stride + x1]
        - integral[y1 * stride + x0];
    sum as f32 / area
}

fn percentile_from_hist(hist: &[u32; 256], total: u64, pct: f64) -> u8 {
    let target = ((total as f64) * pct).round() as u64;
    let mut acc = 0u64;
    for (v, &c) in hist.iter().enumerate() {
        acc += c as u64;
        if acc >= target {
            return v as u8;
        }
    }
    255
}

#[inline]
fn luma_u8(rgb: [u8; 3]) -> u8 {
    ((rgb[0] as u32 * 77 + rgb[1] as u32 * 150 + rgb[2] as u32 * 29) >> 8) as u8
}
