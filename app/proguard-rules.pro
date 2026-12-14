# Reglas R8 / ProGuard para entregas de producción optimizadas de NextTools
-keepattributes SourceFile,LineNumberTable
-keep class com.nexttools.app.domain.model.** { *; }
-dontwarn com.google.zxing.**
