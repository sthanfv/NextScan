//! Errores tipados del motor nativo NextScan (100 % en español, cero fallas silenciosas).

use std::fmt;

/// Error determinista devuelto por todas las operaciones ópticas y de PDF de `nextscan-core`.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ScanError {
    /// Los bytes recibidos no corresponden a una imagen válida o están corruptos.
    ImagenCorrupta(String),
    /// La imagen supera los límites seguros de dimensiones o memoria del dispositivo.
    LimiteMemoriaExcedido(String),
    /// Las 4 esquinas de recorte son inválidas, degeneradas o fuera de rango.
    EsquinasInvalidas(String),
    /// El archivo PDF recibido está dañado, vacío o cifrado de forma no soportada.
    PdfCorrupto(String),
    /// El índice o rango de páginas solicitado está fuera de los límites del documento.
    PaginaFueraDeRango(String),
    /// Se intentó generar o guardar un documento sin páginas válidas.
    SinPaginas(String),
    /// Fallo al codificar la salida JPEG o PDF.
    ErrorCodificacion(String),
}

impl ScanError {
    /// Devuelve un mensaje claro en español apto para mostrarse directamente al usuario.
    pub fn mensaje_usuario(&self) -> &str {
        match self {
            Self::ImagenCorrupta(m)
            | Self::LimiteMemoriaExcedido(m)
            | Self::EsquinasInvalidas(m)
            | Self::PdfCorrupto(m)
            | Self::PaginaFueraDeRango(m)
            | Self::SinPaginas(m)
            | Self::ErrorCodificacion(m) => m.as_str(),
        }
    }
}

impl fmt::Display for ScanError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(self.mensaje_usuario())
    }
}

impl std::error::Error for ScanError {}

impl From<jni::errors::Error> for ScanError {
    fn from(err: jni::errors::Error) -> Self {
        Self::ErrorCodificacion(format!("Error interno JNI al procesar referencias locales: {err}"))
    }
}

/// Alias estándar de resultado para todas las operaciones del núcleo.
pub type ScanResult<T> = Result<T, ScanError>;
