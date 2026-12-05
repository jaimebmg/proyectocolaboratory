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
Sin ellos el APK de release se sube sin firmar. Artefactos: APK debug, APK release, AAB, reportes de tests y de lint.

## 5. Resolución de problemas

- `Plugin ... com.android.application not found` al abrir `:app`: falta `withApp=true` / `CI` o acceso a Google Maven.
- `SDK location not found`: define `sdk.dir` en `local.properties` o `ANDROID_HOME`.
- Error 429 de Maven Central en entornos con proxy: reintenta.
