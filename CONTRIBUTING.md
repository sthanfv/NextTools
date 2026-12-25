# Guía para Contribuir a NextTools

¡Gracias por tu interés en mejorar **NextTools**! Todo el proyecto se desarrolla bajo la licencia **GNU General Public License v3.0 (`LICENSE`)** y con un enfoque estricto de **privacidad 100 % local, sin anuncios ni rastreadores**.

## Reglas Esenciales del Proyecto

1. **Licencia y atribuciones:** Al enviar un *Pull Request*, aceptas que tu aporte se publique bajo **GNU GPL v3.0**. Conserva siempre las atribuciones de terceros en [`NOTICE.md`](NOTICE.md).
2. **Idioma:** Documentación, comentarios técnicos, KDoc, interfaz visible y mensajes de commit deben estar en **español** (prefijos de commit permitidos: `característica:`, `corrección:`, `documentación:`, `seguridad:`, `refactorización:`). Los identificadores de código pueden ir en inglés siguiendo las convenciones de Kotlin.
3. **Privacidad primero:** No se aceptan SDKs de analítica, publicidad, telemetría ni conexiones a Internet sin acción explícita del usuario.
4. **Arquitectura y límites (`CODING_STANDARDS.md`):**
   - Máximo **`450` líneas** por archivo `.kt` en `app/src/main/kotlin/`.
   - Máximo **`160` caracteres** por línea.
   - Mantener paridad entre los sabores `standard` (`src/standard/kotlin`) y `power` (`src/power/kotlin`).
   - Prohibido usar `RoundedCornerShape(...)` directo fuera de `Theme.kt`; usa `MaterialTheme.shapes.*`.
5. **Nombre y logotipo oficiales:** El código es libre bajo GPLv3, pero el nombre **«NextTools»** y su logotipo oficial identifican únicamente a las compilaciones oficiales del proyecto.

## Cómo Preparar y Verificar tus Cambios

1. Haz un *fork* del repositorio y crea una rama descriptiva.
2. Lee [`BUILD_AND_OPTIMIZATION_STANDARDS.md`](BUILD_AND_OPTIMIZATION_STANDARDS.md) para conocer los requisitos de compilación, firma y verificación.
3. Ejecuta las comprobaciones antes de abrir el *Pull Request*:

```bash
# Calidad, pruebas unitarias y Baseline Profile (sabor Estándar)
./gradlew verifyPerformanceAndQuality

# Compilación y pruebas unitarias del sabor Power Root
./gradlew :app:compileDebugKotlin :app:testDebugUnitTest -PenablePowerRoot=true

# Detekt estático
./gradlew :app:detekt :baselineprofile:detekt
```

4. Actualiza la documentación afectada (`README.md`, `CHANGELOG.md` o `ARCHITECTURE.md`) si tu cambio modifica funciones o requisitos.
5. Abre el *Pull Request* completando la plantilla correspondiente.

## ¿Quieres Apoyar de Otra Forma?

Reportar errores con pasos reproducibles, proponer mejoras de usabilidad, traducir o apoyar voluntariamente mediante los canales en `.github/FUNDING.yml` (cuando estén activos) también ayuda enormemente.
