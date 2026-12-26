# Reglas R8 estrictas para NextScan (protección JNI del motor nativo Rust + CameraX)
-keep class com.nextscan.app.data.nativebridge.NextScanNativeBridge {
    native <methods>;
}
-keepclassmembers class com.nextscan.app.data.nativebridge.NextScanNativeBridge {
    *;
}
-dontwarn java.lang.invoke.StringConcatFactory
