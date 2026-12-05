# Informe del Verificador (02-verification)

Estado final: `./gradlew :ircore:test` VERDE (77 tests: 72 originales + 5 nuevos en `VerificationTest`). `:app` y el CI no se pudieron ejecutar aqui.

## Hallazgos

| ID | Sev. | Archivo | Descripcion | Estado |
|---|---|---|---|---|
| V-01 | ALTA | `.github/workflows/irremote-android.yml` | `android-actions/setup-android@v3` fallo (sdkmanager exit 1) en la primera corrida (runner ya trae SDK). Paso reemplazado por uno que usa el SDK preinstalado (`ANDROID_HOME`), acepta licencias con `yes \| sdkmanager --licenses \|\| true` e instala `platforms;android-35` / `build-tools` solo si faltan; todo tolerante a fallos (AGP descarga lo que falte). | CORREGIDO (sin probar en CI) |
| V-02 | ALTA | `IrSender.kt`, `IrSignal.kt` | Los patrones terminaban en silencio (longitud par). Pedido: impar, empezando y terminando en marca. Nuevo `IrPatterns.forTransmit` (quita el espacio final) aplicado en `IrSender.send`; el espaciado entre frames lo da el temporizador. Test para los 14 protocolos. | CORREGIDO |
| V-03 | ALTA | `IrSender.hold` | Un toque >110 ms enviaba codigo de repeticion NEC -> paso extra de volumen. Ahora hay retardo de inicio de mantener (300 ms, `RepeatTiming.HOLD_START_DELAY_MS`): un toque corto envia exactamente un frame; luego se reenvia el frame completo una vez y siguen los codigos de repeticion. Tambien tope de 30 s por pulsacion. Comportamiento en hardware NO verificado. | CORREGIDO (hw sin verificar) |
| V-04 | MEDIA | `BrandDatabase.kt` | Toshiba: canales y digitos 0-9 no confirmables -> eliminados. Se conservan power 0x12 (02FD48B7), vol +/-, mute; MEDIUM. | CORREGIDO |
| V-05 | MEDIA | `Pronto.kt` | `parse` aceptaba palabras negativas ("-001") y secuencias >2048 entradas. Ahora se rechazan (+ tests). | CORREGIDO |
| V-06 | MEDIA | `RemoteScreen.kt` | Si la app pasa a segundo plano con una tecla pulsada se podia perder el evento de soltar (repeticion indefinida). Anadido `LifecycleEventEffect(ON_PAUSE) { pressEnd() }` y el tope de V-03. | CORREGIDO (sin compilar) |
| V-07 | BAJA | `Common.kt` | `RemoteKey` tenia rol Button sin accion de accesibilidad; anadido `semantics { onClick }` (pulsar+soltar). | CORREGIDO (sin compilar) |
| V-08 | BAJA | `NoIrScreen.kt` | targetSdk 35 fuerza edge-to-edge: contenido bajo barras del sistema. Anadido `safeDrawingPadding()`. | CORREGIDO (sin compilar) |
| V-09 | BAJA | `res/values-night/` | Fondo de ventana blanco en modo oscuro (parpadeo). Anadidos `themes.xml`/`colors.xml` nocturnos (tema del framework, sin MaterialComponents). | CORREGIDO |
| V-10 | BAJA | `settings.gradle.kts`, `build.gradle.kts` | Anadido `pluginManagement` (portal + mavenCentral, + google solo con `withApp`/`CI`); eliminado `val withApp` sin uso del raiz. Se MANTIENE `buildscript { classpath }` (un unico classloader de Kotlin/AGP; `plugins{ version }` en subproyectos provoca el aviso "Kotlin plugin loaded multiple times"). Build local de `:ircore` sigue sin AGP. | CORREGIDO |
| V-11 | BAJA | `IrSender.hold` | Sony repite 1 frame cada `repeatIntervalMs` (110 ms) en vez de 45 ms; puede no registrarse como mantenido en algunos equipos. Requiere prueba en hardware. | ABIERTO |
| V-12 | BAJA | `AppRoot.kt` | IDs de boton/dispositivo importados de un backup con `/` romperian la ruta de navegacion (IDs propios son UUID). | ACEPTADO |
| V-13 | BAJA | `ButtonEditorScreen.kt` | Con campos vacios el editor muestra "Codigo no valido: number". Cosmetico. | ACEPTADO |
| V-14 | ALTA | CI (general) | El workflow nunca se ha ejecutado completo; AGP/compose/lint/R8 sin comprobar. | ABIERTO |

Conteo: BLOQUEANTE 0, ALTA 4 (3 corregidas, V-14 abierta), MEDIA 3 (corregidas), BAJA 7 (V-07..V-10 corregidas, V-11 abierto, V-12/V-13 aceptados).

## Verificado y como

- **Protocolos** (re-derivados de la especificacion, leyendo `IrEncoder`): NEC (9000/4500, 562, 562/1687, LSB, addr/~addr/cmd/~cmd, repeticion 9000/2250/562, periodo 108 ms), NEC-ext, NEC2, Samsung32 (4500/4500, addr repetido, cmd/~cmd), Sony SIRC (2400/600, 600/1200, cmd 7 bits luego direccion LSB, 40 kHz, 3 frames/45 ms), RC5/RC5X (Manchester 889, 1 = espacio+marca, toggle 3er bit, S2 = ~bit6 en RC5X, 36 kHz, 113.792 ms), RC6 modo 0 (lider 2666/889, 1 = marca+espacio, trailer doble 889, MSB), Kaseikyo (te 432, 8te/4te, 48 bits LSB, paridad = xor de bytes 2..4; reproduce los bytes del Pronto publicado 4004 0100 BCBD reordenando bits), JVC (8400/4200, 525, repeticion sin cabecera), Sharp (15 bits, exp/chk, 2o frame invertido), RCA (4000/4000, 500, 1000/2000, 12+12 bits MSB, 56 kHz). Todos los valores > 0, empiezan con marca. Portadoras correctas. Sin discrepancias de formato; unico defecto V-02. Test nuevo independiente de bytes NEC.
- **Pronto**: frecuencia 1e6/(codigo*0.241246) (0x6D -> 38029 Hz), unidades por periodo, longitud de palabras; tests nuevos.
- **Datos**: contrastados con memoria de LIRC/IRDB: Samsung (todas las teclas y on/off 0x98/0x99 contra E0E0xxxx invertido en bits) y LG (todas, 20DFxxxx, discretos 0xC4/0xC5) correctos; Sony basicas (1-9=0-8, 0=9, vol 18/19, mute 20, power 21, ch 16/17, input 37) y Philips RC-5 correctos; Panasonic power consistente con paridad; Sony SIRC20 se deja LOW (suposicion declarada como respaldo, ver notas); Sony audio dir 16 y Philips RC-6 MEDIUM por probar.
- **Android**: lectura linea por linea de los 22 .kt: APIs `ConsumerIrManager` (hasIrEmitter/carrierFrequencies/transmit), `Context.CONSUMER_IR_SERVICE`, SAF (`CreateDocument(mime)`, `OpenDocument`), Material3 1.3 (`@file:OptIn(ExperimentalMaterial3Api)` presente donde se usa TopAppBar), `ListItem`, `TabRow`, `FilterChip`, `AssistChip`, iconos solo de `material-icons-core` (verificado contra la lista del paquete), `mutableIntStateOf/FloatStateOf`, `rememberSaveable`, `LocalHapticFeedback.TextHandleMove`, `viewModel(factory=)`, `collectAsStateWithLifecycle`, rutas de navegacion (ninguna cadena vacia). Script `symcheck` (en scratchpad, no versionado) comprueba que todos los imports `app.irremote.*` resuelven y que no faltan imports cruzados: sin errores reales.
- **Recursos**: los 172 `R.string.*` usados existen; `R.array.default_rooms` y `R.plurals.steps_count` existen; es/en con las mismas 174 claves y argumentos posicionales identicos; sin apostrofes sin escapar; icono adaptativo solo `anydpi-v26` (minSdk 26); tema padre del framework. Manifest: TRANSMIT_IR, `uses-feature required=false`, sin INTERNET, activity exportada, `allowBackup=false` (coherente con PRIVACY.md).
- **Gradle**: versiones coherentes (Gradle 8.10.2, AGP 8.7.3, Kotlin 2.0.21 + `org.jetbrains.kotlin.plugin.compose`, BOM 2024.10.01, jvmTarget 17, namespace, firma por variables de entorno solo si todo existe, R8 sin reflexion). `CI=true ./gradlew help --offline` falla solo por no poder resolver AGP (esperado aqui).
- **YAML**: valida con PyYAML; acciones checkout@v4, setup-java@v4, setup-gradle@v4, upload-artifact@v4; permisos `contents: read`; `secrets` en `env` de job es valido; `HAS_KEYSTORE` OK; lint ahora en paso `continue-on-error`, tests/APK debug y release/AAB en pasos separados.

## NO verificado

- Compilacion real de `:app` (AGP, aapt2, Compose compiler, R8, lint): `dl.google.com` bloqueado (maven.google.com redirige a el). Los cambios V-06/V-07/V-08 se escribieron con APIs estandar pero no se compilaron; el `RepeatTimingTest` de `:app` no se ejecuto.
- Ejecucion del workflow actualizado (V-01) y que el SDK preinstalado tenga `platforms;android-35`.
- Todo comportamiento en hardware: transmit bloqueante, patrones largos, HyperOS, aceptacion de patrones impares/trimmed, efecto real del retardo de 300 ms en TVs, existencia del emisor IR del dispositivo.
- Datos MEDIUM/LOW sin medir en equipos reales; periodos RC6 (107 ms) y Kaseikyo (130 ms) y el 2o frame de Sharp segun referencias, sin cotejar con captura.
