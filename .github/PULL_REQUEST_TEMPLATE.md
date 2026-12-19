## Resumen del Cambio

Describe de forma clara qué cambia y por qué es necesario.

## Tipo de Cambio

- [ ] Característica nueva (`característica:`)
- [ ] Corrección de error (`corrección:`)
- [ ] Seguridad o privacidad (`seguridad:`)
- [ ] Refactorización (`refactorización:`)
- [ ] Documentación (`documentación:`)

## Lista de Verificación

- [ ] El código y los comentarios cumplen la política de idioma en español (identificadores pueden ir en inglés).
- [ ] Ningún archivo `.kt` en `app/src/main/kotlin/` supera `450` líneas ni `160` caracteres por línea.
- [ ] Se ejecutó `./gradlew :app:testDebugUnitTest :app:detekt` (y `-PenablePowerRoot=true` si afecta privilegios/telemetría).
- [ ] No se agregaron credenciales, llaves, analíticas ni conexiones ocultas a Internet.
- [ ] Se actualizó la documentación correspondiente (`README.md`, `CHANGELOG.md` o `ARCHITECTURE.md`) si aplica.
- [ ] Acepto publicar este aporte bajo la licencia **GNU GPL v3.0** (`LICENSE`).
