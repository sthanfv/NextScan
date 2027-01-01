//! Frontera JNI segura v2.0.0 para las capacidades estructurales avanzadas:
//! - Caja de texto tipográfico con alineación vectorial nativa (`LEFT`, `CENTER`, `RIGHT`, `JUSTIFY`).
//! - Incrustación de capa OCR invisible (`3 Tr`) para PDFs buscables.
//! - Censura irreversible destructiva sobre páginas PDF.
//! - Saneamiento en Modo Lectura Segura contra `/JS`, `/AA` y `/XFA`.

use crate::error::ScanError;
use crate::jni_bridge::handle_result;
use crate::pdf_direct_edit::{apply_rich_text_box_on_pdf, RichTextBoxRequest};
use crate::pdf_rich_spans::{apply_rich_text_box_with_spans_on_pdf, parse_rich_spans_compact_json};
use crate::pdf_searchable_redact::{
    embed_invisible_ocr_layer_on_pdf, redact_regions_destructively_on_pdf,
    sanitize_active_pdf_content, OcrWordBox, RedactionRectSpec,
};
use jni::objects::{JByteArray, JClass, JFloatArray, JObjectArray, JString};
use jni::sys::{jboolean, jbyteArray, jint};
use jni::JNIEnv;

fn unpack_rgb24(rgb: jint) -> [u8; 3] {
    [((rgb >> 16) & 0xFF) as u8, ((rgb >> 8) & 0xFF) as u8, (rgb & 0xFF) as u8]
}

/// Aplica una caja elástica de corrector y/o texto tipográfico con alineación vectorial nativa
/// (`0 = LEFT`, `1 = CENTER`, `2 = RIGHT`, `3 = JUSTIFY`).
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxAlignedOnPdf<'local>(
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
                alignment_code,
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

/// Aplica un cuadro de texto tipográfico con tramos de estilo parcial (`richSpans` en JSON compacto).
#[no_mangle]
#[allow(clippy::too_many_arguments)]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeApplyRichTextBoxSpannedOnPdf<'local>(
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
        let ttf_opt = if custom_ttf_bytes.is_null() {
            None
        } else {
            let b = env
                .convert_byte_array(&custom_ttf_bytes)
                .map_err(|_| ScanError::ErrorCodificacion("No se pudo leer la fuente personalizada.".to_string()))?;
            if b.is_empty() { None } else { Some(b) }
        };
        let spans = parse_rich_spans_compact_json(&spans_str);
        let out = apply_rich_text_box_with_spans_on_pdf(
            &raw_pdf,
            RichTextBoxRequest {
                page_1based: page_1based.max(0) as u32,
                x_norm: m[0], y_norm: m[1], width_norm: m[2], height_norm: m[3],
                font_size_pt: m[4], line_spacing_mult: m[5], char_spacing_pt: m[6], word_spacing_pt: m[7],
                text_rgb: unpack_rgb24(text_rgb), cover_background: cover_background != 0,
                cover_rgb: unpack_rgb24(cover_rgb), family_class: fam_cls,
                is_bold: is_bold != 0, is_italic: is_italic != 0, alignment_code,
                custom_ttf_bytes: ttf_opt, text: text_str,
            },
            &spans,
        )?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF editado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Incrusta una capa invisible de texto OCR (`3 Tr`) sobre la página indicada.
/// `coords_xywh` contiene 4 flotantes por cada palabra en `words`.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeEmbedInvisibleOcrLayerOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    coords_xywh: JFloatArray<'local>,
    words: JObjectArray<'local>,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let count = env
            .get_array_length(&words)
            .map_err(|_| ScanError::EsquinasInvalidas("Arreglo de palabras OCR inválido.".to_string()))?
            as usize;
        let coords_len = env
            .get_array_length(&coords_xywh)
            .map_err(|_| ScanError::EsquinasInvalidas("Coordenadas OCR inválidas.".to_string()))?
            as usize;
        if coords_len < count.saturating_mul(4) {
            return Err(ScanError::EsquinasInvalidas(
                "Las coordenadas OCR no coinciden con el número de palabras.".to_string(),
            ));
        }
        if count > 20_000 {
            return Err(ScanError::LimiteMemoriaExcedido(
                "La página excede el límite seguro de 20 000 palabras OCR.".to_string(),
            ));
        }
        let mut coords = vec![0.0_f32; count.saturating_mul(4)];
        if !coords.is_empty() {
            env.get_float_array_region(&coords_xywh, 0, &mut coords)
                .map_err(|_| ScanError::EsquinasInvalidas("No se pudieron leer las cajas OCR.".to_string()))?;
        }
        let mut word_boxes = Vec::with_capacity(count);
        for i in 0..count {
            let txt = env.with_local_frame(16, |env| {
                let elem = env
                    .get_object_array_element(&words, i as i32)
                    .map_err(|_| ScanError::EsquinasInvalidas("Palabra OCR ilegible.".to_string()))?;
                let jstr = JString::from(elem);
                let val = env
                    .get_string(&jstr)
                    .map_err(|_| ScanError::EsquinasInvalidas("Texto OCR inválido.".to_string()))?
                    .to_string_lossy()
                    .into_owned();
                Ok::<String, ScanError>(val)
            })?;
            let base = i * 4;
            word_boxes.push(OcrWordBox {
                x_norm: coords[base],
                y_norm: coords[base + 1],
                width_norm: coords[base + 2],
                height_norm: coords[base + 3],
                text: txt,
            });
        }
        let out = embed_invisible_ocr_layer_on_pdf(&raw_pdf, page_1based.max(0) as u32, &word_boxes)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF buscable.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Aplica censura irreversible destructiva eliminando texto subyacente y pintando bloques negros.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeRedactRegionsDestructivelyOnPdf<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
    page_1based: jint,
    rects_xywh: JFloatArray<'local>,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let len = env
            .get_array_length(&rects_xywh)
            .map_err(|_| ScanError::EsquinasInvalidas("Zonas de censura inválidas.".to_string()))?
            as usize;
        if len < 4 || len % 4 != 0 {
            return Err(ScanError::EsquinasInvalidas(
                "Cada zona de censura requiere exactamente 4 coordenadas.".to_string(),
            ));
        }
        let mut raw_rects = vec![0.0_f32; len];
        env.get_float_array_region(&rects_xywh, 0, &mut raw_rects)
            .map_err(|_| ScanError::EsquinasInvalidas("No se pudieron leer las zonas de censura.".to_string()))?;
        let mut specs = Vec::with_capacity(len / 4);
        for chunk in raw_rects.as_chunks::<4>().0 {
            specs.push(RedactionRectSpec {
                x_norm: chunk[0],
                y_norm: chunk[1],
                width_norm: chunk[2],
                height_norm: chunk[3],
            });
        }
        let out = redact_regions_destructively_on_pdf(&raw_pdf, page_1based.max(0) as u32, &specs)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF censurado.".to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Sanea contenido activo (`/JS`, `/AA`, `/XFA`, `/RichMedia`) devolviendo un PDF en Modo Lectura Segura.
#[no_mangle]
pub extern "system" fn Java_com_nextscan_app_data_nativebridge_NextScanNativeBridge_nativeSanitizeActivePdfContent<'local>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    pdf_bytes: JByteArray<'local>,
) -> jbyteArray {
    handle_result(&mut env, std::ptr::null_mut(), |env| {
        let raw_pdf = env
            .convert_byte_array(&pdf_bytes)
            .map_err(|_| ScanError::PdfCorrupto("No se pudo leer el archivo PDF.".to_string()))?;
        let out = sanitize_active_pdf_content(&raw_pdf)?;
        let arr = env
            .byte_array_from_slice(&out)
            .map_err(|_| ScanError::ErrorCodificacion("No se pudo devolver el PDF saneado.".to_string()))?;
        Ok(arr.into_raw())
    })
}
