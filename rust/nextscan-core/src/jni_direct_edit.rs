//! Frontera JNI segura para el motor de edición directa sobre página (`v1.11.0`):
//! - Validación estructural SFNT de fuentes `.ttf`/`.otf` descargadas o importadas.
//! - Inspección tipográfica y geométrica de líneas de una página PDF en JSON.
//! - Aplicación de cajas elásticas de corrector + texto multilínea con fuentes incrustadas.
//! - Estampado y redimensionado libre de imágenes sobre páginas PDF existentes.

use crate::error::ScanError;
use crate::jni_bridge::handle_result;
use crate::pdf_direct_edit::{
    apply_rich_text_box_on_pdf, stamp_image_on_pdf, PdfImageOverlayRequest, RichTextBoxRequest,
};
use crate::pdf_layout::inspect_pdf_page_layout_json;
use crate::pdf_truetype::validate_sfnt_font_bytes;
use jni::objects::{JByteArray, JClass, JFloatArray, JString};
use jni::sys::{jboolean, jbyteArray, jint, jstring};
use jni::JNIEnv;

fn unpack_rgb24(rgb: jint) -> [u8; 3] {
    [((rgb >> 16) & 0xFF) as u8, ((rgb >> 8) & 0xFF) as u8, (rgb & 0xFF) as u8]
}

/// Verifica la estructura binaria de una fuente `.ttf`/`.otf` y devuelve su nombre limpio.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeValidateSfntFontBytes<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    font_bytes: JByteArray<'local>,
) -> jstring {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&font_bytes)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudieron leer los bytes de la fuente.".to_string()))?;
        let family_name = validate_sfnt_font_bytes(&raw)?;
        let jstr = env
            .new_string(family_name)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el nombre de la fuente.".to_string()))?;
        Ok(jstr.into_raw())
    })
}

/// Devuelve el arreglo JSON de líneas de texto detectadas en una página PDF con su fuente, tamaño y caja.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeInspectPdfPageLayoutJson<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
) -> jstring {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let json = inspect_pdf_page_layout_json(&raw, page_1based.max(0) as u32)?;
        let jstr = env
            .new_string(json)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo serializar el diseño de la página.".to_string()))?;
        Ok(jstr.into_raw())
    })
}

/// Aplica una caja elástica de corrector y/o texto tipográfico multilínea con fuente opcional `.ttf`.
/// `metrics`: `[xNorm, yNorm, widthNorm, heightNorm, fontSizePt, lineSpacingMult, charSpacingPt, wordSpacingPt]`.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxOnPdf<'local>(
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
    custom_ttf_bytes: JByteArray<'local>,
    text: JString<'local>,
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
        let ttf_opt = if custom_ttf_bytes.is_null() {
            None
        } else {
            let b = env
                .convert_byte_array(&custom_ttf_bytes)
                .map_err(|_| ScanError::ErrorCodificacion("No se pudo leer la fuente personalizada.".to_string()))?;
            if b.is_empty() { None } else { Some(b) }
        };

        let out = apply_rich_text_box_on_pdf(
            &raw_pdf,
            RichTextBoxRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: m[0],
                y_norm: m[1],
                width_norm: m[2],
                height_norm: m[3],
                font_size_pt: m[4],
                line_spacing_mult: m[5],
                char_spacing_pt: m[6],
                word_spacing_pt: m[7],
                text_rgb: unpack_rgb24(text_rgb),
                cover_background: cover_background != 0,
                cover_rgb: unpack_rgb24(cover_rgb),
                family_class: fam_cls,
                is_bold: is_bold != 0,
                is_italic: is_italic != 0,
                alignment_code: 0,
                custom_ttf_bytes: ttf_opt,
                text: text_str,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF editado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Estampa y redimensiona una imagen (JPEG/PNG/WebP) sobre una página PDF existente.
/// `rect_4`: `[xNorm, yNorm, widthNorm, heightNorm]`.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampImageOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    image_bytes: JByteArray<'local>,
    page_1based: jint,
    rect_4: JFloatArray<'local>,
    keep_aspect_ratio: jboolean,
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
                rotation_deg: 0.0,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con imagen.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Estampa una forma geométrica, flecha o casilla vectorial (`0..=6`) sobre una página PDF.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampShapeOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    kind_code: jint,
    rect_4: JFloatArray<'local>,
    stroke_rgb: jint,
    stroke_width_pt: jni::sys::jfloat,
    filled: jboolean,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let mut r = [0.0_f32; 4];
        env.get_float_array_region(&rect_4, 0, &mut r)
            .map_err(|_| ScanError::EsquinasInvalidas("Coordenadas de forma inválidas.".to_string()))?;
        let out = crate::pdf_shapes::stamp_shape_on_pdf(
            &raw_pdf,
            crate::pdf_shapes::PdfShapeRequest {
                page_1based: page_1based.max(0) as u32,
                kind_code,
                x_norm: r[0],
                y_norm: r[1],
                width_norm: r[2],
                height_norm: r[3],
                stroke_rgb: unpack_rgb24(stroke_rgb),
                stroke_width_pt,
                filled: filled != 0,
                opacity: 1.0,
                fill_alpha: 0.16,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con forma.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Variante estilizada de forma vectorial con opacidad de trazo y relleno configurables.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampShapeStyledOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    kind_code: jint,
    rect_4: JFloatArray<'local>,
    stroke_rgb: jint,
    stroke_width_pt: jni::sys::jfloat,
    filled: jboolean,
    opacity: jni::sys::jfloat,
    fill_alpha: jni::sys::jfloat,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let mut r = [0.0_f32; 4];
        env.get_float_array_region(&rect_4, 0, &mut r)
            .map_err(|_| ScanError::EsquinasInvalidas("Coordenadas de forma inválidas.".to_string()))?;
        let out = crate::pdf_shapes::stamp_shape_on_pdf(
            &raw_pdf,
            crate::pdf_shapes::PdfShapeRequest {
                page_1based: page_1based.max(0) as u32,
                kind_code,
                x_norm: r[0],
                y_norm: r[1],
                width_norm: r[2],
                height_norm: r[3],
                stroke_rgb: unpack_rgb24(stroke_rgb),
                stroke_width_pt,
                filled: filled != 0,
                opacity,
                fill_alpha,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con forma.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Estampa un sello rápido profesional con marco doble, rotación opcional y fecha en español.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampQuickStampOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    rect_4: JFloatArray<'local>,
    color_rgb: jint,
    tilted: jboolean,
    label: JString<'local>,
    date_label: JString<'local>,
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
        let out = crate::pdf_shapes::stamp_quick_stamp_on_pdf(
            &raw_pdf,
            crate::pdf_shapes::PdfQuickStampRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: r[0],
                y_norm: r[1],
                width_norm: r[2],
                height_norm: r[3],
                color_rgb: unpack_rgb24(color_rgb),
                tilted: tilted != 0,
                label: label_str,
                date_label: date_str,
                family_class: "sans".to_string(),
                custom_ttf_bytes: None,
                rotation_deg: 0.0,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con sello.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Variante estilizada de sello rápido con fuente personalizada `.ttf` y familia tipográfica.
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeStampQuickStampStyledOnPdf<'local>(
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
        let out = crate::pdf_shapes::stamp_quick_stamp_on_pdf(
            &raw_pdf,
            crate::pdf_shapes::PdfQuickStampRequest {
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
                rotation_deg: 0.0,
            },
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF con sello.".to_string()))?;
        Ok(arr.into_raw())
    })
}
