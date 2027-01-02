//! Frontera JNI segura entre `com.nextscan.app.data.nativebridge.NextScanNativeBridge` y Rust.
//! Toda llamada está envuelta en `catch_unwind` y convierte errores en excepciones Java/Kotlin en español.

use crate::error::ScanError;
use crate::geometry::{DocumentQuad, NormalizedPoint};
use crate::optics::ScanFilterMode;
use crate::pdf_editor::PageTransformSpec;
use crate::{
    build_id_card_pdf, build_pdf_from_jpegs, inspect_image_optical_state, inspect_pdf_page_count,
    merge_pdfs, process_document_page, reorder_and_transform_pdf, split_pdf_range,
    stamp_signature_on_pdf, strip_pdf_metadata, PdfStampRequest,
};
use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JObjectArray, JString};
use jni::sys::{jfloat, jint, jstring};
use jni::JNIEnv;
use std::panic::{catch_unwind, AssertUnwindSafe};

fn throw_kotlin_error(env: &mut JNIEnv, message: &str) {
    let _ = env.throw_new("java/lang/IllegalStateException", message);
}

pub(crate) fn handle_result<'local, T, F>(env: &mut JNIEnv<'local>, default: T, work: F) -> T
where
    F: FnOnce(&mut JNIEnv<'local>) -> Result<T, ScanError>,
{
    match catch_unwind(AssertUnwindSafe(|| work(env))) {
        Ok(Ok(val)) => val,
        Ok(Err(err)) => {
            throw_kotlin_error(env, err.mensaje_usuario());
            default
        }
        Err(_) => {
            throw_kotlin_error(env, "Error interno inesperado en el motor nativo Rust.");
            default
        }
    }
}

/// Procesa una página (recorte homográfico + filtro «Realce Pro» + compresión JPEG).
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeProcessDocumentPage<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    input_bytes: JByteArray<'local>,
    quad_coords: JFloatArray<'local>,
    filter_mode: jint,
    max_side: jint,
    jpeg_quality: jint,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&input_bytes)
            .map_err(|_| ScanError::ImagenCorrupta("No se pudieron leer los bytes de entrada.".to_string()))?;
        let mut coords = [0.0_f32; 8];
        env.get_float_array_region(&quad_coords, 0, &mut coords)
            .map_err(|_| ScanError::EsquinasInvalidas("Se esperaban exactamente 8 coordenadas de recorte.".to_string()))?;
        let quad = DocumentQuad {
            top_left: NormalizedPoint { x: coords[0], y: coords[1] },
            top_right: NormalizedPoint { x: coords[2], y: coords[3] },
            bottom_right: NormalizedPoint { x: coords[4], y: coords[5] },
            bottom_left: NormalizedPoint { x: coords[6], y: coords[7] },
        };
        let out = process_document_page(
            &raw,
            quad,
            ScanFilterMode::from_code(filter_mode),
            max_side.clamp(640, 3200) as u32,
            jpeg_quality.clamp(45, 95) as u8,
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver la imagen procesada.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Evalúa brillo, contraste, nitidez y sugiere el cuadrilátero inicial en JSON compacto.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeInspectImageOptical<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    input_bytes: JByteArray<'local>,
) -> jstring {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&input_bytes)
            .map_err(|_| ScanError::ImagenCorrupta("No se pudieron leer los bytes de imagen.".to_string()))?;
        let (quad, quality) = inspect_image_optical_state(&raw)?;
        let escaped_advice = escape_json_str(&quality.advice_es);
        let finite = |v: f32| if v.is_finite() { v } else { 0.0 };
        let json = format!(
            "{{\"tlx\":{:.4},\"tly\":{:.4},\"trx\":{:.4},\"try\":{:.4},\"brx\":{:.4},\"bry\":{:.4},\"blx\":{:.4},\"bly\":{:.4},\"brightness\":{:.1},\"contrast\":{:.1},\"sharpness\":{:.1},\"lowLight\":{},\"hazy\":{},\"advice\":\"{}\"}}",
            finite(quad.top_left.x), finite(quad.top_left.y), finite(quad.top_right.x), finite(quad.top_right.y),
            finite(quad.bottom_right.x), finite(quad.bottom_right.y), finite(quad.bottom_left.x), finite(quad.bottom_left.y),
            finite(quality.mean_brightness), finite(quality.effective_contrast), finite(quality.sharpness_score),
            quality.is_low_light, quality.is_hazy_or_blurry, escaped_advice
        );
        let jstr = env
            .new_string(json)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo serializar el diagnóstico óptico.".to_string()))?;
        Ok(jstr.into_raw())
    })
}

/// Genera un PDF multipágina A4 desde un arreglo de páginas JPEG.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeBuildPdfFromJpegs<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pages_array: JObjectArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let pages = extract_byte_array_list(env, &pages_array)?;
        let pdf = build_pdf_from_jpegs(&pages)?;
        let arr = env
            .byte_array_from_slice(&pdf)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF generado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Genera una hoja A4 en Modo Cédula (frente y reverso centrados en 1 página).
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeBuildIdCardPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    front_jpeg: JByteArray<'local>,
    back_jpeg: JByteArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let front = env
            .convert_byte_array(&front_jpeg)
            .map_err(|_| ScanError::ImagenCorrupta("Error leyendo el frente de la cédula.".to_string()))?;
        let back = env
            .convert_byte_array(&back_jpeg)
            .map_err(|_| ScanError::ImagenCorrupta("Error leyendo el reverso de la cédula.".to_string()))?;
        let pdf = build_id_card_pdf(&front, &back)?;
        let arr = env
            .byte_array_from_slice(&pdf)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF de cédula.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Cuenta páginas reales de un archivo PDF.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeInspectPdfPageCount<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
) -> jint {
    handle_result(&mut env, -1, |env| {
        let raw = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        Ok(inspect_pdf_page_count(&raw)? as jint)
    })
}

/// Une múltiples archivos PDF reales sin rasterizar.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeMergePdfs<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdfs_array: JObjectArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let list = extract_byte_array_list(env, &pdfs_array)?;
        let merged = merge_pdfs(&list)?;
        let arr = env
            .byte_array_from_slice(&merged)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF unido.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Reordena, duplica, elimina o rota páginas de un PDF existente.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeReorderAndTransformPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_numbers: JIntArray<'local>,
    rotations_deg: JIntArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let count = env
            .get_array_length(&page_numbers)
            .map_err(|_| ScanError::PaginaFueraDeRango("Lista de páginas inválida.".to_string()))?;
        let rot_count = env
            .get_array_length(&rotations_deg)
            .map_err(|_| ScanError::PaginaFueraDeRango("Lista de rotaciones inválida.".to_string()))?;
        if count <= 0 || count != rot_count {
            return Err(ScanError::PaginaFueraDeRango(
                "Las listas de páginas y rotaciones no coinciden.".to_string(),
            ));
        }
        let mut nums = vec![0_i32; count as usize];
        let mut rots = vec![0_i32; count as usize];
        env.get_int_array_region(&page_numbers, 0, &mut nums)
            .map_err(|_| ScanError::PaginaFueraDeRango("No se pudieron leer los índices de página.".to_string()))?;
        env.get_int_array_region(&rotations_deg, 0, &mut rots)
            .map_err(|_| ScanError::PaginaFueraDeRango("No se pudieron leer las rotaciones.".to_string()))?;
        let specs: Vec<PageTransformSpec> = nums
            .into_iter()
            .zip(rots)
            .map(|(p, r)| PageTransformSpec {
                source_page_1based: p.max(0) as u32,
                extra_rotation_deg: r,
            })
            .collect();
        let edited = reorder_and_transform_pdf(&raw, &specs)?;
        let arr = env
            .byte_array_from_slice(&edited)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF editado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Extrae un rango de páginas `[fromPage..=toPage]` en un nuevo PDF.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeSplitPdfRange<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    from_page: jint,
    to_page: jint,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let out = split_pdf_range(&raw, from_page.max(0) as u32, to_page.max(0) as u32)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el rango extraído.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Elimina metadatos ocultos (`/Info` y XMP) del PDF sin alterar sus páginas.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStripPdfMetadata<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let cleaned = strip_pdf_metadata(&raw)?;
        let arr = env
            .byte_array_from_slice(&cleaned)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF limpio.".to_string()))?;
        Ok(arr.into_raw())
    })
}

fn extract_byte_array_list<'local>(
    env: &mut JNIEnv<'local>,
    array: &JObjectArray<'local>,
) -> Result<Vec<Vec<u8>>, ScanError> {
    let len = env
        .get_array_length(array)
        .map_err(|_| ScanError::SinPaginas("Arreglo de entrada inválido.".to_string()))?;
    let mut items = Vec::with_capacity(len.max(0) as usize);
    for i in 0..len {
        let bytes = env.with_local_frame(8, |env| {
            let elem = env
                .get_object_array_element(array, i)
                .map_err(|_| ScanError::ImagenCorrupta(format!("Elemento {} inválido.", i + 1)))?;
            let byte_arr = JByteArray::from(elem);
            env.convert_byte_array(&byte_arr)
                .map_err(|_| ScanError::ImagenCorrupta(format!("No se pudo leer el elemento {}.", i + 1)))
        })?;
        items.push(bytes);
    }
    Ok(items)
}

/// Estampa una firma manuscrita PNG transparente (y fecha opcional) sobre una página PDF sin rasterizar.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampSignatureOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    signature_png: JByteArray<'local>,
    page_1based: jint,
    x_norm: jfloat,
    y_norm: jfloat,
    width_norm: jfloat,
    height_norm: jfloat,
    date_label: JString<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let sig_bytes = env
            .convert_byte_array(&signature_png)
            .map_err(|_| ScanError::ImagenCorrupta("No se pudo leer la imagen de firma.".to_string()))?;
        let label = if date_label.is_null() {
            None
        } else {
            env.get_string(&date_label)
                .ok()
                .map(|s| s.to_string_lossy().into_owned())
                .filter(|s| !s.trim().is_empty())
        };
        let stamped = stamp_signature_on_pdf(
            &raw_pdf,
            &sig_bytes,
            PdfStampRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm,
                y_norm,
                width_norm,
                height_norm,
                date_label: label,
                rotation_deg: 0.0,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&stamped)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF firmado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

fn escape_json_str(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for ch in raw.chars() {
        match ch {
            '\\' => out.push_str("\\\\"),
            '"' => out.push_str("\\\""),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if c.is_control() => {}
            c => out.push(c),
        }
    }
    out
}
