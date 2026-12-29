//! Constructor de documentos PDF estándar (PDF 1.4) desde páginas escaneadas JPEG
//! y generador dedicado de «Modo Cédula / ID» (frente y reverso centrados en una sola hoja A4).

use crate::error::{ScanError, ScanResult};
use image::ImageReader;
use lopdf::content::{Content, Operation};
use lopdf::{dictionary, Document, Object, ObjectId, Stream};
use std::io::Cursor;

/// Ancho estándar de página A4 en puntos PDF (72 pt/pulgada ≈ 210 mm).
pub const A4_WIDTH_PT: f32 = 595.28;
/// Alto estándar de página A4 en puntos PDF (72 pt/pulgada ≈ 297 mm).
pub const A4_HEIGHT_PT: f32 = 841.89;
/// Límite defensivo de páginas por PDF generado para evitar agotar almacenamiento/RAM.
pub const MAX_BUILD_PAGES: usize = 80;

/// Genera un PDF multipágina A4 válido a partir de páginas codificadas en JPEG.
/// Cada página se centra manteniendo su proporción real sin deformaciones.
pub fn build_pdf_from_jpegs(jpeg_pages: &[Vec<u8>]) -> ScanResult<Vec<u8>> {
    if jpeg_pages.is_empty() {
        return Err(ScanError::SinPaginas(
            "Agrega al menos una página escaneada antes de generar el PDF.".to_string(),
        ));
    }
    if jpeg_pages.len() > MAX_BUILD_PAGES {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "El límite seguro es de {MAX_BUILD_PAGES} páginas por documento PDF."
        )));
    }

    let mut doc = Document::with_version("1.4");
    let pages_id = doc.new_object_id();
    let mut page_ids: Vec<ObjectId> = Vec::with_capacity(jpeg_pages.len());

    for (idx, jpeg_bytes) in jpeg_pages.iter().enumerate() {
        let (img_w, img_h) = read_jpeg_dimensions(jpeg_bytes, idx + 1)?;
        let img_id = add_jpeg_xobject(&mut doc, jpeg_bytes, img_w, img_h);

        let margin = 18.0_f32;
        let max_w = A4_WIDTH_PT - margin * 2.0;
        let max_h = A4_HEIGHT_PT - margin * 2.0;
        let scale = (max_w / img_w as f32).min(max_h / img_h as f32);
        let draw_w = img_w as f32 * scale;
        let draw_h = img_h as f32 * scale;
        let x = (A4_WIDTH_PT - draw_w) * 0.5;
        let y = (A4_HEIGHT_PT - draw_h) * 0.5;

        let content = Content {
            operations: vec![
                Operation::new("q", vec![]),
                Operation::new(
                    "cm",
                    vec![draw_w.into(), 0.into(), 0.into(), draw_h.into(), x.into(), y.into()],
                ),
                Operation::new("Do", vec![Object::Name(b"Im0".to_vec())]),
                Operation::new("Q", vec![]),
            ],
        };
        let encoded_content = content.encode().map_err(|e| {
            ScanError::ErrorCodificacion(format!("No se pudo codificar la página {}: {e}", idx + 1))
        })?;
        let content_id = doc.add_object(Stream::new(dictionary! {}, encoded_content));
        let resources_id = doc.add_object(dictionary! {
            "XObject" => dictionary! { "Im0" => img_id },
        });
        let page_id = doc.add_object(dictionary! {
            "Type" => "Page",
            "Parent" => pages_id,
            "Contents" => content_id,
            "Resources" => resources_id,
            "MediaBox" => vec![0.into(), 0.into(), A4_WIDTH_PT.into(), A4_HEIGHT_PT.into()],
        });
        page_ids.push(page_id);
    }

    finalize_pdf_catalog(&mut doc, pages_id, page_ids)
}

/// Genera una hoja A4 única en «Modo Cédula / Documento de Identidad» colocando el frente arriba
/// y el reverso abajo, centrados y proporcionados para impresión o trámites oficiales.
pub fn build_id_card_pdf(front_jpeg: &[u8], back_jpeg: &[u8]) -> ScanResult<Vec<u8>> {
    let (fw, fh) = read_jpeg_dimensions(front_jpeg, 1)?;
    let (bw, bh) = read_jpeg_dimensions(back_jpeg, 2)?;

    let mut doc = Document::with_version("1.4");
    let pages_id = doc.new_object_id();
    let front_id = add_jpeg_xobject(&mut doc, front_jpeg, fw, fh);
    let back_id = add_jpeg_xobject(&mut doc, back_jpeg, bw, bh);

    // Cada cara ocupa una caja segura centrada de máx. 420×270 pt (proporción tarjeta ID ampliada legible)
    let box_w = 420.0_f32;
    let box_h = 270.0_f32;

    let f_scale = (box_w / fw as f32).min(box_h / fh as f32);
    let f_dw = fw as f32 * f_scale;
    let f_dh = fh as f32 * f_scale;
    let f_x = (A4_WIDTH_PT - f_dw) * 0.5;
    let f_y = A4_HEIGHT_PT * 0.54 + (box_h - f_dh) * 0.5;

    let b_scale = (box_w / bw as f32).min(box_h / bh as f32);
    let b_dw = bw as f32 * b_scale;
    let b_dh = bh as f32 * b_scale;
    let b_x = (A4_WIDTH_PT - b_dw) * 0.5;
    let b_y = A4_HEIGHT_PT * 0.14 + (box_h - b_dh) * 0.5;

    let content = Content {
        operations: vec![
            Operation::new("q", vec![]),
            Operation::new(
                "cm",
                vec![f_dw.into(), 0.into(), 0.into(), f_dh.into(), f_x.into(), f_y.into()],
            ),
            Operation::new("Do", vec![Object::Name(b"ImFront".to_vec())]),
            Operation::new("Q", vec![]),
            Operation::new("q", vec![]),
            Operation::new(
                "cm",
                vec![b_dw.into(), 0.into(), 0.into(), b_dh.into(), b_x.into(), b_y.into()],
            ),
            Operation::new("Do", vec![Object::Name(b"ImBack".to_vec())]),
            Operation::new("Q", vec![]),
        ],
    };
    let encoded_content = content
        .encode()
        .map_err(|e| ScanError::ErrorCodificacion(format!("No se pudo armar la hoja de cédula: {e}")))?;
    let content_id = doc.add_object(Stream::new(dictionary! {}, encoded_content));
    let resources_id = doc.add_object(dictionary! {
        "XObject" => dictionary! {
            "ImFront" => front_id,
            "ImBack" => back_id,
        },
    });
    let page_id = doc.add_object(dictionary! {
        "Type" => "Page",
        "Parent" => pages_id,
        "Contents" => content_id,
        "Resources" => resources_id,
        "MediaBox" => vec![0.into(), 0.into(), A4_WIDTH_PT.into(), A4_HEIGHT_PT.into()],
    });

    finalize_pdf_catalog(&mut doc, pages_id, vec![page_id])
}

fn add_jpeg_xobject(doc: &mut Document, jpeg_bytes: &[u8], width: u32, height: u32) -> ObjectId {
    let color_space = crate::pdf_page_geom::detect_jpeg_color_space(jpeg_bytes);
    let mut stream = Stream::new(
        dictionary! {
            "Type" => "XObject",
            "Subtype" => "Image",
            "Width" => width as i64,
            "Height" => height as i64,
            "ColorSpace" => color_space,
            "BitsPerComponent" => 8,
            "Filter" => "DCTDecode",
        },
        jpeg_bytes.to_vec(),
    );
    stream.allows_compression = false;
    doc.add_object(stream)
}

fn finalize_pdf_catalog(doc: &mut Document, pages_id: ObjectId, page_ids: Vec<ObjectId>) -> ScanResult<Vec<u8>> {
    let kids: Vec<Object> = page_ids.iter().map(|&id| Object::Reference(id)).collect();
    doc.objects.insert(
        pages_id,
        Object::Dictionary(dictionary! {
            "Type" => "Pages",
            "Kids" => kids,
            "Count" => page_ids.len() as i64,
        }),
    );
    let catalog_id = doc.add_object(dictionary! {
        "Type" => "Catalog",
        "Pages" => pages_id,
    });
    doc.trailer.set("Root", catalog_id);
    doc.compress();

    let mut out = Vec::new();
    doc.save_to(&mut out)
        .map_err(|e| ScanError::ErrorCodificacion(format!("No se pudo guardar el PDF generado: {e}")))?;
    Ok(out)
}

fn read_jpeg_dimensions(bytes: &[u8], page_num: usize) -> ScanResult<(u32, u32)> {
    if bytes.len() < 4 || bytes[0] != 0xFF || bytes[1] != 0xD8 {
        return Err(ScanError::ImagenCorrupta(format!(
            "La página {page_num} no tiene una cabecera JPEG válida."
        )));
    }
    let reader = ImageReader::new(Cursor::new(bytes))
        .with_guessed_format()
        .map_err(|e| ScanError::ImagenCorrupta(format!("Error leyendo página {page_num}: {e}")))?;
    let (w, h) = reader
        .into_dimensions()
        .map_err(|e| ScanError::ImagenCorrupta(format!("Dimensiones inválidas en página {page_num}: {e}")))?;
    if w < 8 || h < 8 {
        return Err(ScanError::ImagenCorrupta(format!(
            "La página {page_num} es demasiado pequeña ({w}×{h})."
        )));
    }
    Ok((w, h))
}
