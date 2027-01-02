//! Pruebas reales de integración para el motor nativo Rust `nextscan-core`:
//! - Procesamiento óptico real sobre imágenes sintéticas con velo gris (lente sucia/rayada),
//!   sombras duras y perspectiva inclinada.
//! - Construcción, unión, reordenamiento, rotación, división y limpieza de metadatos sobre PDFs reales.
//! - Validación de errores explícitos en español ante entradas corruptas o inválidas (cero panics).

use image::codecs::png::PngEncoder;
use image::{ImageEncoder, Rgb, RgbImage, Rgba, RgbaImage};
use lopdf::{dictionary, Document, Object};
use nextscan_core::error::ScanError;
use nextscan_core::geometry::{DocumentQuad, NormalizedPoint};
use nextscan_core::optics::{analyze_optical_quality, apply_document_filter, ScanFilterMode};
use nextscan_core::{
    add_highlight_on_pdf, add_page_numbers_to_pdf, add_text_annotation_on_pdf,
    add_watermark_to_pdf, build_blank_a4_pdf, build_id_card_pdf, build_pdf_from_jpegs,
    compress_existing_pdf, decode_rgb_checked, detect_live_quad_luma, encode_rgb_jpeg,
    extract_pdf_page_text, inspect_image_optical_state, inspect_pdf_page_count, merge_pdfs, process_document_page, reorder_and_transform_pdf,
    split_book_spread_jpeg, split_pdf_range, stamp_signature_on_pdf, strip_pdf_metadata,
    PageTransformSpec, PdfHighlightRequest, PdfStampRequest, PdfTextAnnotationRequest,
};

/// Genera una página sintética de documento con fondo claro, sombra fuerte a la derecha,
/// velo gris (simulando lente sucia/rayada) y bloques oscuros simulando líneas de texto.
fn build_hazy_shadowed_document(width: u32, height: u32) -> RgbImage {
    let mut img = RgbImage::new(width, height);
    for y in 0..height {
        for x in 0..width {
            // Gradiente de sombra horizontal (izquierda 175 -> derecha 95) + velo gris reducido
            let shadow = 175.0 - (x as f32 / width as f32) * 80.0;
            let mut tone = shadow as u8;
            // Líneas horizontales simulando texto impreso con bajo contraste por lente rayada
            if (y % 28) >= 10 && (y % 28) <= 15 && x > width / 8 && x < (width * 7) / 8 {
                tone = tone.saturating_sub(42);
            }
            img.put_pixel(x, y, Rgb([tone, tone, tone]));
        }
    }
    img
}

/// Genera una imagen JPEG válida minimalista de un color sólido con texto simulado.
fn make_sample_jpeg(width: u32, height: u32, tint: [u8; 3]) -> Vec<u8> {
    let mut img = RgbImage::from_pixel(width, height, Rgb(tint));
    for y in 20..(height.min(40)) {
        for x in 20..(width.saturating_sub(20)) {
            img.put_pixel(x, y, Rgb([20, 20, 20]));
        }
    }
    encode_rgb_jpeg(&img, 85).expect("JPEG de prueba válido")
}

#[test]
fn modo_lente_dificil_y_blanco_negro_recuperan_contraste_real_en_documento_con_velo_y_sombra() {
    let raw_doc = build_hazy_shadowed_document(320, 240);
    let before = analyze_optical_quality(&raw_doc);

    let enhanced_hard = apply_document_filter(&raw_doc, ScanFilterMode::ModoLenteDificil);
    let after_hard = analyze_optical_quality(&enhanced_hard);

    assert!(
        after_hard.effective_contrast > before.effective_contrast + 40.0,
        "Modo Lente Difícil debe incrementar el contraste real (antes={}, después={})",
        before.effective_contrast,
        after_hard.effective_contrast
    );

    let bw = apply_document_filter(&raw_doc, ScanFilterMode::DocumentoBlancoNegro);
    // Verifica que el papel salga blanco (255) y las líneas de texto salgan oscuras (18)
    let paper_pixel = bw.get_pixel(50, 2).0[0];
    let text_pixel = bw.get_pixel(120, 12).0[0];
    assert_eq!(255, paper_pixel, "El fondo del papel debe quedar blanco puro");
    assert_eq!(18, text_pixel, "Las líneas de texto deben quedar en tinta oscura nítida");
}

#[test]
fn diagnostico_optico_detecta_poca_luz_y_recomienda_accion_en_espanol() {
    let dark = RgbImage::from_pixel(200, 160, Rgb([22, 22, 24]));
    let jpeg = encode_rgb_jpeg(&dark, 80).expect("JPEG oscuro válido");
    let (_quad, report) = inspect_image_optical_state(&jpeg).expect("Inspección exitosa");

    assert!(report.is_low_light, "Debe detectar poca luz en captura oscura");
    assert!(
        report.advice_es.contains("linterna") || report.advice_es.contains("Poca luz"),
        "Debe dar un consejo comprensible en español: {}",
        report.advice_es
    );
}

#[test]
fn homografia_recorta_perspectiva_y_rechaza_esquinas_degeneradas() {
    let raw_doc = build_hazy_shadowed_document(400, 300);
    let jpeg = encode_rgb_jpeg(&raw_doc, 85).expect("JPEG válido");

    let skewed = DocumentQuad {
        top_left: NormalizedPoint { x: 0.10, y: 0.08 },
        top_right: NormalizedPoint { x: 0.90, y: 0.12 },
        bottom_right: NormalizedPoint { x: 0.95, y: 0.92 },
        bottom_left: NormalizedPoint { x: 0.05, y: 0.88 },
    };
    let processed = process_document_page(&jpeg, skewed, ScanFilterMode::DocumentoColor, 1000, 82)
        .expect("Procesamiento con perspectiva inclinada debe funcionar");
    let decoded = decode_rgb_checked(&processed).expect("Salida debe ser JPEG decodificable");
    assert!(decoded.width() >= 250 && decoded.height() >= 200);

    // Esquinas colapsadas deben devolver EsquinasInvalidas explícito
    let invalid = DocumentQuad {
        top_left: NormalizedPoint { x: 0.5, y: 0.5 },
        top_right: NormalizedPoint { x: 0.5, y: 0.5 },
        bottom_right: NormalizedPoint { x: 0.5, y: 0.5 },
        bottom_left: NormalizedPoint { x: 0.5, y: 0.5 },
    };
    let err = process_document_page(&jpeg, invalid, ScanFilterMode::Original, 1000, 80).unwrap_err();
    assert!(matches!(err, ScanError::EsquinasInvalidas(_)));
}

#[test]
fn pdf_builder_y_editor_estructural_unen_reordenan_rotan_dividen_y_limpian_metadatos() {
    let p1 = make_sample_jpeg(240, 320, [245, 240, 240]);
    let p2 = make_sample_jpeg(240, 320, [240, 245, 240]);
    let p3 = make_sample_jpeg(240, 320, [240, 240, 245]);

    // 1. Crear dos PDFs reales (2 páginas + 1 página)
    let pdf_a = build_pdf_from_jpegs(&[p1.clone(), p2.clone()]).expect("PDF A válido");
    let pdf_b = build_pdf_from_jpegs(&[p3]).expect("PDF B válido");
    assert_eq!(2, inspect_pdf_page_count(&pdf_a).expect("Conteo PDF A"));
    assert_eq!(1, inspect_pdf_page_count(&pdf_b).expect("Conteo PDF B"));

    // 2. Unir ambos PDFs reales -> 3 páginas
    let merged = merge_pdfs(&[pdf_a, pdf_b]).expect("Unión exitosa");
    assert_eq!(3, inspect_pdf_page_count(&merged).expect("Conteo unido"));

    // 3. Reordenar [3, 1] con rotación 90° en la primera y eliminar la página 2 -> 2 páginas
    let reordered = reorder_and_transform_pdf(
        &merged,
        &[
            PageTransformSpec { source_page_1based: 3, extra_rotation_deg: 90 },
            PageTransformSpec { source_page_1based: 1, extra_rotation_deg: 180 },
        ],
    )
    .expect("Reordenamiento exitoso");
    assert_eq!(2, inspect_pdf_page_count(&reordered).expect("Conteo reordenado"));

    // Verifica que la rotación real 90° y 180° quedó escrita en los diccionarios de página
    let loaded = Document::load_mem(&reordered).expect("PDF reordenado debe abrir con lopdf");
    let pages = loaded.get_pages();
    let rot1 = loaded
        .get_dictionary(*pages.get(&1).expect("Pág 1"))
        .expect("Dict 1")
        .get(b"Rotate")
        .expect("Rotate 1")
        .as_i64()
        .expect("Entero 1");
    let rot2 = loaded
        .get_dictionary(*pages.get(&2).expect("Pág 2"))
        .expect("Dict 2")
        .get(b"Rotate")
        .expect("Rotate 2")
        .as_i64()
        .expect("Entero 2");
    assert_eq!(90, rot1);
    assert_eq!(180, rot2);

    // 4. Dividir/extraer rango [2..=3] del PDF unido -> 2 páginas
    let split = split_pdf_range(&merged, 2, 3).expect("División exitosa");
    assert_eq!(2, inspect_pdf_page_count(&split).expect("Conteo dividido"));

    // 5. Inyectar /Info con autor sensible y verificar que strip_pdf_metadata lo elimina por completo
    let mut with_meta = Document::load_mem(&split).expect("Carga para metadatos");
    let info_id = with_meta.add_object(Object::Dictionary(dictionary! {
        "Author" => Object::string_literal("Usuario Privado"),
        "Producer" => Object::string_literal("Scanner Externo"),
    }));
    with_meta.trailer.set("Info", info_id);
    let mut dirty_bytes = Vec::new();
    with_meta.save_to(&mut dirty_bytes).expect("Guardado con metadatos");

    let cleaned = strip_pdf_metadata(&dirty_bytes).expect("Limpieza de metadatos exitosa");
    let cleaned_doc = Document::load_mem(&cleaned).expect("PDF limpio debe abrir");
    assert!(cleaned_doc.trailer.get(b"Info").is_err(), "/Info debe quedar eliminado");
    assert_eq!(2, cleaned_doc.get_pages().len());

    // 6. Modo Cédula (frente + reverso en 1 sola hoja A4)
    let id_pdf = build_id_card_pdf(&p1, &p2).expect("PDF cédula válido");
    assert_eq!(1, inspect_pdf_page_count(&id_pdf).expect("Conteo cédula"));
}

#[test]
fn entradas_corruptas_o_fuera_de_rango_devuelven_errores_claros_sin_panic() {
    assert!(matches!(
        decode_rgb_checked(b"no es una imagen"),
        Err(ScanError::ImagenCorrupta(_))
    ));
    assert!(matches!(
        inspect_pdf_page_count(b"archivo falso"),
        Err(ScanError::PdfCorrupto(_))
    ));
    assert!(matches!(
        build_pdf_from_jpegs(&[]),
        Err(ScanError::SinPaginas(_))
    ));
    assert!(matches!(
        merge_pdfs(&[vec![1, 2, 3]]),
        Err(ScanError::SinPaginas(_))
    ));
}

#[test]
fn estampar_firma_png_transparente_y_fecha_conserva_estructura_pdf_valida() {
    let p1 = make_sample_jpeg(240, 320, [250, 250, 250]);
    let pdf = build_pdf_from_jpegs(&[p1]).expect("PDF base válido");

    // Construye una firma PNG RGBA real con fondo transparente y trazo oscuro
    let mut sig = RgbaImage::from_pixel(64, 24, Rgba([0, 0, 0, 0]));
    for x in 6..58 {
        sig.put_pixel(x, 12, Rgba([15, 23, 42, 255]));
        sig.put_pixel(x, 13, Rgba([15, 23, 42, 220]));
    }
    let mut png_bytes = Vec::new();
    PngEncoder::new(&mut png_bytes)
        .write_image(sig.as_raw(), 64, 24, image::ExtendedColorType::Rgba8)
        .expect("PNG de firma válido");

    let stamped = stamp_signature_on_pdf(
        &pdf,
        &png_bytes,
        PdfStampRequest {
            page_1based: 1,
            x_norm: 0.55,
            y_norm: 0.78,
            width_norm: 0.35,
            height_norm: 0.12,
            date_label: Some("Firmado 25/12/2026".to_string()),
            rotation_deg: 0.0,
        },
    )
    .expect("Estampado de firma debe funcionar");

    assert_eq!(1, inspect_pdf_page_count(&stamped).expect("Conteo firmado"));
    let doc = Document::load_mem(&stamped).expect("PDF firmado debe abrir con lopdf");
    let page_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(page_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let res_dict = doc.get_dictionary(res_ref).expect("Dict resources");
    let xobjs = res_dict.get(b"XObject").expect("XObject").as_dict().expect("Dict XObject");
    assert!(
        xobjs.iter().any(|(k, _)| k.starts_with(b"ImNextScanSig")),
        "Debe contener el XObject de firma con prefijo ImNextScanSig"
    );
    let fonts = res_dict.get(b"Font").expect("Font").as_dict().expect("Dict Font");
    assert!(fonts.has(b"FNextScanSig"), "Debe contener la fuente del sello de fecha");
}

#[test]
fn anotaciones_texto_corrector_resaltado_marca_de_agua_y_numeracion_producen_pdf_valido() {
    let p1 = make_sample_jpeg(240, 320, [250, 250, 250]);
    let p2 = make_sample_jpeg(240, 320, [245, 245, 245]);
    let base_pdf = build_pdf_from_jpegs(&[p1, p2]).expect("PDF base 2 páginas");

    let with_text = add_text_annotation_on_pdf(
        &base_pdf,
        PdfTextAnnotationRequest {
            page_1based: 1,
            x_norm: 0.15,
            y_norm: 0.25,
            font_size_pt: 14.0,
            rgb_color: [10, 132, 255],
            cover_background: true,
            text: "Corregido en NextScan".to_string(),
        },
    )
    .expect("Texto con corrector debe funcionar");

    let with_hi = add_highlight_on_pdf(
        &with_text,
        PdfHighlightRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.40,
            width_norm: 0.65,
            height_norm: 0.06,
            rgb_color: [255, 235, 59],
        },
    )
    .expect("Resaltador translúcido debe funcionar");

    let with_wm = add_watermark_to_pdf(&with_hi, "CONFIDENCIAL", 0.20)
        .expect("Marca de agua debe funcionar");
    let numbered = add_page_numbers_to_pdf(&with_wm)
        .expect("Numeración automática debe funcionar");

    assert_eq!(2, inspect_pdf_page_count(&numbered).expect("Conteo final 2 páginas"));
    let doc = Document::load_mem(&numbered).expect("PDF anotado debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let res_dict = doc.get_dictionary(res_ref).expect("Dict resources");
    let fonts = res_dict.get(b"Font").expect("Font").as_dict().expect("Dict Font");
    assert!(fonts.has(b"FNextScanTxt"));
    assert!(fonts.has(b"FNextScanWm"));
    assert!(fonts.has(b"FNextScanNum"));
    let gs = res_dict.get(b"ExtGState").expect("ExtGState").as_dict().expect("Dict ExtGState");
    assert!(gs.has(b"GSNextScanHi"));
    assert!(gs.has(b"GSNextScanWm"));
}

#[test]
fn comprimir_pdf_existente_reduce_tamano_conservando_paginas() {
    let mut big_img = RgbImage::new(1600, 1200);
    for y in 0..1200 {
        for x in 0..1600 {
            let v = (((x * 13 + y * 7) ^ (x / 5)) & 0xFF) as u8;
            big_img.put_pixel(x, y, Rgb([v, v.wrapping_add(40), v.wrapping_add(90)]));
        }
    }
    let heavy_jpeg = encode_rgb_jpeg(&big_img, 95).expect("JPEG grande válido");
    let base_pdf = build_pdf_from_jpegs(&[heavy_jpeg]).expect("PDF base válido");

    let compressed = compress_existing_pdf(&base_pdf, 900, 62).expect("Compresión exitosa");
    assert_eq!(1, inspect_pdf_page_count(&compressed).expect("Debe conservar 1 página"));
    assert!(
        compressed.len() < base_pdf.len(),
        "El PDF comprimido ({}) debe pesar menos que el original ({})",
        compressed.len(),
        base_pdf.len()
    );
}

#[test]
fn deteccion_en_vivo_luma_y_modo_libro_funcionan_con_precision() {
    // Hoja clara centrada sobre escritorio oscuro en plano Y 160x120
    let (w, h) = (160u32, 120u32);
    let mut luma = vec![35u8; (w * h) as usize];
    for y in 20..100 {
        for x in 30..130 {
            luma[(y * w + x) as usize] = 225;
        }
    }
    let quad = detect_live_quad_luma(&luma, w, h).expect("Debe detectar cuadrilátero en luma");
    assert!(quad.top_left.x > 0.10 && quad.top_left.x < 0.30);
    assert!(quad.bottom_right.x > 0.70 && quad.bottom_right.x < 0.90);

    // Captura horizontal de libro abierto 400x200 -> 2 mitades 200x200
    let spread_jpeg = make_sample_jpeg(400, 200, [245, 245, 240]);
    let (left, right) = split_book_spread_jpeg(&spread_jpeg).expect("División de libro exitosa");
    let left_rgb = decode_rgb_checked(&left).expect("Izquierda decodificable");
    let right_rgb = decode_rgb_checked(&right).expect("Derecha decodificable");
    assert_eq!((200, 200), left_rgb.dimensions());
    assert_eq!((200, 200), right_rgb.dimensions());
}

#[test]
fn pagina_en_blanco_extraccion_posicional_sin_partir_palabras_y_multiresaltado_funcionan() {
    let blank = build_blank_a4_pdf().expect("Página en blanco A4 válida");
    assert_eq!(1, inspect_pdf_page_count(&blank).expect("Debe tener 1 página"));

    // Simular dos fragmentos BT..ET en la misma línea Y que antes lopdf partía con '\n':
    // "presentad" en x=72 y "a" pegada inmediatamente en x=128 (misma altura y_norm=0.25)
    let step1 = add_text_annotation_on_pdf(
        &blank,
        PdfTextAnnotationRequest {
            page_1based: 1,
            x_norm: 0.121, // ~72 pt
            y_norm: 0.25,
            font_size_pt: 12.0,
            rgb_color: [15, 23, 42],
            cover_background: false,
            text: "presentad".to_string(),
        },
    )
    .expect("Fragmento 1");
    let step2 = add_text_annotation_on_pdf(
        &step1,
        PdfTextAnnotationRequest {
            page_1based: 1,
            x_norm: 0.207, // ~123 pt (continuación inmediata de 'presentad')
            y_norm: 0.25,
            font_size_pt: 12.0,
            rgb_color: [15, 23, 42],
            cover_background: false,
            text: "a  en   2026".to_string(),
        },
    )
    .expect("Fragmento 2");

    let extracted = extract_pdf_page_text(&step2, 1).expect("Extracción posicional exitosa");
    assert_eq!(
        "presentada en 2026",
        extracted,
        "Debe unir fragmentos de la misma palabra en la misma coordenada Y y colapsar espacios dobles"
    );

    // Multi-resaltado atómico en una sola escritura
    let batch_hi = nextscan_core::add_highlights_batch_on_pdf(
        &step2,
        &[
            PdfHighlightRequest {
                page_1based: 1,
                x_norm: 0.10,
                y_norm: 0.24,
                width_norm: 0.35,
                height_norm: 0.018,
                rgb_color: [255, 235, 59],
            },
            PdfHighlightRequest {
                page_1based: 1,
                x_norm: 0.10,
                y_norm: 0.32,
                width_norm: 0.50,
                height_norm: 0.08,
                rgb_color: [74, 222, 128],
            },
        ],
    )
    .expect("Multi-resaltado debe funcionar");
    assert_eq!(1, inspect_pdf_page_count(&batch_hi).expect("Debe conservar 1 página"));
}

#[test]
fn motor_tipografico_v111_incrusta_ttf_detecta_fuente_y_permite_corrector_puro_e_imagen_libre() {
    let blank = build_blank_a4_pdf().expect("Página A4 base");
    let tinos_bytes = std::fs::read("../../app/src/main/assets/fonts/Tinos-Regular.ttf")
        .expect("Fuente de fábrica Tinos-Regular.ttf debe existir");

    // 1. Validador SFNT acepta TTF real y rechaza binarios falsos o HTML
    let family = nextscan_core::validate_sfnt_font_bytes(&tinos_bytes).expect("TTF válido");
    assert!(family.contains("Tinos"), "Familia detectada debe ser Tinos, obtuvo {family}");
    assert!(nextscan_core::validate_sfnt_font_bytes(b"<html>no soy fuente</html>").is_err());

    // 2. Caja rica con fuente TrueType incrustada, tildes en español y ajuste multilínea
    let edited = nextscan_core::apply_rich_text_box_on_pdf(
        &blank,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.18,
            width_norm: 0.45,
            height_norm: 0.10,
            font_size_pt: 11.5,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.1,
            word_spacing_pt: 0.2,
            text_rgb: [20, 30, 60],
            cover_background: true,
            cover_rgb: [248, 246, 240],
            family_class: "serif".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: Some(tinos_bytes),
            text: "Acción de tutela en San José de Cúcuta número 2026 con párrafo largo".to_string(),
        },
    )
    .expect("Caja rica con TTF incrustado debe funcionar");

    // 3. Inspección tipográfica detecta líneas, tamaño ~11.5 pt, tildes intactas y color de tinta
    let layout = nextscan_core::inspect_pdf_page_layout(&edited, 1).expect("Inspección layout");
    assert!(layout.len() >= 2, "El párrafo debe haberse ajustado en >= 2 líneas dentro de la caja");
    assert!(
        layout.iter().any(|l| l.text.contains("Acción") && l.text.contains("Cúcuta")),
        "El texto extraído debe conservar tildes exactas en español: {:?}",
        layout
    );
    assert!((layout[0].font_size_pt - 11.5).abs() < 0.25);
    assert_eq!([20, 30, 60], layout[0].color_rgb);

    // 4. Corrector elástico puro SIN texto (tapa una línea sin obligar a escribir encima)
    let whiteout_only = nextscan_core::apply_rich_text_box_on_pdf(
        &edited,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.50,
            width_norm: 0.70,
            height_norm: 0.025,
            font_size_pt: 12.0,
            line_spacing_mult: 1.2,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [0, 0, 0],
            cover_background: true,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: String::new(),
        },
    )
    .expect("Corrector elástico sin texto debe ser válido");

    // 5. Estampar imagen JPEG libre redimensionada sobre la página existente sin pérdida
    let sample_jpg = make_sample_jpeg(640, 480, [220, 235, 250]);
    let with_img = nextscan_core::stamp_image_on_pdf(
        &whiteout_only,
        &sample_jpg,
        nextscan_core::PdfImageOverlayRequest {
            page_1based: 1,
            x_norm: 0.55,
            y_norm: 0.65,
            width_norm: 0.32,
            height_norm: 0.20,
            keep_aspect_ratio: true,
            rotation_deg: 0.0,
        },
    )
    .expect("Estampar imagen redimensionada sobre página debe funcionar");
    assert_eq!(1, inspect_pdf_page_count(&with_img).expect("Sigue teniendo 1 página"));
}

#[test]
fn estampar_formas_flechas_casillas_y_sello_rapido_en_pdf_sin_rasterizar() {
    let mut pdf = build_blank_a4_pdf().expect("Página A4 base");
    for kind_code in 0..=6 {
        pdf = nextscan_core::stamp_shape_on_pdf(
            &pdf,
            nextscan_core::PdfShapeRequest {
                page_1based: 1,
                kind_code,
                x_norm: 0.08 + (kind_code as f32) * 0.11,
                y_norm: 0.18,
                width_norm: 0.10,
                height_norm: 0.08,
                stroke_rgb: [15, 23, 42],
                stroke_width_pt: 2.5,
                filled: kind_code <= 1,
                opacity: 1.0,
                fill_alpha: 0.16,
            },
        )
        .expect("Cada forma o casilla vectorial debe estamparse sin errores");
    }

    let with_stamp = nextscan_core::stamp_quick_stamp_on_pdf(
        &pdf,
        nextscan_core::PdfQuickStampRequest {
            page_1based: 1,
            x_norm: 0.45,
            y_norm: 0.55,
            width_norm: 0.36,
            height_norm: 0.12,
            color_rgb: [22, 163, 74],
            tilted: true,
            label: "APROBADO".to_string(),
            date_label: "27/12/2026".to_string(),
            family_class: "sans".to_string(),
            custom_ttf_bytes: None,
            rotation_deg: 0.0,
        },
    )
    .expect("Sello rápido con fecha e inclinación debe estamparse");

    assert_eq!(1, inspect_pdf_page_count(&with_stamp).expect("Sigue teniendo 1 página"));
    let doc = Document::load_mem(&with_stamp).expect("PDF con formas y sello debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let res_dict = doc.get_dictionary(res_ref).expect("Dict resources");
    let gs = res_dict.get(b"ExtGState").expect("ExtGState").as_dict().expect("Dict ExtGState");
    assert!(
        gs.iter().any(|(k, _)| k.starts_with(b"GSNextScanFl")),
        "Debe registrar el estado translúcido con prefijo GSNextScanFl"
    );
    assert!(
        gs.iter().any(|(k, _)| k.starts_with(b"GSNextScanStFill")),
        "Debe registrar el estado translúcido de relleno del sello rápido GSNextScanStFill"
    );
    let fonts = res_dict.get(b"Font").expect("Font").as_dict().expect("Dict Font");
    assert!(
        fonts.iter().any(|(k, _)| k.starts_with(b"FNextScanStB")),
        "Debe registrar fuente negrita del sello rápido con prefijo FNextScanStB"
    );
    assert!(
        fonts.iter().any(|(k, _)| k.starts_with(b"FNextScanStR")),
        "Debe registrar fuente de fecha del sello rápido con prefijo FNextScanStR"
    );
}

#[test]
fn v200_sobel_ocr_invisible_censura_destructiva_alineacion_y_saneamiento_funcionan() {
    // 1. Sobel detecta hoja blanca sobre escritorio claro texturizado (bajo contraste de brillo global)
    let (w, h) = (160u32, 120u32);
    let mut luma = vec![175u8; (w * h) as usize];
    for y in 18..102 {
        for x in 24..136 {
            let is_border = y <= 20 || y >= 99 || x <= 26 || x >= 133;
            luma[(y * w + x) as usize] = if is_border { 105 } else { 242 };
        }
    }
    let quad = detect_live_quad_luma(&luma, w, h).expect("Sobel debe detectar contorno sobre escritorio claro");
    assert!(quad.top_left.x > 0.08 && quad.top_left.x < 0.25);
    assert!(quad.bottom_right.x > 0.75 && quad.bottom_right.x < 0.92);

    // 2. Capa OCR invisible (3 Tr) incrusta palabras buscables sin alterar número de páginas
    let base = build_blank_a4_pdf().expect("PDF base A4");
    let searchable = nextscan_core::embed_invisible_ocr_layer_on_pdf(
        &base,
        1,
        &[
            nextscan_core::OcrWordBox {
                x_norm: 0.12,
                y_norm: 0.15,
                width_norm: 0.20,
                height_norm: 0.03,
                text: "Factura".to_string(),
            },
            nextscan_core::OcrWordBox {
                x_norm: 0.35,
                y_norm: 0.15,
                width_norm: 0.22,
                height_norm: 0.03,
                text: "2026".to_string(),
            },
        ],
    )
    .expect("Capa OCR invisible 3 Tr debe generarse");
    let extracted_ocr = extract_pdf_page_text(&searchable, 1).expect("Texto OCR extraíble");
    assert!(extracted_ocr.contains("Factura") && extracted_ocr.contains("2026"));

    // 3. Alineación vectorial nativa CENTER y JUSTIFY + deduplicación de /FontFile2
    let aligned = nextscan_core::apply_rich_text_box_on_pdf(
        &base,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.20,
            width_norm: 0.70,
            height_norm: 0.20,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [15, 23, 42],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 3,
            custom_ttf_bytes: None,
            text: "CONFIDENCIAL 99887766 contrato legal justificado".to_string(),
        },
    )
    .expect("Texto justificado nativo");
    assert!(extract_pdf_page_text(&aligned, 1).expect("Texto previo").contains("99887766"));

    // 4. Censura irreversible elimina físicamente el texto sensible de la zona redactada
    let redacted = nextscan_core::redact_regions_destructively_on_pdf(
        &aligned,
        1,
        &[nextscan_core::RedactionRectSpec {
            x_norm: 0.05,
            y_norm: 0.16,
            width_norm: 0.85,
            height_norm: 0.18,
        }],
    )
    .expect("Censura irreversible");
    let after_redact = extract_pdf_page_text(&redacted, 1).expect("Texto tras censura");
    assert!(!after_redact.contains("99887766"), "El texto censurado no debe permanecer en el PDF");

    // 5. Saneamiento en Modo Lectura Segura elimina /JS y /OpenAction conservando la página
    let mut dirty = Document::load_mem(&base).expect("Cargar base");
    if let Ok(cat_id) = dirty.trailer.get(b"Root").and_then(Object::as_reference) {
        if let Ok(Object::Dictionary(cat)) = dirty.get_object_mut(cat_id) {
            cat.set("OpenAction", Object::Dictionary(dictionary! { "S" => "JavaScript", "JS" => Object::string_literal("app.alert(1)") }));
        }
    }
    let mut dirty_bytes = Vec::new();
    dirty.save_to(&mut dirty_bytes).expect("Guardar PDF con JS");
    let safe_bytes = nextscan_core::sanitize_active_pdf_content(&dirty_bytes).expect("Saneamiento seguro");
    let safe_doc = Document::load_mem(&safe_bytes).expect("Abrir PDF saneado");
    let safe_cat_id = safe_doc.trailer.get(b"Root").expect("Root").as_reference().expect("Ref Root");
    let safe_cat = safe_doc.get_dictionary(safe_cat_id).expect("Catálogo");
    assert!(safe_cat.get(b"OpenAction").is_err(), "/OpenAction debe quedar eliminado");
}

#[test]
fn editar_o_borrar_texto_con_corrector_purga_texto_viejo_sin_efecto_cebolla() {
    let base = nextscan_core::build_blank_a4_pdf().expect("PDF A4 en blanco");
    let with_p1 = nextscan_core::apply_rich_text_box_on_pdf(
        &base,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.12,
            width_norm: 0.78,
            height_norm: 0.10,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 17, 20],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: "PARRAFO_VIEJO_BORRABLE".to_string(),
        },
    )
    .expect("Estampar párrafo 1");

    let with_both = nextscan_core::apply_rich_text_box_on_pdf(
        &with_p1,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.50,
            width_norm: 0.78,
            height_norm: 0.10,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 17, 20],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: "PARRAFO_CONSERVADO_INTACTO".to_string(),
        },
    )
    .expect("Estampar párrafo 2");

    // Borrado estructural de párrafo 1 con cover_background=true y texto vacío
    let after_erase = nextscan_core::apply_rich_text_box_on_pdf(
        &with_both,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.09,
            y_norm: 0.11,
            width_norm: 0.80,
            height_norm: 0.12,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 17, 20],
            cover_background: true,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: String::new(),
        },
    )
    .expect("Borrar párrafo 1");

    let extracted = extract_pdf_page_text(&after_erase, 1).expect("Extraer texto tras borrar");
    assert!(
        !extracted.contains("PARRAFO_VIEJO_BORRABLE"),
        "El texto borrado debe purgarse físicamente del stream PDF y no quedar debajo: {extracted}"
    );
    assert!(
        extracted.contains("PARRAFO_CONSERVADO_INTACTO"),
        "El resto de la hoja debe conservarse intacto: {extracted}"
    );
}

#[test]
fn formas_con_opacidad_personalizada_y_sello_rapido_con_fuente_ttf_incrustada() {
    let base = build_blank_a4_pdf().expect("PDF A4 base");
    let tinos_bytes = std::fs::read("../../app/src/main/assets/fonts/Tinos-Regular.ttf")
        .expect("Fuente Tinos-Regular.ttf debe existir en assets");

    let with_shape = nextscan_core::stamp_shape_on_pdf(
        &base,
        nextscan_core::PdfShapeRequest {
            page_1based: 1,
            kind_code: 1,
            x_norm: 0.15,
            y_norm: 0.20,
            width_norm: 0.30,
            height_norm: 0.18,
            stroke_rgb: [37, 99, 235],
            stroke_width_pt: 2.0,
            filled: true,
            opacity: 0.5,
            fill_alpha: 0.3,
        },
    )
    .expect("Forma translúcida con opacidad y relleno personalizados debe estamparse");

    let with_stamp = nextscan_core::stamp_quick_stamp_on_pdf(
        &with_shape,
        nextscan_core::PdfQuickStampRequest {
            page_1based: 1,
            x_norm: 0.45,
            y_norm: 0.52,
            width_norm: 0.40,
            height_norm: 0.14,
            color_rgb: [185, 28, 28],
            tilted: false,
            label: "VERIFICADO".to_string(),
            date_label: "2026-12-29".to_string(),
            family_class: "serif".to_string(),
            custom_ttf_bytes: Some(tinos_bytes),
            rotation_deg: 0.0,
        },
    )
    .expect("Sello rápido con TTF incrustada debe estamparse");

    let doc = Document::load_mem(&with_stamp).expect("PDF resultante debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let res_dict = doc.get_dictionary(res_ref).expect("Dict resources");
    let gs = res_dict.get(b"ExtGState").expect("ExtGState").as_dict().expect("Dict ExtGState");

    let mut saw_stroke_alpha = false;
    let mut saw_fill_alpha = false;
    for (k, v) in gs.iter() {
        let obj_id = v.as_reference().expect("Referencia ExtGState");
        let gdict = doc.get_dictionary(obj_id).expect("Diccionario ExtGState");
        let ca = match gdict.get(b"ca").expect("Clave ca") {
            Object::Real(f) => *f,
            Object::Integer(i) => *i as f32,
            other => panic!("Valor inesperado en ca: {other:?}"),
        };
        if k.starts_with(b"GSNextScanSt") && !k.starts_with(b"GSNextScanStFill") {
            assert!((ca - 0.5).abs() < 0.02, "Opacidad de trazo esperada ~0.5, obtenida {ca}");
            saw_stroke_alpha = true;
        }
        if k.starts_with(b"GSNextScanFl") {
            assert!((ca - 0.15).abs() < 0.02, "Opacidad efectiva de relleno esperada ~0.15, obtenida {ca}");
            saw_fill_alpha = true;
        }
    }
    assert!(saw_stroke_alpha, "Debe registrar ExtGState de opacidad de trazo GSNextScanSt*");
    assert!(saw_fill_alpha, "Debe registrar ExtGState de relleno GSNextScanFl*");

    let has_fontfile2 = doc.objects.values().any(|obj| {
        matches!(obj, Object::Dictionary(d) if d.has(b"FontFile2"))
    });
    assert!(has_fontfile2, "El sello rápido con TTF personalizada debe incrustar /FontFile2");
}

#[test]
fn edicion_sobre_pagina_con_rotate_90_y_cropbox_desplazado_mantiene_integridad() {
    let base = build_blank_a4_pdf().expect("PDF base A4");
    let mut doc = Document::load_mem(&base).expect("Abrir base");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    if let Ok(Object::Dictionary(page_dict)) = doc.get_object_mut(p1_id) {
        page_dict.set("Rotate", Object::Integer(90));
        page_dict.set(
            "CropBox",
            Object::Array(vec![
                40.0_f32.into(),
                50.0_f32.into(),
                555.0_f32.into(),
                792.0_f32.into(),
            ]),
        );
    }
    let mut rotated_bytes = Vec::new();
    doc.save_to(&mut rotated_bytes).expect("Guardar PDF rotado con CropBox");

    let with_text = nextscan_core::apply_rich_text_box_on_pdf(
        &rotated_bytes,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.12,
            y_norm: 0.18,
            width_norm: 0.72,
            height_norm: 0.12,
            font_size_pt: 13.0,
            line_spacing_mult: 1.2,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [15, 23, 42],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: true,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: "ROTACION_90_OK".to_string(),
        },
    )
    .expect("Estampar texto en página con /Rotate 90 y /CropBox");

    let with_shape = nextscan_core::stamp_shape_on_pdf(
        &with_text,
        nextscan_core::PdfShapeRequest {
            page_1based: 1,
            kind_code: 0,
            x_norm: 0.10,
            y_norm: 0.40,
            width_norm: 0.25,
            height_norm: 0.12,
            stroke_rgb: [22, 163, 74],
            stroke_width_pt: 2.0,
            filled: true,
            opacity: 0.9,
            fill_alpha: 0.2,
        },
    )
    .expect("Estampar forma sobre página rotada");

    assert_eq!(1, inspect_pdf_page_count(&with_shape).expect("Mantiene 1 página"));
    let reloaded = Document::load_mem(&with_shape).expect("Abrir PDF editado");
    let rp1 = *reloaded.get_pages().get(&1).expect("Página 1 recargada");
    let pdict = reloaded.get_dictionary(rp1).expect("Dict página recargada");
    assert_eq!(90, pdict.get(b"Rotate").expect("/Rotate").as_i64().expect("i64"));
    assert!(pdict.has(b"CropBox"), "/CropBox debe preservarse tras editar");
    let extracted = extract_pdf_page_text(&with_shape, 1).expect("Extraer texto");
    assert!(
        extracted.contains("ROTACION_90_OK"),
        "El texto estampado en hoja rotada debe poder extraerse: {extracted}"
    );
}

#[test]
fn comprimir_pdf_conserva_smask_firma_y_no_envuelve_dctdecode_en_flatedecode() {
    // Imagen sintética de alta entropía (1600x1200) para garantizar reducción real de peso
    let (w, h) = (1600u32, 1200u32);
    let mut photo = RgbImage::new(w, h);
    for y in 0..h {
        for x in 0..w {
            let r = ((x.wrapping_mul(37) ^ y.wrapping_mul(17)) & 0xFF) as u8;
            let g = ((x.wrapping_add(y.wrapping_mul(3)) * 13) & 0xFF) as u8;
            let b = ((x ^ (y >> 1)).wrapping_mul(29) & 0xFF) as u8;
            photo.put_pixel(x, y, Rgb([r, g, b]));
        }
    }
    let heavy_jpg = encode_rgb_jpeg(&photo, 92).expect("JPEG pesado válido");
    let base_pdf = build_pdf_from_jpegs(&[heavy_jpg]).expect("PDF base con foto JPEG");

    // Firma PNG transparente con canal alfa real
    let mut sig = RgbaImage::from_pixel(64, 24, Rgba([0, 0, 0, 0]));
    for x in 8..56 {
        sig.put_pixel(x, 12, Rgba([15, 23, 42, 255]));
        sig.put_pixel(x, 13, Rgba([15, 23, 42, 200]));
    }
    let mut sig_png = Vec::new();
    PngEncoder::new(&mut sig_png)
        .write_image(sig.as_raw(), 64, 24, image::ExtendedColorType::Rgba8)
        .expect("PNG de firma válido");

    let signed_pdf = stamp_signature_on_pdf(
        &base_pdf,
        &sig_png,
        PdfStampRequest {
            page_1based: 1,
            x_norm: 0.62,
            y_norm: 0.78,
            width_norm: 0.28,
            height_norm: 0.10,
            date_label: Some("2026-12-29".to_string()),
            rotation_deg: 0.0,
        },
    )
    .expect("Estampar firma transparente antes de comprimir");

    let compressed = compress_existing_pdf(&signed_pdf, 900, 62).expect("Compresión inteligente");
    assert!(
        compressed.len() < signed_pdf.len(),
        "La compresión debe reducir el tamaño real ({} vs {})",
        compressed.len(),
        signed_pdf.len()
    );

    let doc = Document::load_mem(&compressed).expect("PDF comprimido debe abrir con lopdf");
    let mut found_dct_photo = false;
    let mut found_smask_signature = false;

    for obj in doc.objects.values() {
        let Object::Stream(stream) = obj else { continue };
        let is_img = stream
            .dict
            .get(b"Subtype")
            .ok()
            .and_then(|o| o.as_name().ok())
            .is_some_and(|n| n == b"Image");
        if !is_img {
            continue;
        }
        if let Ok(Object::Reference(smask_id)) = stream.dict.get(b"SMask") {
            assert!(
                doc.objects.contains_key(smask_id),
                "La máscara de transparencia /SMask de la firma debe seguir existiendo tras comprimir"
            );
            found_smask_signature = true;
            continue;
        }
        if let Ok(filter) = stream.dict.get(b"Filter") {
            match filter {
                Object::Name(name) if name == b"DCTDecode" => {
                    assert!(
                        stream.content.starts_with(&[0xFF, 0xD8]),
                        "Un stream /DCTDecode debe conservar bytes JPEG puros sin envolver en FlateDecode"
                    );
                    found_dct_photo = true;
                }
                Object::Array(items) => {
                    let has_dct = items.iter().any(|o| o.as_name().ok() == Some(b"DCTDecode"));
                    let has_flate = items.iter().any(|o| o.as_name().ok() == Some(b"FlateDecode"));
                    assert!(
                        !(has_dct && has_flate),
                        "Prohibido envolver /DCTDecode dentro de /FlateDecode tras re-comprimir JPEG"
                    );
                }
                _ => {}
            }
        }
    }

    assert!(found_dct_photo, "Debe existir la imagen JPEG re-comprimida con /DCTDecode limpio");
    assert!(found_smask_signature, "Debe preservarse intacta la firma transparente con /SMask");
}

#[test]
fn pdf_rich_spans_exporta_negrita_y_color_parcial_en_mismo_parrafo() {
    let base = build_blank_a4_pdf().expect("PDF A4 base");
    let spans = nextscan_core::parse_rich_spans_compact_json(
        r#"[{"s":6,"e":17,"b":true,"c":14423100},{"s":18,"e":25,"i":true}]"#,
    );
    assert_eq!(2, spans.len(), "Debe decodificar exactamente 2 tramos parciales");
    assert_eq!(Some(true), spans[0].is_bold);
    assert_eq!(Some([220, 20, 60]), spans[0].text_rgb);
    assert_eq!(Some(true), spans[1].is_italic);

    let out = nextscan_core::apply_rich_text_box_with_spans_on_pdf(
        &base,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.22,
            width_norm: 0.75,
            height_norm: 0.14,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 24, 39],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: "Texto IMPORTANTE cursivo normal".to_string(),
        },
        &spans,
    )
    .expect("Exportación vectorial multi-estilo debe funcionar");

    let doc = Document::load_mem(&out).expect("PDF multi-estilo debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let fonts = doc
        .get_dictionary(res_ref)
        .expect("Dict resources")
        .get(b"Font")
        .expect("Font")
        .as_dict()
        .expect("Dict Font");
    let span_fonts = fonts.iter().filter(|(k, _)| k.starts_with(b"FNextScanSpan")).count();
    assert!(
        span_fonts >= 3,
        "Debe registrar >= 3 variantes tipográficas (Regular, Bold, Italic), obtuvo {span_fonts}"
    );
    let extracted = extract_pdf_page_text(&out, 1).expect("Extraer texto multi-estilo");
    assert!(extracted.contains("IMPORTANTE") && extracted.contains("cursivo"));
}

#[test]
fn pdf_layout_type0_cid_tj_kerning_y_capa_3tr_no_entrelaza_palabras_juridicas() {
    use lopdf::content::{Content, Operation};
    use lopdf::{Stream, StringFormat};

    let mut doc = Document::with_version("1.5");
    let pages_id = doc.new_object_id();
    let to_unicode_cmap = b"/CIDInit /ProcSet findresource begin
12 dict begin begincmap
/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def
/CMapName /Adobe-Identity-UCS def /CMapType 2 def
1 begincodespacerange <0000> <FFFF> endcodespacerange
13 beginbfchar
<0001> <0069> <0002> <006E> <0003> <006D> <0004> <0065> <0005> <0064>
<0006> <0061> <0007> <0074> <0008> <006F> <0009> <0063> <000A> <0075>
<000B> <006C> <000C> <0071> <000D> <0072>
endbfchar
endcmap CMapName currentdict /CMap defineresource pop end end";
    let cmap_id = doc.add_object(Stream::new(dictionary! {}, to_unicode_cmap.to_vec()));
    let cid_desc = doc.add_object(dictionary! {
        "Type" => "FontDescriptor",
        "FontName" => "ABCDEF+ArialMT",
        "Flags" => 32,
        "ItalicAngle" => 0,
        "StemV" => 80,
    });
    let cid_font = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "CIDFontType2",
        "BaseFont" => "ABCDEF+ArialMT",
        "DW" => 1000,
        // Anchos reales para CIDs 1..13 y ancho intencionalmente engañoso en CID 97 ('a')
        "W" => vec![
            Object::Integer(1),
            Object::Array(vec![240.into(), 556.into(), 833.into(), 556.into(), 556.into(), 556.into(), 278.into(), 556.into(), 500.into(), 556.into(), 222.into(), 556.into(), 333.into()]),
            Object::Integer(97),
            Object::Array(vec![980.into()]),
        ],
        "FontDescriptor" => cid_desc,
    });
    let type0_font = doc.add_object(dictionary! {
        "Type" => "Font",
        "Subtype" => "Type0",
        "BaseFont" => "ABCDEF+ArialMT",
        "Encoding" => "Identity-H",
        "DescendantFonts" => vec![Object::Reference(cid_font)],
        "ToUnicode" => cmap_id,
    });
    let encode_cid = |s: &str| -> Vec<u8> {
        let mut out = Vec::with_capacity(s.len() * 2);
        for ch in s.chars() {
            let cid: u16 = match ch {
                'i' => 1, 'n' => 2, 'm' => 3, 'e' => 4, 'd' => 5, 'a' => 6,
                't' => 7, 'o' => 8, 'c' => 9, 'u' => 10, 'l' => 11, 'q' => 12, 'r' => 13, _ => 1,
            };
            out.extend_from_slice(&cid.to_be_bytes());
        }
        out
    };
    let tj_word = |w: &str| -> Object {
        let mut arr = Vec::new();
        for (idx, ch) in w.chars().enumerate() {
            if idx > 0 { arr.push(Object::Integer(if idx % 2 == 0 { 4 } else { -3 })); }
            arr.push(Object::String(encode_cid(&ch.to_string()), StringFormat::Hexadecimal));
        }
        Object::Array(arr)
    };
    let ops = vec![
        Operation::new("BT", vec![]),
        Operation::new("Tf", vec!["F1".into(), 11.into()]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 72.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("inmediato")]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 126.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("de")]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 144.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("cualquier")]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 194.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("medida")]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 236.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("cautelar")]),
        // Capa OCR invisible 3 Tr superpuesta con ligero desplazamiento que antes entrelazaba letras
        Operation::new("Tr", vec![3.into()]),
        Operation::new("Tm", vec![1.into(), 0.into(), 0.into(), 1.into(), 146.into(), 700.into()]),
        Operation::new("TJ", vec![tj_word("cualquier")]),
        Operation::new("ET", vec![]),
    ];
    let content_id = doc.add_object(Stream::new(dictionary! {}, Content { operations: ops }.encode().expect("Encode content")));
    let resources_id = doc.add_object(dictionary! { "Font" => dictionary! { "F1" => type0_font } });
    let page_id = doc.add_object(dictionary! {
        "Type" => "Page", "Parent" => pages_id,
        "MediaBox" => vec![0.into(), 0.into(), 595.into(), 842.into()],
        "Resources" => resources_id, "Contents" => content_id,
    });
    doc.objects.insert(pages_id, Object::Dictionary(dictionary! { "Type" => "Pages", "Kids" => vec![page_id.into()], "Count" => 1 }));
    let catalog_id = doc.add_object(dictionary! { "Type" => "Catalog", "Pages" => pages_id });
    doc.trailer.set("Root", catalog_id);
    let mut pdf_bytes = Vec::new();
    doc.save_to(&mut pdf_bytes).expect("Guardar PDF Type0 CID");

    let lines = nextscan_core::inspect_pdf_page_layout(&pdf_bytes, 1).expect("Inspeccionar layout Type0 CID");
    assert_eq!(1, lines.len(), "Debe agrupar la línea visible en 1 renglón limpio");
    assert_eq!("inmediato de cualquier medida cautelar", lines[0].text);
}

#[test]
fn f1_vectorial_puro_font_scale_y_rotacion_libre_imagen_firma_sello_conserva_texto() {
    assert_eq!(0x1F, nextscan_core::jni_vector_ext::VECTOR_CAPABILITIES_MASK);

    let blank = build_blank_a4_pdf().expect("PDF A4 base");
    let with_base_text = add_text_annotation_on_pdf(
        &blank,
        PdfTextAnnotationRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.08,
            font_size_pt: 12.0,
            rgb_color: [17, 24, 39],
            cover_background: false,
            text: "TEXTO_VECTORIAL_ORIGINAL_F1".to_string(),
        },
    )
    .expect("Texto base vectorial");

    // 1. Tramo parcial con font_scale ("sc": 1.5 -> 12 pt * 1.5 = 18 pt)
    let spans = nextscan_core::parse_rich_spans_compact_json(r#"[{"s":6,"e":18,"b":true,"sc":1.5}]"#);
    assert_eq!(1, spans.len());
    assert!((spans[0].font_scale.expect("font_scale debe parsearse") - 1.5).abs() < 0.01);

    let with_scaled = nextscan_core::apply_rich_text_box_with_spans_on_pdf(
        &with_base_text,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.20,
            width_norm: 0.78,
            height_norm: 0.14,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 24, 39],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: None,
            text: "Texto DESTACADO_F1 normal".to_string(),
        },
        &spans,
    )
    .expect("Texto con font_scale debe exportarse vectorial");

    // 2. Imagen rotada 35° en vector puro
    let sample_jpg = make_sample_jpeg(160, 120, [210, 225, 245]);
    let with_rot_img = nextscan_core::stamp_image_on_pdf(
        &with_scaled,
        &sample_jpg,
        nextscan_core::PdfImageOverlayRequest {
            page_1based: 1,
            x_norm: 0.55,
            y_norm: 0.42,
            width_norm: 0.30,
            height_norm: 0.18,
            keep_aspect_ratio: true,
            rotation_deg: 35.0,
        },
    )
    .expect("Imagen rotada vectorial");

    // 3. Firma + fecha rotada -22° solidariamente
    let mut sig = RgbaImage::from_pixel(64, 24, Rgba([0, 0, 0, 0]));
    for x in 8..56 {
        sig.put_pixel(x, 12, Rgba([15, 23, 42, 255]));
    }
    let mut sig_png = Vec::new();
    PngEncoder::new(&mut sig_png)
        .write_image(sig.as_raw(), 64, 24, image::ExtendedColorType::Rgba8)
        .expect("PNG de firma válido");
    let with_rot_sig = stamp_signature_on_pdf(
        &with_rot_img,
        &sig_png,
        PdfStampRequest {
            page_1based: 1,
            x_norm: 0.12,
            y_norm: 0.68,
            width_norm: 0.32,
            height_norm: 0.10,
            date_label: Some("Firmado F1".to_string()),
            rotation_deg: -22.0,
        },
    )
    .expect("Firma rotada vectorial");

    // 4. Sello rápido con rotation_deg = 45° prevaleciendo sobre tilted = true
    let final_pdf = nextscan_core::stamp_quick_stamp_on_pdf(
        &with_rot_sig,
        nextscan_core::PdfQuickStampRequest {
            page_1based: 1,
            x_norm: 0.52,
            y_norm: 0.72,
            width_norm: 0.36,
            height_norm: 0.10,
            color_rgb: [22, 163, 74],
            tilted: true,
            label: "APROBADO".to_string(),
            date_label: "02/01/2027".to_string(),
            family_class: "sans".to_string(),
            custom_ttf_bytes: None,
            rotation_deg: 45.0,
        },
    )
    .expect("Sello rotado vectorial");

    // Verificación de operadores vectoriales reales (Tf 12 & 18 + matrices cm de 35°, -22° y 45°)
    let doc = Document::load_mem(&final_pdf).expect("PDF final debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let content_bytes = doc.get_page_content(p1_id).expect("Streams de página 1");
    let content = lopdf::content::Content::decode(&content_bytes).expect("Decodificar operadores PDF");

    let mut has_tf_12 = false;
    let mut has_tf_18 = false;
    let mut has_cm_35 = false;
    let mut has_cm_neg22 = false;
    let mut has_cm_45 = false;

    let to_f32 = |o: &Object| -> Option<f32> {
        match o {
            Object::Real(v) => Some(*v),
            Object::Integer(v) => Some(*v as f32),
            _ => None,
        }
    };

    for op in &content.operations {
        if op.operator == "Tf" && op.operands.len() >= 2 {
            if let Some(sz) = to_f32(&op.operands[1]) {
                if (sz - 12.0).abs() < 0.05 { has_tf_12 = true; }
                if (sz - 18.0).abs() < 0.05 { has_tf_18 = true; }
            }
        } else if op.operator == "cm" && op.operands.len() >= 4 {
            if let (Some(a), Some(b)) = (to_f32(&op.operands[0]), to_f32(&op.operands[1])) {
                let rad35 = (-35.0_f32).to_radians();
                if (a - rad35.cos()).abs() < 0.01 && (b - rad35.sin()).abs() < 0.01 { has_cm_35 = true; }
                let rad_m22 = (22.0_f32).to_radians();
                if (a - rad_m22.cos()).abs() < 0.01 && (b - rad_m22.sin()).abs() < 0.01 { has_cm_neg22 = true; }
                let rad45 = (-45.0_f32).to_radians();
                if (a - rad45.cos()).abs() < 0.01 && (b - rad45.sin()).abs() < 0.01 { has_cm_45 = true; }
            }
        }
    }

    assert!(has_tf_12, "Debe emitir tamaño base 12 pt en Tf");
    assert!(has_tf_18, "Debe emitir tamaño escalado 18 pt (1.5x) en Tf");
    assert!(has_cm_35, "Debe emitir matriz cm de rotación 35° para la imagen");
    assert!(has_cm_neg22, "Debe emitir matriz cm de rotación -22° para la firma");
    assert!(has_cm_45, "Debe emitir matriz cm de rotación 45° para el sello rápido");

    // Verificación no destructiva: el texto vectorial original y el nuevo siguen siendo extraíbles
    let extracted = extract_pdf_page_text(&final_pdf, 1).expect("Texto extraíble tras composición F-1");
    assert!(extracted.contains("TEXTO_VECTORIAL_ORIGINAL_F1"), "Texto original debe conservarse vectorial: {extracted}");
    assert!(extracted.contains("DESTACADO_F1"), "Texto escalado debe conservarse vectorial: {extracted}");
}

#[test]
fn f2_tramos_doble_fuente_ttf_incrusta_regular_y_bold_y_cursiva_con_sesgo() {
    let blank = build_blank_a4_pdf().expect("PDF A4 base");
    let arimo_reg = std::fs::read("../../app/src/main/assets/fonts/Arimo-Regular.ttf")
        .expect("Fuente de fábrica Arimo-Regular.ttf debe existir");
    let arimo_bold = std::fs::read("../../app/src/main/assets/fonts/Arimo-Bold.ttf")
        .expect("Fuente de fábrica Arimo-Bold.ttf debe existir");

    let text = "Texto normal NEGRITA cursiva ambas";
    let spans = nextscan_core::parse_rich_spans_compact_json(
        r#"[{"s":13,"e":20,"b":true},{"s":21,"e":28,"i":true},{"s":29,"e":34,"b":true,"i":true}]"#,
    );
    assert_eq!(3, spans.len());

    let out = nextscan_core::apply_rich_text_box_with_spans_dual_font_on_pdf(
        &blank,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.22,
            width_norm: 0.78,
            height_norm: 0.14,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 24, 39],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "sans".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: Some(arimo_reg),
            text: text.to_string(),
        },
        &spans,
        Some(&arimo_bold),
    )
    .expect("Exportación vectorial dual TrueType F-2 debe funcionar");

    let doc = Document::load_mem(&out).expect("PDF F-2 debe abrir con lopdf");
    let mut font_file_hashes = std::collections::BTreeSet::new();
    for obj in doc.objects.values() {
        if let Object::Stream(stream) = obj {
            if let Ok(Object::String(hash_bytes, _)) = stream.dict.get(b"NextScanFontHash") {
                font_file_hashes.insert(hash_bytes.clone());
            }
        }
    }
    assert_eq!(
        2,
        font_file_hashes.len(),
        "Debe incrustar exactamente 2 flujos /FontFile2 distintos (Regular y Bold deduplicados por FNV-1a)"
    );

    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let fonts = doc
        .get_dictionary(res_ref)
        .expect("Dict resources")
        .get(b"Font")
        .expect("Font")
        .as_dict()
        .expect("Dict Font");
    for (_, v) in fonts.iter() {
        let fid = v.as_reference().expect("Ref fuente");
        let fdict = doc.get_dictionary(fid).expect("Dict fuente");
        let base_font = fdict.get(b"BaseFont").expect("BaseFont").as_name().expect("Name BaseFont");
        assert!(
            base_font != b"Helvetica-Bold" && base_font != b"Helvetica-Oblique" && base_font != b"Helvetica-BoldOblique",
            "No debe degradar a Base-14 cuando existen Regular+Bold TrueType: {:?}",
            String::from_utf8_lossy(base_font)
        );
    }

    let content_bytes = doc.get_page_content(p1_id).expect("Streams página 1");
    let content = lopdf::content::Content::decode(&content_bytes).expect("Decodificar operadores");
    let has_italic_skew = content.operations.iter().any(|op| {
        op.operator == "Tm"
            && op.operands.len() >= 6
            && matches!(op.operands[2], Object::Real(v) if (v - 0.2126).abs() < 0.005)
    });
    assert!(has_italic_skew, "Los tramos cursivos con TrueType deben emitir matriz Tm con sesgo 0.2126");

    let extracted = extract_pdf_page_text(&out, 1).expect("Extraer texto F-2");
    assert!(extracted.contains("NEGRITA") && extracted.contains("cursiva") && extracted.contains("ambas"));
}

#[test]
fn f2_fuente_unica_sin_bold_conserva_contraste_negrita() {
    let blank = build_blank_a4_pdf().expect("PDF A4 base");
    let cousine_reg = std::fs::read("../../app/src/main/assets/fonts/Cousine-Regular.ttf")
        .expect("Fuente de fábrica Cousine-Regular.ttf debe existir");
    let spans = nextscan_core::parse_rich_spans_compact_json(r#"[{"s":6,"e":13,"b":true}]"#);

    let out = nextscan_core::apply_rich_text_box_with_spans_dual_font_on_pdf(
        &blank,
        nextscan_core::RichTextBoxRequest {
            page_1based: 1,
            x_norm: 0.10,
            y_norm: 0.22,
            width_norm: 0.78,
            height_norm: 0.14,
            font_size_pt: 12.0,
            line_spacing_mult: 1.25,
            char_spacing_pt: 0.0,
            word_spacing_pt: 0.0,
            text_rgb: [17, 24, 39],
            cover_background: false,
            cover_rgb: [255, 255, 255],
            family_class: "mono".to_string(),
            is_bold: false,
            is_italic: false,
            alignment_code: 0,
            custom_ttf_bytes: Some(cousine_reg),
            text: "Texto NEGRITA normal".to_string(),
        },
        &spans,
        None,
    )
    .expect("Fuente de peso único sin Bold debe conservar contraste en negrita");

    let doc = Document::load_mem(&out).expect("PDF Cousine F-2 debe abrir con lopdf");
    let p1_id = *doc.get_pages().get(&1).expect("Página 1");
    let res_ref = doc
        .get_dictionary(p1_id)
        .expect("Dict página")
        .get(b"Resources")
        .expect("Resources")
        .as_reference()
        .expect("Ref resources");
    let fonts = doc
        .get_dictionary(res_ref)
        .expect("Dict resources")
        .get(b"Font")
        .expect("Font")
        .as_dict()
        .expect("Dict Font");

    let mut has_base14_courier_bold = false;
    let mut has_embedded_cousine = false;
    for (_, v) in fonts.iter() {
        let fid = v.as_reference().expect("Ref fuente");
        let fdict = doc.get_dictionary(fid).expect("Dict fuente");
        let base_font = fdict.get(b"BaseFont").expect("BaseFont").as_name().expect("Name BaseFont");
        if base_font == b"Courier-Bold" {
            has_base14_courier_bold = true;
        }
        if base_font.starts_with(b"NextScanCousine") {
            has_embedded_cousine = true;
        }
    }
    assert!(has_embedded_cousine, "El texto regular debe usar Cousine TrueType incrustada");
    assert!(
        has_base14_courier_bold,
        "Sin archivo Bold separado, el tramo en negrita debe recurrir a Courier-Bold para conservar grosor real"
    );
}


