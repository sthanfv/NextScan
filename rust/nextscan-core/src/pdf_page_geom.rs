//! Utilidades geométricas e ISO 32000 compartidas por el motor PDF en Rust:
//! - Resolución heredada de `/MediaBox`, `/CropBox` y `/Rotate` (`0°`, `90°`, `180°`, `270°`).
//! - Transformación exacta entre el espacio visual derecho (`[0..visual_w, 0..visual_h]`) y el
//!   espacio de usuario de la página PDF.
//! - Aislamiento de flujos existentes con pares `q` / `Q` antes de anexar capas vectoriales.
//! - Detección del espacio de color real de streams JPEG mediante marcadores SOF.

use crate::error::{ScanError, ScanResult};
use crate::pdf_builder::{A4_HEIGHT_PT, A4_WIDTH_PT};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};

/// Geometría visual efectiva de una página PDF considerando `/MediaBox`, `/CropBox` y `/Rotate`.
#[derive(Debug, Clone, Copy, PartialEq)]
pub(crate) struct PageVisualGeom {
    /// Caja visible efectiva `(x0, y0, x1, y1)` en espacio de usuario PDF (ordenada `x0 < x1`, `y0 < y1`).
    pub crop_box: (f32, f32, f32, f32),
    /// Rotación normalizada de la página en sentido horario (`0`, `90`, `180` o `270`).
    pub rotate_deg: i32,
    /// Ancho visual efectivo en puntos PDF tal como lo ve el usuario en pantalla.
    pub visual_w: f32,
    /// Alto visual efectivo en puntos PDF tal como lo ve el usuario en pantalla.
    pub visual_h: f32,
}

impl PageVisualGeom {
    /// Matriz PDF `cm` (`[a, b, c, d, e, f]`) que mapea coordenadas visuales derechas
    /// `(vx in [0..visual_w], vy in [0..visual_h], origen abajo-izquierda)` al espacio PDF de la página.
    pub fn visual_to_pdf_cm(&self) -> [f32; 6] {
        let (cx0, cy0, cx1, cy1) = self.crop_box;
        match self.rotate_deg {
            90 => [0.0, 1.0, -1.0, 0.0, cx1, cy0],
            180 => [-1.0, 0.0, 0.0, -1.0, cx1, cy1],
            270 => [0.0, -1.0, 1.0, 0.0, cx0, cy1],
            _ => [1.0, 0.0, 0.0, 1.0, cx0, cy0],
        }
    }

    /// Transforma un punto del espacio visual derecho `(vx, vy)` al espacio PDF de la página.
    pub fn visual_to_pdf_point(&self, vx: f32, vy: f32) -> (f32, f32) {
        let [a, b, c, d, e, f] = self.visual_to_pdf_cm();
        (a * vx + c * vy + e, b * vx + d * vy + f)
    }

    /// Transforma un punto del espacio PDF `(px, py)` al espacio visual derecho `(vx, vy)`.
    pub fn pdf_to_visual_point(&self, px: f32, py: f32) -> (f32, f32) {
        let (cx0, cy0, cx1, cy1) = self.crop_box;
        match self.rotate_deg {
            90 => (py - cy0, cx1 - px),
            180 => (cx1 - px, cy1 - py),
            270 => (cy1 - py, px - cx0),
            _ => (px - cx0, py - cy0),
        }
    }

    /// Convierte un rectángulo visual `(vx0, vy0, vx1, vy1)` en su caja envolvente (AABB) en espacio PDF.
    pub fn visual_rect_to_pdf_aabb(&self, vx0: f32, vy0: f32, vx1: f32, vy1: f32) -> (f32, f32, f32, f32) {
        let corners = [
            self.visual_to_pdf_point(vx0, vy0),
            self.visual_to_pdf_point(vx1, vy0),
            self.visual_to_pdf_point(vx0, vy1),
            self.visual_to_pdf_point(vx1, vy1),
        ];
        let min_x = corners.iter().map(|c| c.0).fold(f32::MAX, f32::min);
        let min_y = corners.iter().map(|c| c.1).fold(f32::MAX, f32::min);
        let max_x = corners.iter().map(|c| c.0).fold(f32::MIN, f32::max);
        let max_y = corners.iter().map(|c| c.1).fold(f32::MIN, f32::max);
        (min_x, min_y, max_x, max_y)
    }

    /// Crea la operación PDF `cm` para entrar al espacio visual derecho dentro de un bloque `q..Q`.
    pub fn visual_cm_op(&self) -> lopdf::content::Operation {
        let [a, b, c, d, e, f] = self.visual_to_pdf_cm();
        lopdf::content::Operation::new("cm", vec![a.into(), b.into(), c.into(), d.into(), e.into(), f.into()])
    }
}

/// Resuelve `/MediaBox`, `/CropBox` y `/Rotate` heredados a lo largo de la cadena `/Parent`
/// y devuelve la geometría visual efectiva de la página.
pub(crate) fn resolve_page_visual_geom(doc: &Document, page_id: ObjectId) -> PageVisualGeom {
    let mut media_box: Option<(f32, f32, f32, f32)> = None;
    let mut crop_box: Option<(f32, f32, f32, f32)> = None;
    let mut rotate: Option<i32> = None;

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
        if media_box.is_none() {
            media_box = read_box_from_dict(doc, dict, b"MediaBox");
        }
        if crop_box.is_none() {
            crop_box = read_box_from_dict(doc, dict, b"CropBox");
        }
        if rotate.is_none() {
            if let Ok(rot_obj) = dict.get(b"Rotate") {
                let resolved = match rot_obj {
                    Object::Reference(r) => doc.get_object(*r).ok(),
                    other => Some(other),
                };
                if let Some(deg) = resolved.and_then(|o| o.as_i64().ok()) {
                    rotate = Some(((deg as i32) % 360 + 360) % 360);
                }
            }
        }
        if media_box.is_some() && crop_box.is_some() && rotate.is_some() {
            break;
        }
        cursor = dict.get(b"Parent").ok().and_then(|o| o.as_reference().ok());
    }

    let mb = normalize_box(media_box.unwrap_or((0.0, 0.0, A4_WIDTH_PT, A4_HEIGHT_PT)));
    let eff_crop = match crop_box.map(normalize_box) {
        Some(cb) => {
            let x0 = cb.0.max(mb.0);
            let y0 = cb.1.max(mb.1);
            let x1 = cb.2.min(mb.2);
            let y1 = cb.3.min(mb.3);
            if x1 - x0 >= 16.0 && y1 - y0 >= 16.0 { (x0, y0, x1, y1) } else { mb }
        }
        None => mb,
    };

    let rot_norm = match rotate.unwrap_or(0) {
        90 | 180 | 270 => rotate.unwrap_or(0),
        _ => 0,
    };
    let raw_w = (eff_crop.2 - eff_crop.0).max(72.0);
    let raw_h = (eff_crop.3 - eff_crop.1).max(72.0);
    let (visual_w, visual_h) = if rot_norm == 90 || rot_norm == 270 {
        (raw_h, raw_w)
    } else {
        (raw_w, raw_h)
    };

    PageVisualGeom {
        crop_box: eff_crop,
        rotate_deg: rot_norm,
        visual_w,
        visual_h,
    }
}

fn read_box_from_dict(doc: &Document, dict: &lopdf::Dictionary, key: &[u8]) -> Option<(f32, f32, f32, f32)> {
    let obj = dict.get(key).ok()?;
    let resolved = match obj {
        Object::Reference(r) => doc.get_object(*r).ok()?,
        other => other,
    };
    let Object::Array(arr) = resolved else {
        return None;
    };
    if arr.len() != 4 {
        return None;
    }
    let nums: Vec<f32> = arr
        .iter()
        .filter_map(|item| match item {
            Object::Real(v) if v.is_finite() => Some(*v),
            Object::Integer(v) => Some(*v as f32),
            _ => None,
        })
        .collect();
    if nums.len() == 4 { Some((nums[0], nums[1], nums[2], nums[3])) } else { None }
}

fn normalize_box((x0, y0, x1, y1): (f32, f32, f32, f32)) -> (f32, f32, f32, f32) {
    (x0.min(x1), y0.min(y1), x0.max(x1), y0.max(y1))
}

/// Anexa `overlay_id` a `/Contents` de la página envolviendo los flujos previos existentes entre
/// `q` y `Q` para impedir que matrices `cm` o máscaras de recorte sin cerrar afecten a la nueva capa.
pub(crate) fn append_isolated_overlay_stream(
    doc: &mut Document,
    page_id: ObjectId,
    overlay_id: ObjectId,
) -> ScanResult<()> {
    let existing = doc
        .get_dictionary(page_id)
        .map_err(|_| ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))?
        .get(b"Contents")
        .ok()
        .cloned();

    let prev_items: Vec<Object> = match existing {
        None => Vec::new(),
        Some(Object::Reference(r)) => match doc.get_object(r).cloned() {
            Ok(Object::Array(arr)) => arr,
            _ => vec![Object::Reference(r)],
        },
        Some(Object::Array(arr)) => arr,
        Some(other) => vec![other],
    };

    let new_contents = if prev_items.is_empty() {
        Object::Reference(overlay_id)
    } else {
        let q_open = doc.add_object(Stream::new(dictionary! {}, b"q\n".to_vec()));
        let q_close = doc.add_object(Stream::new(dictionary! {}, b"\nQ\n".to_vec()));
        let mut combined = Vec::with_capacity(prev_items.len() + 3);
        combined.push(Object::Reference(q_open));
        combined.extend(prev_items);
        combined.push(Object::Reference(q_close));
        combined.push(Object::Reference(overlay_id));
        Object::Array(combined)
    };

    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(page_id) {
        page_dict.set("Contents", new_contents);
        Ok(())
    } else {
        Err(ScanError::PdfCorrupto("No se pudo actualizar el contenido de la página.".to_string()))
    }
}

/// Inspecciona los marcadores SOF de un stream JPEG para determinar el espacio de color PDF real.
pub(crate) fn detect_jpeg_color_space(jpeg_bytes: &[u8]) -> &'static str {
    if jpeg_bytes.len() < 12 || jpeg_bytes[0] != 0xFF || jpeg_bytes[1] != 0xD8 {
        return "DeviceRGB";
    }
    let mut i = 2_usize;
    while i + 3 < jpeg_bytes.len() {
        if jpeg_bytes[i] != 0xFF {
            i += 1;
            continue;
        }
        while i < jpeg_bytes.len() && jpeg_bytes[i] == 0xFF {
            i += 1;
        }
        if i >= jpeg_bytes.len() {
            break;
        }
        let marker = jpeg_bytes[i];
        i += 1;
        if marker == 0xD9 || marker == 0xDA {
            break;
        }
        if matches!(marker, 0x01 | 0xD0..=0xD7) {
            continue;
        }
        if i + 1 >= jpeg_bytes.len() {
            break;
        }
        let seg_len = u16::from_be_bytes([jpeg_bytes[i], jpeg_bytes[i + 1]]) as usize;
        if seg_len < 2 || i + seg_len > jpeg_bytes.len() {
            break;
        }
        let is_sof = matches!(marker, 0xC0..=0xC3 | 0xC5..=0xC7 | 0xC9..=0xCB | 0xCD..=0xCF);
        if is_sof && seg_len >= 8 && i + 7 < jpeg_bytes.len() {
            let components = jpeg_bytes[i + 7];
            return match components {
                1 => "DeviceGray",
                4 => "DeviceCMYK",
                _ => "DeviceRGB",
            };
        }
        i += seg_len;
    }
    "DeviceRGB"
}

/// Normaliza un ángulo de rotación en grados horarios (`rotationDeg`) a un valor finito en `(-360, 360)`.
pub(crate) fn normalize_overlay_rotation_deg(raw_deg: f32) -> f32 {
    if raw_deg.is_finite() { raw_deg % 360.0 } else { 0.0 }
}

/// Construye la operación PDF `cm` que rota en sentido horario `rotation_deg` grados alrededor del punto `(cx, cy)`.
pub(crate) fn centered_rotation_cm_op(cx: f32, cy: f32, rotation_deg: f32) -> lopdf::content::Operation {
    let rad = (-rotation_deg).to_radians();
    let (c, s) = (rad.cos(), rad.sin());
    lopdf::content::Operation::new("cm", vec![c.into(), s.into(), (-s).into(), c.into(), cx.into(), cy.into()])
}

