# ==============================================================================
# Reglas R8 / ProGuard de producción — NextTools (AGP 9.1.1 · R8 Full Mode)
# Objetivo: máxima reducción de código DEX y huella del APK con compatibilidad
# total en Android 8–16 (API 26–36) sin afectar Jetpack Compose, CameraX,
# ZXing, SplashScreen, ProfileInstaller, trazas Perfetto ni librerías .so/JNI.
# ==============================================================================

# ------------------------------------------------------------------------------
# 1. Trazabilidad segura en Play Console (mapping.txt sin filtrar nombres reales)
# ------------------------------------------------------------------------------
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ------------------------------------------------------------------------------
# 2. Compactación DEX agresiva y eliminación de código de depuración (MASVS-CODE)
# ------------------------------------------------------------------------------
-repackageclasses 'o'
-allowaccessmodification

# Plegado constante de BuildConfig.DEBUG en Release para podar ramas de depuración
-assumevalues class com.nexttools.app.BuildConfig {
    public static final boolean DEBUG return false;
}

# Elimina logs informativos/debug y ramas protegidas por Log.isLoggable en Release
# (conserva Log.w y Log.e; NUNCA eliminar android.os.Trace usado por Macrobenchmark 120 FPS)
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
-assumevalues class android.util.Log {
    public static boolean isLoggable(java.lang.String, int) return false;
}
-assumenosideeffects class android.os.StrictMode {
    public static void setThreadPolicy(...);
    public static void setVmPolicy(...);
}

# Elimina comprobaciones de nulidad con cadenas de nombre de parámetro generadas por kotlinc
# (conserva checkNotNull(Object) explícito de '!!' para preservar la semántica de seguridad)
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
    public static void checkParameterIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullParameter(java.lang.Object, java.lang.String);
    public static void checkExpressionValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkNotNullExpressionValue(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String);
    public static void checkReturnedValueIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String);
    public static void checkFieldIsNotNull(java.lang.Object, java.lang.String, java.lang.String);
}

# Elimina cadenas de inspección y depuración interna de Compose y Coroutines en Release
-assumenosideeffects class androidx.compose.runtime.ComposerKt {
    public static void sourceInformation(...);
    public static void sourceInformationMarkerStart(...);
    public static void sourceInformationMarkerEnd(...);
    public static void traceEventStart(...);
    public static void traceEventEnd();
}
-assumevalues class androidx.compose.runtime.ComposerKt {
    public static boolean isTraceInProgress() return false;
}
-assumevalues class androidx.compose.ui.platform.InspectableValueKt {
    public static boolean isDebugInspectorInfoEnabled() return false;
}
-assumevalues class kotlinx.coroutines.DebugKt {
    public static final boolean getDEBUG() return false;
    public static final boolean getASSERTIONS_ENABLED() return false;
    public static final boolean getRECOVER_STACK_TRACES() return false;
}

# Elimina trazas verbosas internas de CameraX conservando advertencias y errores críticos
-assumenosideeffects class androidx.camera.core.Logger {
    public static void d(...);
    public static void i(...);
}
-assumevalues class androidx.camera.core.Logger {
    public static boolean isDebugEnabled(...) return false;
    public static boolean isInfoEnabled(...) return false;
}

# ------------------------------------------------------------------------------
# 3. Librerías nativas (JNI / NDK .so) y anotaciones @Keep
# Protege firmas exactas JNI para libandroidx.graphics.path.so,
# libimage_processing_util_jni.so y libsurface_util_jni.so en todas las ABIs.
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
# Constructores de ViewModel/AndroidViewModel invocados por ViewModelProvider (solo clases usadas)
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

# Puentes JNI estrictos de rutas vectoriales Compose en Android 8–13 (libandroidx.graphics.path.so)
-keepclasseswithmembernames,includedescriptorclasses class androidx.graphics.path.PathIteratorPreApi34Impl {
    native <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class androidx.graphics.path.ConicConverter {
    native <methods>;
}

# ------------------------------------------------------------------------------
# 5. CameraX 1.4.x (compatibilidad OEM multi-fabricante con recorte de código muerto)
# ------------------------------------------------------------------------------
# Proveedores Camera2 instanciados por reflexión en ProcessCameraProvider (contrato exacto)
-keep class androidx.camera.camera2.Camera2Config$DefaultProvider {
    public <init>();
    public androidx.camera.core.CameraXConfig getCameraXConfig();
}
-keep,allowshrinking class * implements androidx.camera.core.CameraXConfig$Provider {
    public <init>();
    public androidx.camera.core.CameraXConfig getCameraXConfig();
}

# Conserva únicamente los quirks OEM alcanzables por Preview/ImageAnalysis y permite a R8
# podar los quirks huérfanos de vídeo/captura y ofuscar sus nombres largos en classes.dex
-keep,allowshrinking,allowobfuscation class * implements androidx.camera.core.impl.Quirk {
    <init>(...);
}
-keep,allowshrinking class androidx.camera.core.impl.QuirkSettingsLoader {
    public <init>();
    public androidx.camera.core.impl.QuirkSettings apply(android.content.Context);
}

# Vista previa PreviewView y puentes JNI estrictos (permite podar conversores JPEG/RGB no usados)
-keepclassmembers class androidx.camera.view.PreviewView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
}
-keepclasseswithmembernames,includedescriptorclasses class androidx.camera.core.ImageProcessingUtil {
    native <methods>;
}
-keepclasseswithmembernames,includedescriptorclasses class androidx.camera.core.impl.utils.SurfaceUtil {
    native <methods>;
}

# ------------------------------------------------------------------------------
# 6. AndroidX Core SplashScreen, Baseline Profiles y Jetpack App Startup
# ------------------------------------------------------------------------------
-keep,allowshrinking class * implements androidx.startup.Initializer {
    public <init>();
}
-keep class androidx.profileinstaller.ProfileInstallReceiver {
    public <init>();
}
-keep class androidx.profileinstaller.ProfileInstallerInitializer {
    public <init>();
}

# ------------------------------------------------------------------------------
# 7. Kotlin Coroutines (ServiceLoader del dispatcher principal Android)
# ------------------------------------------------------------------------------
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory {
    public <init>();
}

# ------------------------------------------------------------------------------
# 8. Componentes Android del Manifiesto (Widget, TileService y Receiver interno)
# ------------------------------------------------------------------------------
-keep public class com.nexttools.app.widget.NextToolsWidgetProvider {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsSosTileService {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsQrTileService {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsFirewallTileService {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsQuickCheckTileService {
    public <init>();
}
-keep public class com.nexttools.app.core.notification.NotificationActionReceiver {
    public <init>();
}
-keep public class com.nexttools.app.service.LocalFirewallVpnService {
    public <init>();
}
-keep public class com.nexttools.app.service.FirewallPersistenceReceiver {
    public <init>();
}
-keep public class com.nexttools.app.service.NextToolsProactiveJobService {
    public <init>();
}
-keep public class com.nexttools.app.service.ApkInstallStatusReceiver {
    public <init>();
}

# ------------------------------------------------------------------------------
# 9. ZXing Core 100 % offline (solo values() para EnumMap, ofuscación segura y sin J2SE)
# ------------------------------------------------------------------------------
-keepclassmembers,allowobfuscation enum com.google.zxing.** {
    public static **[] values();
}
-dontwarn com.google.zxing.**
-dontwarn java.awt.**
-dontwarn javax.imageio.**

# ------------------------------------------------------------------------------
# 10. Android Frame Pacing (Swappy) y puente nativo 120 FPS para visor CameraX
# ------------------------------------------------------------------------------
-keep,allowshrinking class com.google.androidgamesdk.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class com.nexttools.app.data.scanner.SwappyNativeBridge {
    native <methods>;
}

# ------------------------------------------------------------------------------
# 11. Shizuku 13.1.5 y UserService AIDL (Nivel 2 opcional, instanciado por IPC)
# ------------------------------------------------------------------------------
-keep class rikka.shizuku.ShizukuProvider {
    public <init>();
}
-keep,allowshrinking class rikka.shizuku.** { *; }
-keep,allowshrinking class moe.shizuku.server.** { *; }
-keep class com.nexttools.app.core.privilege.IShellUserService** { *; }
-keep class com.nexttools.app.core.privilege.ShizukuShellUserService {
    public <init>();
    public <init>(android.content.Context);
    public void destroy();
    public java.lang.String executeCommand(java.lang.String);
}
-dontwarn rikka.shizuku.**
-dontwarn moe.shizuku.**
