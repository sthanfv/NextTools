# ==============================================================================
# Reglas R8 / ProGuard de producción — NextTools (AGP 9.1.1 · R8 Full Mode)
# Objetivo: reducción máxima de código y recursos sin comprometer librerías
# nativas (JNI), CameraX, ZXing, ProfileInstaller ni componentes del sistema.
# ==============================================================================

# 1. Trazabilidad en Play Console (mapping.txt) sin filtrar nombres reales de archivos
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# 2. Optimización agresiva segura de R8 (reempaquetado de clases y ampliación de visibilidad)
-repackageclasses 'o'
-allowaccessmodification

# 3. Eliminación de código de depuración en Release (OWASP MASVS-CODE)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
-assumenosideeffects class android.os.StrictMode {
    public static void setThreadPolicy(...);
    public static void setVmPolicy(...);
}

# 4. Blindaje estricto de librerías nativas y métodos JNI (Android NDK / bibliotecas .so)
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}

# 5. Conservación explícita de símbolos anotados con @Keep
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# 6. CameraX (Camera2Config / QuirkSettings / PreviewView) bajo R8 Full Mode
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider {
    public <init>();
    public androidx.camera.core.CameraXConfig getCameraXConfig();
}
-keepclassmembers class androidx.camera.view.PreviewView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# 7. Baseline Profiles y Jetpack App Startup (ProfileInstallerInitializer / Receiver)
-keep class * implements androidx.startup.Initializer {
    public <init>();
}
-keep class androidx.profileinstaller.ProfileInstallReceiver { *; }

# 8. Componentes Android declarados en AndroidManifest (Widget, TileService y Receiver interno)
-keep public class com.nexttools.app.widget.NextToolsWidgetProvider {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsSosTileService {
    public <init>();
}
-keep public class com.nexttools.app.core.notification.NotificationActionReceiver {
    public <init>();
}

# 9. ZXing Core 100 % offline (preserva enums usados en EnumMap y silencia clases AWT/J2SE inexistentes en Android)
-keepclassmembers enum com.google.zxing.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn com.google.zxing.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
