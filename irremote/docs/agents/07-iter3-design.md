# Iteracion 3 (Diseno): actualizacion desde la app

## Que cambio
- `app/build.gradle.kts`: `versionCode` desde `VERSION_CODE` (CI: run_number + 100, local 1), `versionName=1.0.<code>`, `buildConfig=true`,
  `BuildConfig.UPDATES_ENABLED` (`-PUPDATES_ENABLED=false` para Play), build `debug` firmado con la clave estable si hay secretos.
- Workflow: paso `ver` (versionCode/outputs) y job `release` (solo push + secretos; `permissions: contents: write` solo ahi) que publica pre-release
  `irremote-v1.0.N` con `IR-Remote-Universal.apk`, `.sha256` y cuerpo con `versionCode: N` / `sha256: ...`. Sin secretos: job omitido.
- `:ircore` `core/update/UpdateChecker.kt` + `UpdateCheckerTest` (16 tests): parseo, filtrado, eleccion por mayor versionCode, comparacion, URLs de confianza.
- `:app`: `UpdateNetwork` (HttpURLConnection), `UpdateViewModel`, `UpdatesSection` en Ajustes, FileProvider + `xml/file_paths.xml`,
  permisos `INTERNET` y `REQUEST_INSTALL_PACKAGES`, strings es/en.
- Docs: PRIVACY, DESIGN, BUILD actualizados (ya no afirman "sin INTERNET"). Los informes antiguos 02/03/04 conservan su texto historico.

## Decision "hay actualizacion"
Mayor `versionCode` entre releases `irremote-v*` no borrador (cuerpo `versionCode: N`, si no el tag) > `BuildConfig.VERSION_CODE`.

## Riesgos
- El codigo `:app` no se compilo localmente; la CI es el compilador. API de GitHub anonima: 60 req/h por IP (mensaje 403/429).
- Perder el keystore = no hay mas actualizaciones; rotarlo = reinstalar. Primera instalacion estable requiere desinstalar una vez.
- El APK instalable es debug (depurable) firmado con clave estable; cada push crea un pre-release (acumulacion; limpieza manual).
- `REQUEST_INSTALL_PACKAGES` es restringido en Google Play: desactivar la funcion si se publica alli.
- Redirecciones validadas hop a hop; SHA-256 viene del mismo release (protege contra corrupcion, no contra un atacante con permiso de escritura al repo).

## Que revisar
Que el job `release` aparezca como skipped sin secretos; el cuerpo del release; manifest/provider; flujo de permiso "apps desconocidas";
paridad de strings es/en; que el cuerpo con `sha256:` no se muestre como nota (se filtra).
