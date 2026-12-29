//! Editor estructural real de archivos PDF en Rust (`lopdf`):
//! permite inspeccionar, unir, reordenar, rotar, dividir y limpiar metadatos
//! **sin rasterizar ni perder calidad** en páginas vectoriales existentes.

use crate::error::{ScanError, ScanResult};
use lopdf::{dictionary, Document, Object, ObjectId};
use std::collections::{BTreeMap, HashMap};

/// Límite defensivo de tamaño de entrada PDF (45 MB) para evitar agotar la RAM en móviles.
pub const MAX_PDF_INPUT_BYTES: usize = 45 * 1024 * 1024;
/// Límite máximo de PDFs simultáneos al unir en una sola operación.
pub const MAX_MERGE_FILES: usize = 12;
/// Tope acumulado total al unir múltiples PDFs (90 MB) para evitar OOM.
pub const MAX_MERGE_TOTAL_BYTES: usize = 90 * 1024 * 1024;
/// Tope máximo de páginas permitidas en una operación de reordenamiento o duplicado.
pub const MAX_TRANSFORM_PAGES: usize = 300;

/// Instrucción de página para reordenar, duplicar, eliminar o rotar páginas de un PDF.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct PageTransformSpec {
    /// Número de página origen (1-indexado).
    pub source_page_1based: u32,
    /// Rotación adicional en grados (`0`, `90`, `180`, `270`).
    pub extra_rotation_deg: i32,
}

/// Valida la cabecera `%PDF-` y devuelve la cantidad exacta de páginas del documento.
pub fn inspect_pdf_page_count(pdf_bytes: &[u8]) -> ScanResult<u32> {
    let doc = load_pdf_checked(pdf_bytes, "documento")?;
    Ok(doc.get_pages().len() as u32)
}

/// Une múltiples archivos PDF reales en orden secuencial preservando su estructura vectorial.
pub fn merge_pdfs(pdf_list: &[Vec<u8>]) -> ScanResult<Vec<u8>> {
    if pdf_list.len() < 2 {
        return Err(ScanError::SinPaginas(
            "Selecciona al menos 2 archivos PDF para poder unirlos.".to_string(),
        ));
    }
    if pdf_list.len() > MAX_MERGE_FILES {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "Puedes unir hasta {MAX_MERGE_FILES} archivos PDF a la vez."
        )));
    }
    let total_bytes: usize = pdf_list.iter().fold(0usize, |acc, b| acc.saturating_add(b.len()));
    if total_bytes > MAX_MERGE_TOTAL_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(
            "La suma de los PDFs seleccionados supera el límite seguro de 90 MB.".to_string(),
        ));
    }

    let mut merged = Document::with_version("1.5");
    let pages_root_id = merged.new_object_id();
    let mut next_id: u32 = pages_root_id.0 + 1;
    let mut all_page_ids: Vec<ObjectId> = Vec::new();

    for (idx, bytes) in pdf_list.iter().enumerate() {
        let src = load_pdf_checked(bytes, &format!("PDF #{}", idx + 1))?;
        let src_pages = src.get_pages();
        if src_pages.is_empty() {
            return Err(ScanError::SinPaginas(format!(
                "El archivo PDF #{} no contiene páginas válidas.",
                idx + 1
            )));
        }

        // Renumera todos los objetos del documento origen para evitar colisiones de ID
        let mut id_map: HashMap<ObjectId, ObjectId> = HashMap::with_capacity(src.objects.len());
        let mut old_ids: Vec<ObjectId> = src.objects.keys().copied().collect();
        old_ids.sort_unstable();
        for old_id in old_ids {
            id_map.insert(old_id, (next_id, 0));
            next_id += 1;
        }

        // Hereda MediaBox/Resources desde nodos Pages padres antes de reasignar Parent
        let inherited_props = collect_inherited_page_props(&src, &src_pages);

        for (old_id, mut obj) in src.objects {
            remap_object_references(&mut obj, &id_map);
            if let Some(&new_id) = id_map.get(&old_id) {
                merged.objects.insert(new_id, obj);
            }
        }

        for (_, old_page_id) in src_pages {
            if let Some(&new_page_id) = id_map.get(&old_page_id) {
                if let Ok(Object::Dictionary(page_dict)) = merged.get_object_mut(new_page_id) {
                    page_dict.set("Parent", Object::Reference(pages_root_id));
                    if let Some(props) = inherited_props.get(&old_page_id) {
                        apply_inherited_props(page_dict, props, Some(&id_map));
                    }
                }
                all_page_ids.push(new_page_id);
            }
        }
    }

    if all_page_ids.is_empty() {
        return Err(ScanError::SinPaginas("No se encontraron páginas al unir los PDFs.".to_string()));
    }

    let kids: Vec<Object> = all_page_ids.iter().map(|&id| Object::Reference(id)).collect();
    merged.objects.insert(
        pages_root_id,
        Object::Dictionary(dictionary! {
            "Type" => "Pages",
            "Kids" => kids,
            "Count" => all_page_ids.len() as i64,
        }),
    );
    let catalog_id = (next_id, 0);
    merged.objects.insert(
        catalog_id,
        Object::Dictionary(dictionary! {
            "Type" => "Catalog",
            "Pages" => pages_root_id,
        }),
    );
    merged.max_id = catalog_id.0;
    merged.trailer.set("Root", catalog_id);
    merged.prune_objects();
    save_pdf_bytes(&mut merged)
}

/// Reordena, duplica, elimina páginas y aplica rotaciones (`0/90/180/270°`) en un PDF real.
pub fn reorder_and_transform_pdf(pdf_bytes: &[u8], specs: &[PageTransformSpec]) -> ScanResult<Vec<u8>> {
    if specs.is_empty() {
        return Err(ScanError::SinPaginas(
            "El documento debe conservar al menos una página.".to_string(),
        ));
    }
    if specs.len() > MAX_TRANSFORM_PAGES {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "El documento editado supera el límite seguro de {MAX_TRANSFORM_PAGES} páginas."
        )));
    }
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    let pages_map = doc.get_pages();
    let total = pages_map.len() as u32;
    if total == 0 {
        return Err(ScanError::SinPaginas("El PDF no contiene páginas.".to_string()));
    }

    for spec in specs {
        if spec.source_page_1based == 0 || spec.source_page_1based > total {
            return Err(ScanError::PaginaFueraDeRango(format!(
                "La página {} está fuera de rango (el PDF tiene {total} páginas).",
                spec.source_page_1based
            )));
        }
    }

    let inherited_props = collect_inherited_page_props(&doc, &pages_map);
    let new_pages_root_id = doc.new_object_id();
    let mut new_kids: Vec<Object> = Vec::with_capacity(specs.len());

    for spec in specs {
        let orig_id = pages_map.get(&spec.source_page_1based).copied().ok_or_else(|| {
            ScanError::PaginaFueraDeRango(format!("No se encontró la página {}.", spec.source_page_1based))
        })?;
        let orig_dict = doc
            .get_dictionary(orig_id)
            .map_err(|_| ScanError::PdfCorrupto("Diccionario de página inválido.".to_string()))?
            .clone();

        let mut cloned_dict = orig_dict;
        cloned_dict.set("Parent", Object::Reference(new_pages_root_id));
        if let Some(props) = inherited_props.get(&orig_id) {
            apply_inherited_props(&mut cloned_dict, props, None);
        }
        let current_rot = cloned_dict
            .get(b"Rotate")
            .ok()
            .and_then(|o| o.as_i64().ok())
            .unwrap_or(0) as i32;
        let normalized_extra = ((spec.extra_rotation_deg % 360) + 360) % 360;
        let final_rot = (current_rot + normalized_extra).rem_euclid(360);
        if final_rot != 0 || cloned_dict.has(b"Rotate") {
            cloned_dict.set("Rotate", final_rot as i64);
        }

        let cloned_page_id = doc.add_object(Object::Dictionary(cloned_dict));
        new_kids.push(Object::Reference(cloned_page_id));
    }

    doc.objects.insert(
        new_pages_root_id,
        Object::Dictionary(dictionary! {
            "Type" => "Pages",
            "Kids" => new_kids.clone(),
            "Count" => new_kids.len() as i64,
        }),
    );

    if let Ok(catalog_id) = doc.trailer.get(b"Root").and_then(Object::as_reference) {
        if let Ok(Object::Dictionary(cat_dict)) = doc.get_object_mut(catalog_id) {
            cat_dict.set("Pages", Object::Reference(new_pages_root_id));
        }
    }
    doc.prune_objects();
    save_pdf_bytes(&mut doc)
}

/// Extrae un rango inclusivo `[from_page_1based..=to_page_1based]` en un nuevo PDF limpio.
pub fn split_pdf_range(pdf_bytes: &[u8], from_page_1based: u32, to_page_1based: u32) -> ScanResult<Vec<u8>> {
    if from_page_1based == 0 || to_page_1based < from_page_1based {
        return Err(ScanError::PaginaFueraDeRango(
            "El rango de páginas indicado no es válido.".to_string(),
        ));
    }
    let specs: Vec<PageTransformSpec> = (from_page_1based..=to_page_1based)
        .map(|p| PageTransformSpec {
            source_page_1based: p,
            extra_rotation_deg: 0,
        })
        .collect();
    reorder_and_transform_pdf(pdf_bytes, &specs)
}

/// Elimina metadatos ocultos (`/Info` en trailer y `/Metadata` XMP en catálogo) sin tocar el contenido.
pub fn strip_pdf_metadata(pdf_bytes: &[u8]) -> ScanResult<Vec<u8>> {
    let mut doc = load_pdf_checked(pdf_bytes, "documento")?;
    doc.trailer.remove(b"Info");
    if let Ok(catalog_id) = doc.trailer.get(b"Root").and_then(Object::as_reference) {
        if let Ok(Object::Dictionary(cat_dict)) = doc.get_object_mut(catalog_id) {
            cat_dict.remove(b"Metadata");
        }
    }
    doc.prune_objects();
    save_pdf_bytes(&mut doc)
}

pub(crate) fn load_pdf_checked(pdf_bytes: &[u8], label: &str) -> ScanResult<Document> {
    if pdf_bytes.len() > MAX_PDF_INPUT_BYTES {
        return Err(ScanError::LimiteMemoriaExcedido(format!(
            "El {label} supera el límite seguro de 45 MB."
        )));
    }
    let header_ok = pdf_bytes
        .windows(5)
        .take(1024)
        .any(|w| w == b"%PDF-");
    if !header_ok {
        return Err(ScanError::PdfCorrupto(format!(
            "El {label} no tiene una cabecera PDF válida."
        )));
    }
    let doc = Document::load_mem(pdf_bytes).map_err(|_| {
        ScanError::PdfCorrupto(format!(
            "No se pudo abrir el {label}: puede estar dañado o protegido con contraseña."
        ))
    })?;
    if doc.is_encrypted() {
        return Err(ScanError::PdfCorrupto(format!(
            "El {label} está protegido con contraseña; desbloquéalo antes de editarlo."
        )));
    }
    Ok(doc)
}

struct InheritedPageProps {
    media_box: Option<Object>,
    crop_box: Option<Object>,
    resources: Option<Object>,
    rotate: Option<Object>,
}

fn apply_inherited_props(
    page_dict: &mut lopdf::Dictionary,
    props: &InheritedPageProps,
    id_map: Option<&HashMap<ObjectId, ObjectId>>,
) {
    let entries: [(&[u8], &str, &Option<Object>); 4] = [
        (b"MediaBox", "MediaBox", &props.media_box),
        (b"CropBox", "CropBox", &props.crop_box),
        (b"Resources", "Resources", &props.resources),
        (b"Rotate", "Rotate", &props.rotate),
    ];
    for (key_bytes, key_name, maybe_val) in entries {
        if !page_dict.has(key_bytes) {
            if let Some(val) = maybe_val {
                let mut cloned = val.clone();
                if let Some(map) = id_map {
                    remap_object_references(&mut cloned, map);
                }
                page_dict.set(key_name, cloned);
            }
        }
    }
}

fn collect_inherited_page_props(
    doc: &Document,
    pages_map: &BTreeMap<u32, ObjectId>,
) -> HashMap<ObjectId, InheritedPageProps> {
    let mut result = HashMap::new();
    for &page_id in pages_map.values() {
        let mut props = InheritedPageProps { media_box: None, crop_box: None, resources: None, rotate: None };
        let mut cursor = Some(page_id);
        let mut depth = 0;
        while let Some(curr_id) = cursor {
            if depth > 16 { break; }
            depth += 1;
            let Ok(dict) = doc.get_dictionary(curr_id) else { break; };
            if props.media_box.is_none() { props.media_box = dict.get(b"MediaBox").ok().cloned(); }
            if props.crop_box.is_none() { props.crop_box = dict.get(b"CropBox").ok().cloned(); }
            if props.resources.is_none() { props.resources = dict.get(b"Resources").ok().cloned(); }
            if props.rotate.is_none() { props.rotate = dict.get(b"Rotate").ok().cloned(); }
            if props.media_box.is_some() && props.crop_box.is_some() && props.resources.is_some() && props.rotate.is_some() {
                break;
            }
            cursor = dict.get(b"Parent").ok().and_then(|o| o.as_reference().ok());
        }
        result.insert(page_id, props);
    }
    result
}

fn remap_object_references(obj: &mut Object, map: &HashMap<ObjectId, ObjectId>) {
    match obj {
        Object::Reference(id) => {
            if let Some(&new_id) = map.get(id) {
                *id = new_id;
            }
        }
        Object::Array(items) => {
            for item in items.iter_mut() {
                remap_object_references(item, map);
            }
        }
        Object::Dictionary(dict) => {
            for (_, val) in dict.iter_mut() {
                remap_object_references(val, map);
            }
        }
        Object::Stream(stream) => {
            for (_, val) in stream.dict.iter_mut() {
                remap_object_references(val, map);
            }
        }
        _ => {}
    }
}

pub(crate) fn save_pdf_bytes(doc: &mut Document) -> ScanResult<Vec<u8>> {
    let mut out = Vec::new();
    doc.save_to(&mut out)
        .map_err(|e| ScanError::ErrorCodificacion(format!("No se pudo guardar el PDF editado: {e}")))?;
    Ok(out)
}
