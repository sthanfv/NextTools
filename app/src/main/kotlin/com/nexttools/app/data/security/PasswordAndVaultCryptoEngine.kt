package com.nexttools.app.data.security

import androidx.compose.runtime.Immutable
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.log2

/** Modos simples del generador de claves privadas sin conexión. */
enum class PasswordGeneratorMode(val label: String) {
  ALEATORIA("Clave"),
  FRASE_MEMORABLE("Frase"),
  PIN("PIN"),
}

/** Configuración inmutable del generador de contraseñas, frases fáciles y PIN. */
@Immutable
data class PasswordGeneratorConfig(
  val mode: PasswordGeneratorMode = PasswordGeneratorMode.ALEATORIA,
  val length: Int = 18,
  val wordCount: Int = 4,
  val includeUppercase: Boolean = true,
  val includeLowercase: Boolean = true,
  val includeDigits: Boolean = true,
  val includeSymbols: Boolean = true,
  val avoidAmbiguous: Boolean = true,
  val passphraseSeparator: String = "-",
  val capitalizeWords: Boolean = true,
  val appendNumberToPassphrase: Boolean = true,
)

/** Evaluación comprensible de la fortaleza real de una contraseña generada. */
@Immutable
data class PasswordStrengthReport(
  val entropyBits: Int,
  val strengthLabel: String,
  val crackTimeLabel: String,
  val progressFraction: Float,
)

/** Resultado de proteger o abrir un mensaje privado en el dispositivo. */
@Immutable
data class LocalCryptoResult(
  val success: Boolean,
  val outputText: String = "",
  val message: String,
)

/**
 * Motor local de generación de claves (`SecureRandom`) y protección multicapa de mensajes privados
 * sin depender de servidores externos ni librerías de terceros.
 */
object PasswordAndVaultCryptoEngine {

  private const val UPPER_FULL = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
  private const val UPPER_CLEAR = "ABCDEFGHJKLMNPQRSTUVWXYZ"
  private const val LOWER_FULL = "abcdefghijklmnopqrstuvwxyz"
  private const val LOWER_CLEAR = "abcdefghijkmnopqrstuvwxyz"
  private const val DIGITS_FULL = "0123456789"
  private const val DIGITS_CLEAR = "23456789"
  private const val SYMBOLS_SAFE = "!@#\$%^&*-_+=?"

  private val secureRandom = SecureRandom()

  // Diccionario curado de 256 palabras cotidianas en español sin tildes (exactamente 8 bits por palabra).
  internal val PASSPHRASE_WORDLIST: List<String> =
    listOf(
      "abeja", "abrigo", "acero", "acorde", "agua", "aguila", "aire", "alamo",
      "aldea", "alga", "alivio", "alma", "almendra", "alondra", "altura", "amapola",
      "ambar", "amigo", "ancla", "andino", "anillo", "antena", "apoyo", "arado",
      "arbol", "arco", "arena", "aroma", "arroyo", "asombro", "astro", "atardecer",
      "atlas", "aurora", "avance", "avena", "avion", "azahar", "azul", "bahia",
      "bambu", "banco", "bandera", "barco", "barrio", "baston", "bateria", "bellota",
      "bicho", "biela", "bison", "bloque", "bobina", "boca", "bodega", "bosque",
      "boton", "boveda", "brasa", "brava", "brecha", "brillo", "brisa", "broche",
      "bronce", "brujula", "bruma", "buho", "buque", "caballo", "cabina", "cable",
      "cacao", "cactus", "cadena", "cafe", "caja", "calma", "calor", "camino",
      "campo", "canal", "canela", "canoa", "canto", "caoba", "capa", "caracol",
      "carbon", "cardo", "carga", "carpa", "carta", "casa", "cascada", "casco",
      "castillo", "cauce", "cedro", "ceiba", "celda", "ceniza", "centro", "cera",
      "cerca", "cereza", "cerro", "cesta", "chapa", "charco", "chispa", "choza",
      "ciclismo", "cielo", "ciervo", "cifra", "cima", "cinta", "circulo", "ciruela",
      "cisne", "ciudad", "claro", "clave", "clima", "cobre", "coche", "coco",
      "codigo", "cofre", "colina", "collar", "colmena", "color", "cometa", "compas",
      "concha", "condor", "conejo", "coral", "cordel", "corona", "corral", "corteza",
      "costa", "crater", "crema", "cresta", "cristal", "cruce", "cuadro", "cuarzo",
      "cubo", "cuerda", "cueva", "cumbre", "cupula", "curva", "dalia", "danza",
      "dardo", "dato", "delfin", "delta", "destello", "diamante", "diario", "diente",
      "dique", "disco", "domo", "dorado", "dragon", "duna", "dupla", "ebano",
      "eco", "eclipse", "edicion", "eje", "elipse", "emblema", "enlace", "enigma",
      "entrada", "envio", "epoca", "equipo", "erizo", "escala", "escudo", "esfera",
      "espacio", "espiga", "espuma", "esquina", "estacion", "estrella", "estuche", "etapa",
      "fabrica", "faro", "farol", "fauna", "felino", "feria", "fibra", "ficha",
      "fiesta", "figura", "filo", "filtro", "finca", "firma", "flama", "flauta",
      "flecha", "flor", "flota", "flujo", "foco", "fogon", "folio", "fondo",
      "forja", "forma", "fortin", "fosil", "franja", "fresa", "fresco", "fronda",
      "fruta", "fuego", "fuente", "fuerza", "funda", "fusion", "gacela", "gaita",
      "galaxia", "galeon", "galgo", "gama", "gancho", "garza", "gaviota", "gema",
      "genio", "glaciar", "globo", "golfo", "grano", "gruta", "halcon", "horizonte",
    )

  /** Genera una clave segura, frase de palabras en español o PIN usando `SecureRandom`. */
  fun generate(config: PasswordGeneratorConfig): String =
    when (config.mode) {
      PasswordGeneratorMode.ALEATORIA -> generateRandomPassword(config)
      PasswordGeneratorMode.FRASE_MEMORABLE -> generatePassphrase(config)
      PasswordGeneratorMode.PIN -> generatePin(config.length.coerceIn(4, 12))
    }

  /** Indica si el texto pegado corresponde a un mensaje protegido listo para abrirse. */
  fun isProtectedMessage(rawText: String): Boolean = MultiLayerVaultCipher.isProtectedMessage(rawText)

  /** Ajusta largo y cantidad de palabras a rangos válidos al cambiar de modo de generación. */
  fun normalizeConfigForMode(
    config: PasswordGeneratorConfig,
    targetMode: PasswordGeneratorMode,
  ): PasswordGeneratorConfig =
    when (targetMode) {
      PasswordGeneratorMode.ALEATORIA ->
        config.copy(
          mode = targetMode,
          length = if (config.length in 12..64) config.length else 18,
        )
      PasswordGeneratorMode.FRASE_MEMORABLE ->
        config.copy(
          mode = targetMode,
          wordCount = config.wordCount.coerceIn(4, 10),
        )
      PasswordGeneratorMode.PIN ->
        config.copy(
          mode = targetMode,
          length = if (config.length in 4..12) config.length else 6,
        )
    }

  /**
   * Valida un cambio de conjunto de caracteres en modo aleatorio impidiendo dejar los 4 conjuntos
   * desactivados a la vez (lo que desincronizaría los chips visibles respecto a la clave generada).
   * Devuelve `null` si el cambio dejaría sin ningún conjunto activo.
   */
  fun validateCharacterSetUpdate(candidate: PasswordGeneratorConfig): PasswordGeneratorConfig? {
    val hasAny =
      candidate.includeUppercase ||
        candidate.includeLowercase ||
        candidate.includeDigits ||
        candidate.includeSymbols
    return if (hasAny) candidate else null
  }

  /** Evalúa la resistencia real de una clave expresándola en lenguaje cotidiano claro. */
  fun evaluateStrength(secret: String, config: PasswordGeneratorConfig? = null): PasswordStrengthReport {
    if (secret.isEmpty()) {
      return PasswordStrengthReport(0, "Vacía", "Crea una clave para empezar", 0f)
    }
    val bits =
      if (config?.mode == PasswordGeneratorMode.FRASE_MEMORABLE) {
        val words = config.wordCount.coerceIn(3, 10)
        val wordBits = words * log2(PASSPHRASE_WORDLIST.size.toDouble())
        val extraBits = if (config.appendNumberToPassphrase) log2(100.0 * words) else 0.0
        (wordBits + extraBits).toInt()
      } else {
        var pool = 0
        if (secret.any { it in 'a'..'z' }) pool += 26
        if (secret.any { it in 'A'..'Z' }) pool += 26
        if (secret.any { it.isDigit() }) pool += 10
        if (secret.any { !it.isLetterOrDigit() }) pool += 32
        (secret.length * log2(pool.coerceAtLeast(2).toDouble())).toInt()
      }

    val (label, crackTime, progress) =
      when {
        bits < 40 -> Triple("Débil", "No usar en cuentas", 0.20f)
        bits < 60 -> Triple("Básica", "Mejor más larga", 0.40f)
        bits < 80 -> Triple("Buena", "Dificultad media", 0.60f)
        bits < 128 -> Triple("Fuerte", "Siglos", 0.78f)
        bits < 256 -> Triple("Máxima", "Grado militar", 0.90f)
        else -> Triple("Poscuántica", "Resiste cuántica", 1.0f)
      }
    return PasswordStrengthReport(bits, label, crackTime, progress)
  }

  /**
   * Protege [plainText] con cifrado multicapa `NX2` (doble capa independiente + ocultación de
   * longitud + sello de integridad) usando [masterPassword] y una llave extra opcional [extraSecret].
   */
  fun encryptLocalText(
    plainText: String,
    masterPassword: String,
    extraSecret: String = "",
  ): LocalCryptoResult = MultiLayerVaultCipher.encryptV2(plainText, masterPassword, extraSecret)

  /**
   * Abre un mensaje protegido (`NX2:...` o `NT1:...` heredado) verificando su integridad.
   */
  fun decryptLocalText(
    encodedPayload: String,
    masterPassword: String,
    extraSecret: String = "",
  ): LocalCryptoResult = MultiLayerVaultCipher.decryptAny(encodedPayload, masterPassword, extraSecret)

  private fun generateRandomPassword(config: PasswordGeneratorConfig): String {
    val targetLen = config.length.coerceIn(8, 64)
    val buckets = buildCharacterBuckets(config)
    val combined = buckets.joinToString("")
    val chars = CharArray(targetLen)
    var idx = 0
    buckets.forEach { bucket ->
      if (idx < targetLen) {
        chars[idx++] = bucket[secureRandom.nextInt(bucket.length)]
      }
    }
    while (idx < targetLen) {
      chars[idx++] = combined[secureRandom.nextInt(combined.length)]
    }
    // Barajado criptográfico Fisher-Yates para eliminar sesgo posicional
    for (i in chars.lastIndex downTo 1) {
      val j = secureRandom.nextInt(i + 1)
      val tmp = chars[i]
      chars[i] = chars[j]
      chars[j] = tmp
    }
    return String(chars)
  }

  private fun buildCharacterBuckets(config: PasswordGeneratorConfig): List<String> {
    val upper = if (config.avoidAmbiguous) UPPER_CLEAR else UPPER_FULL
    val lower = if (config.avoidAmbiguous) LOWER_CLEAR else LOWER_FULL
    val digits = if (config.avoidAmbiguous) DIGITS_CLEAR else DIGITS_FULL
    val list =
      buildList {
        if (config.includeUppercase) add(upper)
        if (config.includeLowercase) add(lower)
        if (config.includeDigits) add(digits)
        if (config.includeSymbols) add(SYMBOLS_SAFE)
      }
    return list.ifEmpty { listOf(lower, digits) }
  }

  private fun generatePassphrase(config: PasswordGeneratorConfig): String {
    val count = config.wordCount.coerceIn(3, 10)
    val words =
      MutableList(count) {
        val raw = PASSPHRASE_WORDLIST[secureRandom.nextInt(PASSPHRASE_WORDLIST.size)]
        if (config.capitalizeWords) raw.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) } else raw
      }
    if (config.appendNumberToPassphrase) {
      val targetPos = secureRandom.nextInt(count)
      val num = secureRandom.nextInt(100)
      words[targetPos] = "${words[targetPos]}$num"
    }
    val sep = config.passphraseSeparator.take(1).ifEmpty { "-" }
    return words.joinToString(sep)
  }

  private fun generatePin(length: Int): String =
    buildString(length) {
      repeat(length) { append(DIGITS_FULL[secureRandom.nextInt(DIGITS_FULL.length)]) }
    }
}
