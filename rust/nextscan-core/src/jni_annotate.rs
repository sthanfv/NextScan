//! Frontera JNI para anotaciones vectoriales PDF (texto con corrector, resaltador, marca de agua
//! y numeración automática) en `NextScanNativeBridge`.

use crate::error::ScanError;
use crate::jni_bridge::handle_result;
use crate::{
    add_highlight_on_pdf, add_highlights_batch_on_pdf, add_page_numbers_to_pdf,
    add_text_annotation_on_pdf, add_watermark_to_pdf, build_blank_a4_pdf,
    build_blank_pdf_with_size, compress_existing_pdf, detect_live_quad_luma,
    extract_pdf_page_text, split_book_spread_jpeg, PdfHighlightRequest, PdfTextAnnotationRequest,
};
use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JObject, JString};
use jni::sys::{jboolean, jfloat, jfloatArray, jint, jobjectArray, jstring};
use jni::JNIEnv;

/// Agrega texto libre (con corrector blanco opcional) sobre una página PDF.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeAddTextAnnotationOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    x_norm: jfloat,
    y_norm: jfloat,
    font_size_pt: jfloat,
    color_rgb: jint,
    cover_background: jboolean,
    text: JString<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let text_val = env
            .get_string(&text)
            .map_err(|_| ScanError::EsquinasInvalidas("Texto de anotación inválido.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let out = add_text_annotation_on_pdf(
            &raw_pdf,
            PdfTextAnnotationRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm,
                y_norm,
                font_size_pt,
                rgb_color: unpack_rgb(color_rgb),
                cover_background: cover_background != 0,
                text: text_val,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF anotado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Resalta un rectángulo semitransparente sobre una página PDF sin rasterizar.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeAddHighlightOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    x_norm: jfloat,
    y_norm: jfloat,
    width_norm: jfloat,
    height_norm: jfloat,
    color_rgb: jint,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let out = add_highlight_on_pdf(
            &raw_pdf,
            PdfHighlightRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm,
                y_norm,
                width_norm,
                height_norm,
                rgb_color: unpack_rgb(color_rgb),
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF resaltado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Aplica múltiples resaltados translúcidos sobre un PDF en una sola operación atómica.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeAddHighlightsBatchOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    pages_1based: JIntArray<'local>,
    coords_xywh: JFloatArray<'local>,
    colors_rgb: JIntArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let count = env
            .get_array_length(&pages_1based)
            .map_err(|_| ScanError::EsquinasInvalidas("Lista de páginas inválida.".to_string()))?
            .max(0) as usize;
        if count == 0 || count > 500 {
            return Err(ScanError::EsquinasInvalidas("Cantidad de resaltados fuera del rango permitido (1..500).".to_string()));
        }
        let coords_len = env
            .get_array_length(&coords_xywh)
            .map_err(|_| ScanError::EsquinasInvalidas("Arreglo de coordenadas inválido.".to_string()))?
            .max(0) as usize;
        let colors_len = env
            .get_array_length(&colors_rgb)
            .map_err(|_| ScanError::EsquinasInvalidas("Arreglo de colores inválido.".to_string()))?
            .max(0) as usize;
        if coords_len != count * 4 || colors_len != count {
            return Err(ScanError::EsquinasInvalidas("Las coordenadas y colores de resaltado no coinciden.".to_string()));
        }
        let mut pages = vec![0i32; count];
        let mut coords = vec![0.0f32; count * 4];
        let mut colors = vec![0i32; count];
        env.get_int_array_region(&pages_1based, 0, &mut pages)
            .map_err(|_| ScanError::EsquinasInvalidas("No se pudieron leer las páginas de resaltado.".to_string()))?;
        env.get_float_array_region(&coords_xywh, 0, &mut coords)
            .map_err(|_| ScanError::EsquinasInvalidas("No se pudieron leer las coordenadas de resaltado.".to_string()))?;
        env.get_int_array_region(&colors_rgb, 0, &mut colors)
            .map_err(|_| ScanError::EsquinasInvalidas("No se pudieron leer los colores de resaltado.".to_string()))?;

        let mut reqs = Vec::with_capacity(count);
        for i in 0..count {
            let base = i * 4;
            reqs.push(PdfHighlightRequest {
                page_1based: pages[i].max(0) as u32,
                x_norm: coords[base],
                y_norm: coords[base + 1],
                width_norm: coords[base + 2],
                height_norm: coords[base + 3],
                rgb_color: unpack_rgb(colors[i]),
            });
        }
        let out = add_highlights_batch_on_pdf(&raw_pdf, &reqs)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF resaltado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Aplica una marca de agua diagonal translúcida en todas las páginas del PDF.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeAddWatermarkToPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    watermark_text: JString<'local>,
    opacity: jfloat,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let label = env
            .get_string(&watermark_text)
            .map_err(|_| ScanError::EsquinasInvalidas("Texto de marca de agua inválido.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let out = add_watermark_to_pdf(&raw_pdf, &label, opacity)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con marca de agua.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Agrega numeración centrada `1 / N` al pie de todas las páginas del PDF.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeAddPageNumbersToPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let out = add_page_numbers_to_pdf(&raw_pdf)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF numerado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Comprime un PDF existente reduciendo imágenes pesadas sin rasterizar texto vectorial.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeCompressExistingPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    max_image_side: jint,
    jpeg_quality: jint,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let out = compress_existing_pdf(
            &raw_pdf,
            max_image_side.clamp(640, 2400) as u32,
            jpeg_quality.clamp(45, 92) as u8,
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF comprimido.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Detecta el cuadrilátero de un documento en vivo sobre el plano Y (luma) de CameraX.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeDetectLiveQuadLuma<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    luma_bytes: JByteArray<'local>,
    width: jint,
    height: jint,
) -> jfloatArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_luma = env
            .convert_byte_array(&luma_bytes)
            .map_err(|_| ScanError::ImagenCorrupta("Plano de luminancia inválido.".to_string()))?;
        let Some(quad) = detect_live_quad_luma(&raw_luma, width.max(0) as u32, height.max(0) as u32) else {
            return Ok(std::ptr::null_mut());
        };
        let coords = [
            quad.top_left.x,
            quad.top_left.y,
            quad.top_right.x,
            quad.top_right.y,
            quad.bottom_right.x,
            quad.bottom_right.y,
            quad.bottom_left.x,
            quad.bottom_left.y,
        ];
        let arr = env
            .new_float_array(8)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo crear arreglo de esquinas.".to_string()))?;
        env.set_float_array_region(&arr, 0, &coords)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudieron copiar las esquinas.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Divide una captura horizontal de libro abierto en página izquierda y página derecha JPEG.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeSplitBookSpreadJpeg<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    jpeg_bytes: JByteArray<'local>,
) -> jobjectArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&jpeg_bytes)
            .map_err(|_| ScanError::ImagenCorrupta("No se pudo leer la foto de libro.".to_string()))?;
        let (left, right) = split_book_spread_jpeg(&raw)?;
        let byte_arr_class = env
            .find_class("[B")
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo resolver la clase [B en JNI.".to_string()))?;
        let out_arr = env
            .new_object_array(2, byte_arr_class, JObject::null())
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo crear arreglo de 2 páginas.".to_string()))?;
        let left_j = env
            .byte_array_from_slice(&left)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver la página izquierda.".to_string()))?;
        let right_j = env
            .byte_array_from_slice(&right)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver la página derecha.".to_string()))?;
        env.set_object_array_element(&out_arr, 0, left_j)
            .map_err(|_| ScanError::ErrorCodificacion("Error asignando página izquierda.".to_string()))?;
        env.set_object_array_element(&out_arr, 1, right_j)
            .map_err(|_| ScanError::ErrorCodificacion("Error asignando página derecha.".to_string()))?;
        Ok(out_arr.into_raw())
    })
}

/// Extrae el texto embebido de una página (`1-indexada`) de un PDF digital sin OCR.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeExtractPdfPageText<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
) -> jstring {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let text = extract_pdf_page_text(&raw_pdf, page_1based.max(0) as u32)?;
        let jstr = env
            .new_string(text)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el texto extraído.".to_string()))?;
        Ok(jstr.into_raw())
    })
}

/// Genera un documento PDF válido de 1 página A4 en blanco.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeBuildBlankA4Pdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let pdf = build_blank_a4_pdf()?;
        let arr = env
            .byte_array_from_slice(&pdf)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo crear la página en blanco.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Genera un documento PDF válido con formato y cantidad de páginas en blanco configurables.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeBuildBlankPdfWithSize<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    width_pt: jfloat,
    height_pt: jfloat,
    page_count: jint,
) -> jni::sys::jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let pdf = build_blank_pdf_with_size(width_pt, height_pt, page_count.max(1) as u32)?;
        let arr = env
            .byte_array_from_slice(&pdf)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo crear el PDF en blanco.".to_string()))?;
        Ok(arr.into_raw())
    })
}

fn unpack_rgb(argb: jint) -> [u8; 3] {
    let u = argb as u32;
    [((u >> 16) & 0xFF) as u8, ((u >> 8) & 0xFF) as u8, (u & 0xFF) as u8]
}
