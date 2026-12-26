# Reglas R8 estrictas para NextScan (protección JNI del motor nativo Rust + Tesseract4Android + CameraX)
-keep class com.nextscan.app.data.nativebridge.NextScanNativeBridge {
    native <methods>;
}
-keepclassmembers class com.nextscan.app.data.nativebridge.NextScanNativeBridge {
    *;
}
# Protección JNI obligatoria para OCR local Tesseract / Leptonica en builds release minificados
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
-keep class com.nextscan.app.domain.model.** { *; }
-dontwarn java.lang.invoke.StringConcatFactory
