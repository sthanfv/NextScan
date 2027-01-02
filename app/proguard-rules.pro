# Reglas R8 (Full Mode) optimizadas para NextScan
# Protegen la frontera JNI (Rust libnextscan_core.so + Tesseract4Android + Leptonica) sin impedir el tree-shaking.

# 1. Salvaguarda JNI global: preserva nombre de clase, firma y tipos de descriptor en todo método native alcanzable
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# 2. Motor nativo Rust (libnextscan_core.so): conserva siempre la clase puente y los 39 métodos external JNI
-keep,includedescriptorclasses class com.nextscan.app.data.nativebridge.NextScanNativeBridge {
    native <methods>;
    private native int nativeGetVectorCapabilities();
    private native byte[] nativeApplyRichTextBoxAlignedOnPdf(byte[], int, float[], int, boolean, int, java.lang.String, boolean, boolean, int, byte[], java.lang.String);
    private native byte[] nativeApplyRichTextBoxSpannedOnPdf(byte[], int, float[], int, boolean, int, java.lang.String, boolean, boolean, int, byte[], java.lang.String, java.lang.String);
    private native byte[] nativeApplyRichTextBoxSpannedDualFontOnPdf(byte[], int, float[], int, boolean, int, java.lang.String, boolean, boolean, int, byte[], byte[], java.lang.String, java.lang.String);
    private native byte[] nativeStampImageRotatedOnPdf(byte[], byte[], int, float[], boolean, float);
    private native byte[] nativeStampSignatureRotatedOnPdf(byte[], byte[], int, float, float, float, float, java.lang.String, float);
    private native byte[] nativeStampQuickStampRotatedOnPdf(byte[], int, float[], int, boolean, java.lang.String, java.lang.String, java.lang.String, byte[], float);
}

# 3. OCR local Tesseract4Android (libtesseract.so) y Leptonica (libleptonica.so)
# El AAR de tesseract4android 4.9.0 no incluye proguard.txt propio; se blindan solo clases alcanzables y callbacks C++.
-keepclasseswithmembernames,includedescriptorclasses class com.googlecode.tesseract.android.** {
    native <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class com.googlecode.leptonica.android.** {
    native <methods>;
}

# Callback invocado desde C++ en TessBaseAPI.nativeClassInit() vía GetMethodID("onProgressValues", "(IIIIIIIII)V")
-keepclassmembers class com.googlecode.tesseract.android.TessBaseAPI {
    protected void onProgressValues(int, int, int, int, int, int, int, int, int);
}

# Tipos de progreso usados por el callback JNI si se registra un ProgressNotifier
-keep class com.googlecode.tesseract.android.TessBaseAPI$ProgressValues { *; }
-keep interface com.googlecode.tesseract.android.TessBaseAPI$ProgressNotifier { *; }

# 4. Eliminación total de logs de depuración y diagnóstico en compilaciones release (evita fuga de rutas/metadatos en logcat)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}

# 5. Diagnóstico seguro en producción: conserva números de línea sin exponer nombres de archivos fuente internos
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 6. Compatibilidad de bytecode JDK 17 con R8
-dontwarn java.lang.invoke.StringConcatFactory
