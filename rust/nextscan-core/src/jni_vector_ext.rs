//! Frontera JNI extendida para capacidades vectoriales puras (Hallazgos F-1 y F-2):
//! - Sonda de capacidades vectoriales (`nativeGetVectorCapabilities`) para retrocompatibilidad binaria.
//! - Estampado vectorial con rotación libre (`rotationDeg`) para imágenes, firmas y sellos rápidos.
//! - Cuadro de texto con tramos enriquecidos y doble fuente TrueType real (Regular + Bold).

use crate::error::ScanError;
use crate::jni_bridge::handle_result;
use crate::pdf_direct_edit::{stamp_image_on_pdf, PdfImageOverlayRequest, RichTextBoxRequest};
use crate::pdf_rich_spans::{
    apply_rich_text_box_with_spans_dual_font_on_pdf, parse_rich_spans_compact_json,
};
use crate::pdf_shapes::{stamp_quick_stamp_on_pdf, PdfQuickStampRequest};
use crate::pdf_stamp::{stamp_signature_on_pdf, PdfStampRequest};
use jni::objects::{JByteArray, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jint};
use jni::JNIEnv;

/// Bit 0: soporte de `font_scale` ("sc") en tramos `RichTextSpan`.
pub const VECTOR_CAP_SPAN_FONT_SCALE: i32 = 1 << 0;
/// Bit 1: soporte de rotación libre (`rotationDeg`) en imágenes superpuestas.
pub const VECTOR_CAP_IMAGE_ROTATION: i32 = 1 << 1;
/// Bit 2: soporte de rotación libre (`rotationDeg`) en firmas manuscritas + fecha.
pub const VECTOR_CAP_SIGNATURE_ROTATION: i32 = 1 << 2;
/// Bit 3: soporte de rotación libre (`rotationDeg`) en sellos rápidos.
pub const VECTOR_CAP_STAMP_ROTATION: i32 = 1 << 3;
/// Bit 4: soporte de doble fuente TrueType (Regular + Bold) en tramos `RichTextSpan`.
pub const VECTOR_CAP_DUAL_FONT_SPANS: i32 = 1 << 4;

/// Máscara completa de capacidades vectoriales activas en esta compilación nativa (`0x1F`).
pub const VECTOR_CAPABILITIES_MASK: i32 = VECTOR_CAP_SPAN_FONT_SCALE
    | VECTOR_CAP_IMAGE_ROTATION
    | VECTOR_CAP_SIGNATURE_ROTATION
    | VECTOR_CAP_STAMP_ROTATION
    | VECTOR_CAP_DUAL_FONT_SPANS;

fn unpack_rgb24(rgb: jint) -> [u8; 3] {
    [((rgb >> 16) & 0xFF) as u8, ((rgb >> 8) & 0xFF) as u8, (rgb & 0xFF) as u8]
}

fn read_optional_font_bytes(
    env: &JNIEnv<'_>,
    arr: &JByteArray<'_>,
    err_msg: &str,
) -> Result<Option<Vec<u8>>, ScanError> {
    if arr.is_null() {
        return Ok(None);
    }
    let bytes = env
        .convert_byte_array(arr)
        .map_err(|_| ScanError::ErrorCodificacion(err_msg.to_string()))?;
    Ok(if bytes.is_empty() { None } else { Some(bytes) })
}

/// Devuelve la máscara de bits de capacidades vectoriales nativas disponibles en `libnextscan_core.so`.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeGetVectorCapabilities<'local>(
    _env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> jint {
    VECTOR_CAPABILITIES_MASK
}

/// Estampa una imagen (JPEG/PNG/WebP) sobre una página PDF aplicando rotación vectorial libre `rotation_deg`.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampImageRotatedOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    image_bytes: JByteArray<'local>,
    page_1based: jint,
    rect_4: JFloatArray<'local>,
    keep_aspect_ratio: jboolean,
    rotation_deg: jfloat,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let raw_img = env
            .convert_byte_array(&image_bytes)
            .map_err(|_| ScanError::ImagenCorrupta("No se pudo leer la imagen a insertar.".to_string()))?;
        let mut r = [0.0_f32; 4];
        env.get_float_array_region(&rect_4, 0, &mut r)
            .map_err(|_| ScanError::EsquinasInvalidas("Coordenadas de imagen inválidas.".to_string()))?;

        let out = stamp_image_on_pdf(
            &raw_pdf,
            &raw_img,
            PdfImageOverlayRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: r[0],
                y_norm: r[1],
                width_norm: r[2],
                height_norm: r[3],
                keep_aspect_ratio: keep_aspect_ratio != 0,
                rotation_deg,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con imagen.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Estampa una firma manuscrita PNG transparente (y fecha opcional) con rotación vectorial libre `rotation_deg`.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampSignatureRotatedOnPdf<'local>(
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
    rotation_deg: jfloat,
) -> jbyteArray {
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
                rotation_deg,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&stamped)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF firmado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Estampa un sello rápido estilizado con fuente opcional `.ttf` y rotación vectorial libre `rotation_deg`.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampQuickStampRotatedOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    rect_4: JFloatArray<'local>,
    color_rgb: jint,
    tilted: jboolean,
    label: JString<'local>,
    date_label: JString<'local>,
    family_class: JString<'local>,
    custom_ttf_bytes: JByteArray<'local>,
    rotation_deg: jfloat,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let mut r = [0.0_f32; 4];
        env.get_float_array_region(&rect_4, 0, &mut r)
            .map_err(|_| ScanError::EsquinasInvalidas("Coordenadas del sello inválidas.".to_string()))?;
        let label_str = env
            .get_string(&label)
            .map_err(|_| ScanError::EsquinasInvalidas("Etiqueta de sello inválida.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let date_str = env
            .get_string(&date_label)
            .map_err(|_| ScanError::EsquinasInvalidas("Fecha de sello inválida.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let fam_str = env
            .get_string(&family_class)
            .map_err(|_| ScanError::EsquinasInvalidas("Familia de sello inválida.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let ttf_opt = if custom_ttf_bytes.is_null() {
            None
        } else {
            let b = env
                .convert_byte_array(&custom_ttf_bytes)
                .map_err(|_| ScanError::ErrorCodificacion("No se pudo leer la fuente del sello.".to_string()))?;
            if b.is_empty() { None } else { Some(b) }
        };
        let out = stamp_quick_stamp_on_pdf(
            &raw_pdf,
            PdfQuickStampRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: r[0],
                y_norm: r[1],
                width_norm: r[2],
                height_norm: r[3],
                color_rgb: unpack_rgb24(color_rgb),
                tilted: tilted != 0,
                label: label_str,
                date_label: date_str,
                family_class: fam_str,
                custom_ttf_bytes: ttf_opt,
                rotation_deg,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con sello.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Aplica un cuadro de texto con tramos parciales (`richSpans`) e incrustación TrueType dual
/// (Regular + Bold opcional) preservando cursiva con sesgo vectorial `0.2126`.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxSpannedDualFontOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    metrics_8: JFloatArray<'local>,
    text_rgb: jint,
    cover_background: jboolean,
    cover_rgb: jint,
    family_class: JString<'local>,
    is_bold: jboolean,
    is_italic: jboolean,
    alignment_code: jint,
    custom_ttf_bytes: JByteArray<'local>,
    custom_bold_ttf_bytes: JByteArray<'local>,
    text: JString<'local>,
    spans_json: JString<'local>,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let mut m = [0.0_f32; 8];
        env.get_float_array_region(&metrics_8, 0, &mut m)
            .map_err(|_| ScanError::EsquinasInvalidas("Se esperaban 8 métricas para la caja de texto.".to_string()))?;
        let fam_cls = env
            .get_string(&family_class)
            .map_err(|_| ScanError::EsquinasInvalidas("Familia tipográfica inválida.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let text_str = env
            .get_string(&text)
            .map_err(|_| ScanError::EsquinasInvalidas("Texto inválido.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let spans_str = env
            .get_string(&spans_json)
            .map_err(|_| ScanError::EsquinasInvalidas("Tramos de estilo inválidos.".to_string()))?
            .to_string_lossy()
            .into_owned();
        let reg_opt = read_optional_font_bytes(env, &custom_ttf_bytes, "No se pudo leer la fuente personalizada Regular.")?;
        let bold_opt = read_optional_font_bytes(env, &custom_bold_ttf_bytes, "No se pudo leer la fuente personalizada Bold.")?;
        let spans = parse_rich_spans_compact_json(&spans_str);
        let out = apply_rich_text_box_with_spans_dual_font_on_pdf(
            &raw_pdf,
            RichTextBoxRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: m[0], y_norm: m[1], width_norm: m[2], height_norm: m[3],
                font_size_pt: m[4], line_spacing_mult: m[5], char_spacing_pt: m[6], word_spacing_pt: m[7],
                text_rgb: unpack_rgb24(text_rgb), cover_background: cover_background != 0,
                cover_rgb: unpack_rgb24(cover_rgb), family_class: fam_cls,
                is_bold: is_bold != 0, is_italic: is_italic != 0, alignment_code,
                custom_ttf_bytes: reg_opt, text: text_str,
            },
            &spans,
            bold_opt.as_deref(),
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF editado.".to_string()))?;
        Ok(arr.into_raw())
    })
}
