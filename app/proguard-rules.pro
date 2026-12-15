# ==============================================================================
# Reglas R8 / ProGuard de producción — NextTools (AGP 9.1.1 · R8 Full Mode)
# Objetivo: máxima reducción de código y recursos con compatibilidad total en
# Android 8–16 (API 26–36) sin afectar Jetpack Compose, CameraX, ZXing,
# SplashScreen, ProfileInstaller ni librerías nativas (.so / JNI).
# ==============================================================================

# ------------------------------------------------------------------------------
# 1. Trazabilidad segura en Play Console (mapping.txt sin filtrar nombres reales)
# ------------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ------------------------------------------------------------------------------
# 2. Optimización agresiva segura de R8 (máxima compactación DEX)
# ------------------------------------------------------------------------------
-repackageclasses 'o'
-allowaccessmodification

# Elimina código exclusivo de depuración en compilaciones Release (OWASP MASVS-CODE)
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

# ------------------------------------------------------------------------------
# 3. Librerías nativas (JNI / NDK .so) y anotaciones @Keep
# Protege libandroidx.graphics.path.so, libimage_processing_util_jni.so y
# libsurface_util_jni.so en todas las arquitecturas ABI.
# ------------------------------------------------------------------------------
-keepclasseswithmembernames,includedescriptorclasses class * {
    native <methods>;
}
-keep @androidx.annotation.Keep class * { *; }
-keepclassmembers class * {
    @androidx.annotation.Keep *;
}

# ------------------------------------------------------------------------------
# 4. Jetpack Compose, Material 3, Lifecycle ViewModels y Parcelable (rememberSaveable)
# ------------------------------------------------------------------------------
# Constructores de ViewModel/AndroidViewModel invocados por ViewModelProvider
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}

# Preserva CREATOR de Parcelable para restauración de estado sin BadParcelableException
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}

# Compatibilidad de rutas vectoriales Compose en Android 8–13 (libandroidx.graphics.path.so)
-keep class androidx.graphics.path.PathIteratorPreApi34Impl { *; }
-keep class androidx.graphics.path.ConicConverter { *; }

# ------------------------------------------------------------------------------
# 5. CameraX 1.4.x (compatibilidad multi-fabricante: Xiaomi, Samsung, Pixel, Motorola)
# ------------------------------------------------------------------------------
# Proveedores de configuración Camera2 instanciados por reflexión en ProcessCameraProvider
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider { *; }
-keep class * implements androidx.camera.core.CameraXConfig$Provider {
    public <init>();
    public androidx.camera.core.CameraXConfig getCameraXConfig();
}

# Dispositivos quirks específicos de OEM (evita congelamientos y pantallas negras en HAL de cámara)
-keep class * implements androidx.camera.core.impl.Quirk { *; }
-keep class androidx.camera.core.impl.QuirkSettingsLoader { *; }

# Vista previa nativa PreviewView y puentes JNI de procesamiento de fotogramas
-keepclassmembers class androidx.camera.view.PreviewView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep class androidx.camera.core.ImageProcessingUtil { *; }
-keep class androidx.camera.core.impl.utils.SurfaceUtil { *; }

# ------------------------------------------------------------------------------
# 6. AndroidX Core SplashScreen, Baseline Profiles y Jetpack App Startup
# ------------------------------------------------------------------------------
-keep class * implements androidx.startup.Initializer {
    public <init>();
}
-keep class androidx.profileinstaller.ProfileInstallReceiver { *; }
-keep class androidx.profileinstaller.ProfileInstallerInitializer { *; }

# ------------------------------------------------------------------------------
# 7. Kotlin Coroutines (ServiceLoader del dispatcher principal Android)
# ------------------------------------------------------------------------------
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }

# ------------------------------------------------------------------------------
# 8. Componentes Android del Manifiesto (Widget, TileService y Receiver interno)
# ------------------------------------------------------------------------------
-keep public class com.nexttools.app.widget.NextToolsWidgetProvider {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsSosTileService {
    public <init>();
}
-keep public class com.nexttools.app.core.notification.NotificationActionReceiver {
    public <init>();
}

# ------------------------------------------------------------------------------
# 9. ZXing Core 100 % offline (preserva enums de EnumMap y silencia clases J2SE)
# ------------------------------------------------------------------------------
-keepclassmembers enum com.google.zxing.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn com.google.zxing.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**
