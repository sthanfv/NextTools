# Reglas R8 / ProGuard de producción para NextTools
# Conserva número de línea y archivo para desofuscar fallos con mapping.txt en Play Console
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Elimina llamadas a logs de depuración en el binario de producción (OWASP MASVS-CODE)
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}

# Silencia advertencias no críticas de componentes opcionales de ZXing
-dontwarn com.google.zxing.**
