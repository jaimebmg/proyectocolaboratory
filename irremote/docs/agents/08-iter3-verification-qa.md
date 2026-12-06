# Iteracion 3 (Verificacion + QA)

Rama `claude/zen-goldberg-c2zqpx`, base b924bfb. Revision escéptica de workflow, firma, app y docs. Nada de `:app` se ejecuto localmente
(la CI compila); el job `release` nunca se ha ejecutado (no hay secretos).

## Hallazgos
| ID | Sev. | Estado | Detalle |
|---|---|---|---|
| V3-01 | Media | Corregido | `HAS_KEYSTORE` se calculaba tambien en `pull_request` de la misma repo: codigo de un PR (Gradle) correria con el keystore en disco. Ahora `github.event_name != 'pull_request'` en la expresion. PR de forks ya no tenian secretos. |
| V3-02 | Media | Corregido | Allowlist `*.githubusercontent.com` aceptaba hosts de contenido de usuario (raw., gist., ...). Ahora lista exacta: objects., release-assets., github-releases. Ademas: host solo `[a-z0-9.-]` (rechaza `\`), sin `..`, `%2e` ni `\` en la ruta de github.com. Tests anadidos. |
| V3-03 | Baja | Corregido | La primera linea del commit se copiaba al cuerpo del release; un asunto `versionCode: 99999` seria interpretado por la app (requiere permiso de push). Ahora va como `Commit: <asunto>` (nunca coincide con el regex anclado) y se quita `\r`. Test anadido. |
| V3-04 | Baja | Corregido | El keystore decodificado no se borraba explicitamente (solo VM efimera). Paso `rm -f` con `always()`. |
| V3-05 | Baja | Corregido | Sin `concurrency` propia en `release`; la del workflow cancela runs y podia dejar un release a medias. Grupo `irremote-release`, `cancel-in-progress: false`. |
| V3-06 | Baja | Corregido | `workflow_dispatch` no publicaba: ahora tambien lo hace (util tras cargar secretos). Sigue sin correr en pull_request. |
| V3-07 | Baja | Corregido | Cleartext solo estaba implicito (targetSdk 35 lo bloquea); ahora `usesCleartextTraffic="false"` explicito. |
| V3-08 | Info | Abierto/aceptado | Cada push de CUALQUIER rama con secretos publica un pre-release que la app ofrece (gana el mayor versionCode). Es una decision de diseno; riesgo: una rama experimental llega a los usuarios. Limpieza de pre-releases manual. |
| V3-09 | Info | Abierto/aceptado | Si el ViewModel se destruye (salir de Ajustes) se cancela la descarga y se borra el APK; al volver hay que repetir. Sobrevive a rotacion (ademas `configChanges`). `needPermission` no se reevalua al volver de Ajustes del sistema hasta pulsar «Instalar» otra vez (el texto lo indica). |
| V3-10 | Info | Abierto | Secretos con saltos de linea romperian el volcado a `GITHUB_ENV` (solo afecta al propietario). Usa contrasenas sin saltos de linea. |
| V3-11 | Info | Riesgo externo | Android 16+/verificacion de desarrolladores: en dispositivos certificados de algunas regiones puede exigirse registro del desarrollador para instalar APK fuera de tienda; un APK debug firmado con clave propia podria bloquearse. No verificable aqui. |

## Verificado (por lectura y tests)
- YAML valido (PyYAML). `secrets` solo en `jobs.build.env` (permitido); `if` del job `release` usa `needs.build.outputs.has_keystore` (valor `true/false`, no secreto; los
  outputs de un job no pueden llevar secretos y aqui no los llevan). Sin secretos: `release` queda *skipped*. `needs` + `download-artifact@v4` (mismo nombre
  `irremote-debug-apk`; el wildcard unico deja `app-debug.apk` en la raiz) correcto. Un fallo de tests/build impide `release` (needs exige exito).
- Inyeccion: ningun `${{ }}` de datos no confiables dentro de `run:`; el mensaje del commit va por `env:` (`COMMIT_MESSAGE`), tag/version vienen del run_number. Eventos por
  push de rama (no tags): el tag creado no re-dispara el workflow (y el token de Actions tampoco dispara workflows).
- Permisos: top-level `contents: read`; `contents: write` solo en `release`. Sin `set -x`, sin `echo` de secretos (los secretos se pasan por `env:` y se vuelcan a `GITHUB_ENV`, enmascarados por GitHub). Keystore en `$RUNNER_TEMP`.
- `gh release delete` solo del tag calculado `irremote-v1.0.<run_number+100>` (unico por ejecucion); no toca otros releases/tags. `gh release create` con assets crea borrador y publica al final.
- SHA: se calcula en el job `release` sobre el mismo archivo renombrado que se sube. El APK de `assembleDebug` y el artefacto son identicos byte a byte.
- Firma: `debug` y `release` usan la clave estable solo si las 4 variables existen y el fichero existe; sin secretos comportamiento anterior. Mismo `applicationId`, `versionCode` creciente (run_number global del workflow), misma firma => Android acepta la actualizacion.
- App: redirecciones a mano con comprobacion de cada salto (https + allowlist), sin seguir en la API; tope 100 MB tambien sin Content-Length (contador de bytes); SHA obligatorio (NO_SHA si falta); `.part` borrado en error/cancelacion; comparacion SHA sin distinguir mayusculas; trabajo en `Dispatchers.IO`; 403/429 -> mensaje de limite; DNS/timeout/SSL -> sin red.
- FileProvider: `exported=false`, `grantUriPermissions=true`, authority `${applicationId}.updates`, solo `cache/updates/`; intent `ACTION_VIEW` + MIME APK + `FLAG_GRANT_READ_URI_PERMISSION` + `NEW_TASK`; flujo `canRequestPackageInstalls()` (minSdk 26) -> ajustes de «apps desconocidas».
- Strings: 30 claves `update_*` en `values` (es) y `values-en`, paridad exacta.
- PRIVACY.md coherente: INTERNET solo al pulsar el boton, sin segundo plano, sin datos personales.

## Tests `:ircore`
`UpdateCheckerTest`: 16 -> 26 (versionCode con espacios/mayusculas/CR, tags 1.0.9 vs 1.0.10, body vacio/null, asset duplicado, limites de tamano, JSON con unicode, objeto de error de la API como `{"message":...}`, asunto de commit hostil, hosts/URLs maliciosos). Total `:ircore` 143 tests, 0 fallos.

## NO verificable aqui
- Ejecucion real del job `release` con secretos (decodificacion del keystore, firma, `gh release create`, permisos del token).
- Compilacion de `:app` y lint (la CI es el compilador; ver resumen `scripts/ci-summary.py` en el log del run).
- Instalador en dispositivo (Android 14/15/16), comportamiento del permiso «apps desconocidas», que el sistema acepte la actualizacion.
- Verificacion de desarrolladores de Android (V3-11).

## Pasos manuales para el usuario
1. Crear el keystore (BUILD.md) y cargar los 4 secretos del repo: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Guardar copia offline del `.jks`.
2. Re-ejecutar el workflow (Re-run all jobs del ultimo push, o Run workflow a mano) y comprobar que `release` corre y aparece el pre-release `irremote-v1.0.N` con `.apk` y `.sha256`.
3. Exportar copia de seguridad en la app, desinstalar la version actual UNA vez e instalar el APK del release.
4. Hacer un cambio minimo, push, esperar el nuevo release.
5. En la app: Ajustes > Actualizaciones > Buscar > Descargar e instalar; permitir «apps desconocidas» si lo pide; confirmar que se actualiza conservando los datos.

## Resultado de CI (commit 59507b9, run 47655675362: success; `release` = skipped, esperado sin secretos)
Tests: 146 (`:ircore` 143 + `:app` 3), 0 fallos. Lint: 28 avisos (26 Warning, 2 Information), 0 errores; sin avisos de seguridad nuevos
(solo GradleDependency, PluralsCandidate, TypographyEllipsis, Typos, OldTargetApi, DataExtractionRules, ObsoleteSdkInt, MonochromeLauncherIcon, AutoboxingStateCreation).
