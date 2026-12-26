//! Frontera JNI para anotaciones vectoriales PDF (texto con corrector, resaltador, marca de agua
//! y numeración automática) en `NextScanNativeBridge`.

use crate::error::ScanError;
use crate::jni_bridge::handle_result;
use crate::{
    add_highlight_on_pdf, add_page_numbers_to_pdf, add_text_annotation_on_pdf,
    add_watermark_to_pdf, PdfHighlightRequest, PdfTextAnnotationRequest,
};
use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jboolean, jfloat, jint};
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

fn unpack_rgb(argb: jint) -> [u8; 3] {
    let u = argb as u32;
    [((u >> 16) & 0xFF) as u8, ((u >> 8) & 0xFF) as u8, (u & 0xFF) as u8]
}
