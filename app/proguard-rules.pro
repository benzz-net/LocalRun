# Pertahankan jembatan JNI agar tidak dihapus atau di-obfuscate saat R8/ProGuard aktif
-keep class com.localrun.app.RustBridge {
    public *;
    native <methods>;
}

-keep class com.localrun.app.RustBridge$* {
    *;
}

-keep class com.localrun.app.RunnerForegroundService {
    *;
}

-keepattributes Signature,InnerClasses,EnclosingMethod
