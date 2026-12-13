# Reglas de optimización y protección R8/ProGuard para compilaciones de producción de NextTools.
-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
