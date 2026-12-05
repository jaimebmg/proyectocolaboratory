# Informe del Diseñador (01-design)

## Qué se entregó
- `irremote/` completo: build Gradle (wrapper 8.10.2 con `gradle-wrapper.jar`, `settings.gradle.kts` con `:app` condicional), `:ircore`, `:app`, docs, `.gitignore`.
- `.github/workflows/irremote-android.yml` (raíz del repo).
- `:ircore`: protocolos NEC, NEC-ext, NEC2, Samsung32, Sony SIRC 12/15/20 (3 frames por pulsación), RC5, RC5X, RC6 modo 0, Panasonic/Kaseikyo, JVC (repetición sin cabecera), Sharp, RCA; Pronto (parse + generación); selección de portadora; modelo; JSON de respaldo; base de códigos con `confidence`; planificador de macros.
- `:app`: Compose/Material3, MVVM con inyección manual, todas las pantallas pedidas (ver `DESIGN.md`).

## Verificación realizada
1. `./gradlew :ircore:test` y `/opt/gradle/bin/gradle :ircore:test`: **VERDE** (72 tests JUnit5: vectores NEC/Samsung/LG contra valores LIRC, estructura y paridad, timings 562/9000/4500/2250, Sony x3 frames/45 ms, RC5/RC6 con decodificador Manchester independiente en los tests, Kaseikyo contra el Pronto publicado `4004 0100 BCBD`, JVC, Sharp, RCA, Pronto, JSON, backup, macros, base de códigos).
2. El wrapper se generó con Gradle 8.10.2 y arrancó correctamente (`./gradlew :ircore:test` también verde).
3. **Compilación parcial de `:app` sin AGP**: se copió el código de `app/src/main/kotlin` (menos `MainActivity` e `IrRemoteApp`) a un proyecto temporal (fuera del repo) y se compiló con Kotlin 2.0.21 + plugin Compose contra Compose Multiplatform 1.7.1 desktop (misma API que Compose 1.7 / BOM 2024.10.01), `android-all` de Robolectric (API 15) para `ConsumerIrManager`/`Context`/`Uri`/`Bundle`, coroutines, y *shims* mínimos escritos a mano para `androidx.lifecycle`, `navigation-compose`, `activity-compose`, `stringResource`, `LocalContext` y `R`. Resultado: compila sin errores ni warnings propios. Además `IrSender`, `RepeatTiming`, `AppRepository`, `JsonFileStore` y `RepeatTimingTest` se compilaron/ejecutaron contra `android-all`.

## NO verificado (lo que el Verificador debe mirar con más cuidado)
- **AGP real**: `app/build.gradle.kts`, merge del manifiesto, aapt2 (recursos), lint, R8/shrinkResources, `bundleRelease`. Los shims no validan firmas reales de `navigation-compose` 2.8.3, `activity-compose` 1.9.3 ni `lifecycle` 2.8.7 (uso estándar: `NavHost/composable/navArgument`, `rememberLauncherForActivityResult(CreateDocument(mime))`, `viewModel(factory=)`, `collectAsStateWithLifecycle`).
- `build.gradle.kts` raíz usa `buildscript { classpath(...) }` en vez de `plugins {}` para que AGP no se resuelva localmente; `:app` usa `id("com.android.application")` sin versión. Comprobar que resuelve en CI (`org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21`, `com.android.tools.build:gradle:8.7.3`) y que `google()` solo se agrega con `withApp`/`CI`.
- `kotlinOptions { jvmTarget = "17" }` dentro de `android {}` (válido en AGP 8.7 + Kotlin 2.0.21; deprecado solo en Kotlin 2.2).
- Recursos: `strings.xml` es/en se generaron con un script que comprobó que cada `R.string.*` usado existe; argumentos posicionales `%1$s/%1$d`. Comprobar `StringFormatMatches` (plural `%d` con un solo argumento), iconos adaptativos (solo `mipmap-anydpi-v26`, minSdk 26).
- Comportamiento en hardware: `transmit` bloqueante o no, patrones largos, restricciones HyperOS, y si el 17 Pro Max realmente tiene emisor.
- El workflow nunca se ejecutó: revisar `HAS_KEYSTORE` (expresión con `secrets` a nivel de job), `sdkmanager --install` tras `setup-android`, y que `lintDebug` no falle (está en modo no bloqueante).
- Repetición NEC al mantener: primer frame completo y luego códigos de repetición cada `repeatIntervalMs` (110 ms por defecto); un toque largo puede dar un paso extra en algunos TV.
- Alternancia del bit toggle RC5/RC6 (`ToggleTracker`, por id de dispositivo): se alterna en cada pulsación nueva, también en macros.

## Datos de códigos: honestidad
- HIGH solo para Samsung32 0x07, LG NEC 0x04, Sony SIRC12 dir 1 (teclas básicas) y Philips RC-5 sistema 0; los valores Samsung y LG se cruzan en tests con la notación LIRC (MSB) publicada.
- MEDIUM: discretos on/off de Samsung (0x98/0x99) y LG (0xC4/0xC5), Sony SIRC15, Sony audio dir 16, Philips RC-6, Panasonic power, Toshiba NEC 0x40. LOW: Sony SIRC20.
- **Sin códigos** (no recordados con certeza, no inventados): Xiaomi Mi Box/Mi TV, Roku, Apple TV, Fire TV, A/C, soundbars no Sony, proyectores, ventiladores, decodificadores. Los tipos sin base crean un control vacío.
- Parámetros de protocolo menos seguros: periodos RC6 (107 ms) y Kaseikyo (130 ms), segundo frame de Sharp, RCA. Samsung32 reenvía el frame completo al repetir.

## Qué quedó sin hacer
Widgets/tile/notificación, Wear, voz, Wi-Fi/Bluetooth, aprendizaje IR, importadores LIRC/Flipper, búsqueda por fuerza bruta, codificadores de A/C, tests de UI/instrumentados, localización de nombres de marca, ícono definitivo (el actual es un vector simple propio), `.gitattributes` para `gradlew`.

## Sugerencias para el Verificador
1. Ejecutar la CI y leer el reporte de lint (es no bloqueante a propósito).
2. Revisar `IrSender.hold` (cancelación, `NonCancellable`, mutex) y `MainViewModel.runMacro` (estado `runningMacro`, cancelación).
3. Revisar `RemoteScreen` (edición de botones por tecla, cierre al borrar dispositivo) y `ButtonEditorScreen` (validación en vivo, `Box` para los menús).
4. Verificar los datos de `BrandDatabase` contra fuentes primarias si es posible.
