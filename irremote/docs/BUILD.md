# Compilar, probar y publicar

Requisitos: JDK 17 (CI) o superior para correr Gradle, Android SDK con `platforms;android-35` y `build-tools;34.0.0`
para el módulo `:app`. Gradle wrapper 8.10.2 (`./gradlew`), AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.10.01.

## 1. Inclusión condicional de `:app`

`settings.gradle.kts` incluye `:app` solo si se pasa `-PwithApp=true` **o** existe la variable de entorno `CI`
(GitHub Actions la define como `true`). Motivo: `:app` necesita el plugin de Android y Google Maven; sin ellos
(p. ej. un entorno sin SDK) se puede igualmente ejecutar la lógica y sus tests:

```bash
cd irremote
./gradlew :ircore:test                     # solo Kotlin/JVM, sin Android
./gradlew -PwithApp=true :app:assembleDebug  # requiere Android SDK
```

Para trabajar siempre con `:app` (Android Studio no define `CI`), agrega a `~/.gradle/gradle.properties`:

```
withApp=true
```

El script raíz (`build.gradle.kts`) pone los plugins de Android y Compose en el classpath de buildscript solo cuando
`:app` está incluido, por lo que `:ircore:test` nunca descarga AGP.

## 2. Android Studio

1. Abre la carpeta `irremote/` (no la raíz del repositorio).
2. Asegúrate de tener `withApp=true` (arriba) y de que `local.properties` apunte a tu SDK (`sdk.dir=...`; el archivo no se versiona).
3. Sincroniza y ejecuta la configuración `app` en un dispositivo con emisor IR (los emuladores no lo tienen:
   la app mostrará la pantalla "sin emisor IR").

## 3. Línea de comandos (igual que la CI)

```bash
cd irremote
export CI=true     # o -PwithApp=true
./gradlew :ircore:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
./gradlew :app:bundleRelease     # AAB para Google Play
```

Salidas: `app/build/outputs/apk/debug/*.apk` (firmado con la clave debug), `app/build/outputs/apk/release/*.apk`
(sin firmar si no hay configuración de firma), `app/build/outputs/bundle/release/*.aab`.
Lint no falla el build (`abortOnError=false`); revisa `app/build/reports/lint-results-debug.html`.

## 4. Firma para publicar (Play Store / AAB)

La firma de release se configura **solo** por variables de entorno o propiedades de Gradle; no hay secretos en el repositorio.
Si todas están definidas y el archivo existe, `assembleRelease` y `bundleRelease` salen firmados:

| Variable / propiedad | Significado |
|---|---|
| `KEYSTORE_FILE` | ruta al `.jks` / `.keystore` |
| `KEYSTORE_PASSWORD` | contraseña del keystore |
| `KEY_ALIAS` | alias de la clave |
| `KEY_PASSWORD` | contraseña de la clave |

Crear una clave de subida (una vez, guárdala fuera del repositorio; `*.jks` y `*.keystore` están en `.gitignore`):

```bash
keytool -genkeypair -v -keystore upload-keystore.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000
```

Uso local sin exponer secretos en la línea de comandos: en `~/.gradle/gradle.properties`

```
KEYSTORE_FILE=/ruta/segura/upload-keystore.jks
KEYSTORE_PASSWORD=...
KEY_ALIAS=upload
KEY_PASSWORD=...
```

En Play Console usa **Play App Signing** y sube el AAB firmado con la clave de subida. Antes de cada publicación incrementa
`versionCode` (y `versionName`) en `app/build.gradle.kts`.

### CI (GitHub Actions)

`.github/workflows/irremote-android.yml` se dispara en push (cualquier rama, incluidas `claude/**`), pull request y
`workflow_dispatch` cuando cambia `irremote/**`. Para firmar el release en CI crea los secretos de repositorio
`KEYSTORE_BASE64` (`base64 -w0 upload-keystore.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS` y `KEY_PASSWORD`.
Sin ellos el APK de release se sube sin firmar y no se publica ningún release. Artefactos: APK debug, APK release, AAB, reportes de tests y de lint.

### Releases y actualización desde la app

Objetivo: que el usuario actualice desde la propia app sin desinstalar. Requisitos y flujo:

1. **versionCode**: `app/build.gradle.kts` lo lee de `VERSION_CODE` (env o propiedad; local = 1, `versionName = 1.0.<versionCode>`).
   El CI usa `github.run_number + 100`, que crece en cada ejecución. No bajes ese offset jamás (Android rechaza versionCode menores).
2. **Clave estable**: crea una vez el keystore y guárdalo fuera del repo (y en un gestor de contraseñas / copia offline):
   `keytool -genkeypair -v -keystore irremote.jks -alias irremote -keyalg RSA -keysize 2048 -validity 10000`
   y carga los secretos del repositorio (Settings > Secrets and variables > Actions): `KEYSTORE_BASE64` (`base64 -w0 irremote.jks`),
   `KEYSTORE_PASSWORD`, `KEY_ALIAS` (= `irremote`), `KEY_PASSWORD`. Nunca los pongas en el repositorio ni en logs.
3. **Con secretos**: el APK `debug` (instalable) y el `release` se firman con esa clave. En cada **push** o ejecución manual `workflow_dispatch` (nunca pull_request; en PR ni siquiera se usa el keystore) el job `release`
   (único con `contents: write`) descarga el APK, lo renombra `IR-Remote-Universal.apk`, genera `IR-Remote-Universal.apk.sha256` y crea el
   pre-release `irremote-v1.0.<versionCode>` con las líneas `versionCode: N` y `sha256: <hex>` en el cuerpo. La app lee eso.
   Un re-run de la misma ejecución reemplaza el release con el mismo tag (solo ese tag). Tras cargar los secretos basta «Re-run all jobs» en la ejecución anterior o lanzar el workflow a mano.
4. **Sin secretos**: todo sigue como antes (APK debug con clave aleatoria por ejecución); el job `release` se omite (aparece como *skipped*).
5. **Primera vez**: la versión instalada antes tiene otra firma; hay que desinstalarla una única vez (exporta antes la copia de seguridad) e
   instalar el primer APK estable. Desde entonces las actualizaciones se instalan encima.
6. **Rotar la clave**: cambiar de clave rompe las actualizaciones para todos los instalados (firma distinta: desinstalar y reinstalar).
   Hazlo solo si la clave se compromete; actualiza los 4 secretos. **Si pierdes el keystore no podrás actualizar nunca más las instalaciones
   existentes**: guarda copias.
7. **Play Store**: si hay versión en Google Play, compila con `-PUPDATES_ENABLED=false`; ver DESIGN.md.
8. Nota: el APK instalable es el `debug` firmado con la clave estable (más simple y sin R8); es depurable pero funcionalmente idéntico.

## 5. Resolución de problemas

- `Plugin ... com.android.application not found` al abrir `:app`: falta `withApp=true` / `CI` o acceso a Google Maven.
- `SDK location not found`: define `sdk.dir` en `local.properties` o `ANDROID_HOME`.
- Error 429 de Maven Central en entornos con proxy: reintenta.
