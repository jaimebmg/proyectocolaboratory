# IR Remote Universal - Diseño

Control remoto infrarrojo universal para Android que usa el emisor IR del teléfono
(`ConsumerIrManager`). Objetivo de producto: replicar la funcionalidad de una app de control
universal clásica (dispositivos, habitaciones, control por tipo, asistente por marca, botones
personalizados, actividades/macros, favoritos, respaldo) sin reutilizar nombre, logotipos ni
assets de ninguna app existente. Nombre: **IR Remote Universal**, `applicationId = app.irremote.universal`.
Idiomas: español (por defecto, `values/`) e inglés (`values-en/`).

## 1. Arquitectura

```
irremote/
  ircore/   Kotlin/JVM puro. TODA la lógica verificable. 0 dependencias Android.
  app/      Android (Compose + Material3). Solo pegamento: UI, hardware, archivos.
```

### `:ircore` (verificado por tests JUnit5 en CI y localmente)

| Paquete | Contenido |
|---|---|
| `core.ir` | `IrProtocol`, `IrEncoder` (patrones en us), `IrSignal` (frame + repetición), `Pronto` (parser y generador), `CarrierFrequencies`, `NumberParser`, `ToggleTracker`, `IrPatterns` |
| `core.model` | `Device`, `RemoteButton`, `ButtonAction` (protocolo / Pronto / raw), `Macro` + `MacroStep`, `MacroPlanner`, `AppSettings`, `AppData`, `BackupCodec` (JSON versionado) |
| `core.codes` | `BrandDatabase`, `BrandEntry`, `CodeProfile` (con `confidence`) |
| `core.json` | Lector/escritor JSON mínimo sin dependencias |

### `:app` (no compilable en el entorno de diseño, ver riesgos)

MVVM con inyección manual (`AppContainer`, sin Hilt):

```
MainActivity -> AppRoot (tema, NoIrScreen / carga / NavHost)
  ui/screens/*           Composables sin lógica de negocio
  ui/MainViewModel       estado (StateFlow<AppData>), CRUD, macros, backup
  ui/WizardViewModel     máquina de estados del asistente "agregar dispositivo"
  domain/IrSender        pulsar / mantener -> IrSignal -> transmitter (Mutex)
  data/IrTransmitter     ConsumerIrManager (hilo IO, NonCancellable)
  data/AppRepository     StateFlow<AppData> + JsonFileStore (archivo atómico)
```

### Flujo de una pulsación

1. `RemoteKey` (pointerInput + `detectTapGestures.onPress`) llama `vm.pressStart(device, button)`.
2. `IrSender.hold`: construye la `IrSignal` (alterna el bit toggle de RC5/RC6 por dispositivo),
   elige la portadora con `CarrierFrequencies.choose(freq, rangos del hardware)` y transmite
   `signal.tapPattern()` (Sony: 3 frames idénticos).
3. Si el botón es `repeatable`, repite `signal.repeatPattern()` (NEC: código de repetición
   9000/2250/562; JVC: frame sin cabecera; Samsung/RC5/RC6/Sony: el mismo frame) separando los
   inicios de frame al menos `repeatIntervalMs` (ajuste). La tarea se cancela en `pressEnd()`.
4. `ConsumerIrManager.transmit` corre en `Dispatchers.IO` dentro de `NonCancellable`, para que un toque
   muy corto no pierda el frame ya iniciado.

## 2. Decisiones

- **Módulo JVM puro** para protocolos y datos: es lo único que se puede compilar y probar sin SDK de
  Android. Los patrones terminan con el silencio necesario para respetar el periodo de frame
  (NEC 108 ms, Sony 45 ms, RC5 113.792 ms, ...), de modo que concatenar frames es conforme a la especificación.
- **JSON propio** (sin kotlinx.serialization) para minimizar riesgo de build y plugins.
  El mismo formato sirve para persistencia y respaldo (versión 1).
- **Persistencia en un solo archivo JSON** (`filesDir/irremote-data.json`), escritura vía archivo temporal.
  Si el archivo está corrupto se conserva como `.corrupt` y la app arranca vacía.
- **Sin Hilt ni Room**: `AppContainer` + `ViewModelProvider.Factory`.
- **`android:allowBackup="false"`**: los datos solo salen del dispositivo por exportación explícita (SAF).
- **Lint no bloqueante** (`abortOnError=false`) porque el código Android no pudo lint-earse al escribirse;
  los reportes se suben como artefacto en CI. Endurecer en cuanto exista una corrida limpia.
- **`:app` condicional** en `settings.gradle.kts` (`-PwithApp=true` o variable `CI`), ver `BUILD.md`.
- Íconos: solo `material-icons-core`; el resto de etiquetas son texto (evita dependencia de iconos extendidos).
- Haptics: `LocalHapticFeedback` (no requiere permiso `VIBRATE`).
- Permisos: `INTERNET` y `REQUEST_INSTALL_PACKAGES` solo para la actualización desde la app (ver abajo); Internet nunca se usa
  salvo que el usuario pulse «Buscar actualizaciones». Permiso `TRANSMIT_IR` (normal, se concede al instalar) y
  `<uses-feature android.hardware.consumerir required="false">` para poder instalar en equipos sin IR y explicarlo en pantalla.

### Actualización desde la app (iteración 3)

- **Lógica pura** en `:ircore` (`core/update/UpdateChecker.kt`, 16 tests): parsea `GET /repos/jaimebmg/proyectocolaboratory/releases?per_page=20`,
  ignora borradores y tags que no empiecen por `irremote-v`, toma el de mayor `versionCode` (línea `versionCode: N` del cuerpo; si falta,
  último número del tag `irremote-v1.0.N`) y lo compara con `BuildConfig.VERSION_CODE`: mayor = hay actualización; igual/menor o sin
  lanzamientos = al día. Busca el asset `IR-Remote-Universal.apk` (URL de github.com del repo o `*.githubusercontent.com`, <= 100 MB) y su SHA-256
  (línea `sha256:` del cuerpo, `digest` del asset o el asset `.sha256`). Se aceptan pre-releases (el CI publica así).
- **App**: `UpdateViewModel` (estado sobrevive a rotación), `data/UpdateNetwork.kt` (HttpURLConnection, HTTPS, redirecciones manuales con
  validación de host en cada salto, tamaño máximo, cancelación), sección «Actualizaciones» en Ajustes. Descarga a `cacheDir/updates`, verifica
  SHA-256, y lanza `ACTION_VIEW` con `FileProvider` (`${applicationId}.updates`, solo `cache/updates/`). Si `canRequestPackageInstalls()` es
  falso explica y abre `ACTION_MANAGE_UNKNOWN_APP_SOURCES`. Solo manual, sin trabajo en segundo plano.
- **Firma**: Android solo actualiza con la misma firma. Con secretos `KEYSTORE_*` el APK debug (el instalable) se firma con la clave estable;
  sin secretos sigue con la clave debug aleatoria y no se publica release. La primera instalación firmada con la clave estable exige desinstalar
  la versión anterior una vez (la UI y la documentación lo advierten).
- **Google Play**: si algún día se publica allí, compila con `-PUPDATES_ENABLED=false` (oculta la sección) y quita
  `REQUEST_INSTALL_PACKAGES` del manifiesto: Play lo restringe y la tienda actualiza la app.

## 3. Alcance

### v1 (este repositorio)
Detección de emisor IR y pantalla explicativa; dispositivos por habitación; control por tipo
(TV, decodificador, A/C experimental, audio, DVD, proyector, ventilador, personalizado) con
D-pad, volumen, canal, mute, menú/home/back, teclado numérico, transporte y botones de colores;
asistente por marca con prueba interactiva ("¿respondió tu equipo? Sí / No, probar el siguiente");
editor de botones (protocolo + dirección + comando, Pronto Hex o raw); actividades con esperas
configurables; favoritos; respaldo/restauración JSON (SAF); ajustes (háptica, intervalo de repetición,
espera por defecto, tema sistema/claro/oscuro/dinámico).

### Futuro (no incluido)
Widgets / Quick Settings tile / notificación persistente; control por teclas de volumen; Wear OS;
búsqueda de códigos por fuerza bruta; importación de LIRC / Flipper `.ir` / Pronto en lote;
aprendizaje IR (los teléfonos no tienen receptor); dispositivos por Wi-Fi/Bluetooth (Roku, Apple TV,
Chromecast); voz; A/C con estados completos (requiere codificadores por marca y verificación en hardware);
mayor base de códigos (Xiaomi Mi Box/Mi TV, Roku, Apple TV, Fire TV, soundbars, proyectores, decodificadores).

## 4. Mapa de funcionalidades de control universal -> esta app

| Funcionalidad habitual | Aquí |
|---|---|
| Lista de equipos / habitaciones | `HomeScreen` (agrupado por habitación) |
| Control por tipo de equipo | `RemoteScreen` (secciones según `DeviceType`) |
| Agregar equipo por marca + prueba | `WizardScreen` + `WizardViewModel` + `BrandDatabase` |
| Botones personalizados | `ButtonEditorScreen` (+ modo edición del control) |
| Macros (antes "Actividades") | `MacroEditorScreen`, `MacroPlanner`, `MacroTools` (plantillas, mover/repetir/duplicar), `MacroRecorder`, `MainViewModel.runMacro/startRecording` |
| Teclas Smart TV / extras y actualización de perfil | `RemoteScreen` (`Section.Group`), `ProfileSync`, `CodeProfile.mediumKeys/lowKeys` |
| Favoritos | Estrella en equipos y actividades, pestaña Favoritos |
| Mantener para repetir | `IrSender.hold` con frames de repetición del protocolo |
| Copia de seguridad | `BackupCodec` + SAF (`CreateDocument` / `OpenDocument`) |
| Temas | `IrRemoteTheme` |
| Widgets, Wear, voz, Wi-Fi/BT, aprendizaje IR | Fuera de v1 |

## 5. Riesgos conocidos

1. **Hardware**: el equipo debe tener emisor IR. El Xiaomi 17 Pro Max *debería* tenerlo, pero no se ha
   verificado; la app lo detecta con `hasIrEmitter()` y muestra una pantalla clara si falta.
2. **HyperOS / Xiaomi**: algunos fabricantes restringen rangos de portadora o aplican filtros. La app lee
   `getCarrierFrequencies()` y ajusta la frecuencia al borde del rango más cercano (`CarrierFrequencies.choose`);
   una desviación grande puede dejar el control sin efecto. El fabricante puede además exigir que la app no
   esté en segundo plano o forzar su propia capa (apps "Mi Remote" del sistema).
3. **Tamaño del patrón**: Android no documenta un máximo; algunas HAL rechazan patrones largos. Los frames
   integrados son cortos (Kaseikyo: 100 entradas; Sharp: 64). Las señales Raw se limitan a 2048 entradas.
   `transmit` puede lanzar `IllegalArgumentException`/`SecurityException`: se captura y se informa.
4. **Bloqueo de `transmit`**: en muchos equipos bloquea hasta terminar el patrón; en otros regresa de inmediato.
   El repetidor mide el tiempo desde el inicio de cada frame (`RepeatTiming`) y no asume ninguno de los dos.
5. **Código Android sin compilar de extremo a extremo**: ver `agents/01-design.md` para lo que sí se verificó.
6. **Datos de códigos**: provienen de tablas públicas recordadas por el autor, no medidas en hardware;
   ver `CODEBASE.md` (política de confianza).
7. **Repetición NEC al tocar**: un toque que dure más del intervalo de repetición puede enviar un código de
   repetición y que algunos TV den un paso extra de volumen; el intervalo es ajustable.

## Iteración 2 (macros y teclas LG)

- La pestaña "Actividades" pasó a "Macros": estado vacío explicativo, botón "Crear macro" y plantillas
  (encender todo, apagar todo, ver TV) que prellenan el editor mediante `MainViewModel.macroDraft`.
- El control remoto tiene un icono de macros (ejecutar/crear), "Grabar macro" en el menú y una tarjeta de grabación
  que registra las pulsaciones con la espera predeterminada entre ellas; al terminar abre el editor.
- El editor permite reordenar, repetir un paso N veces (x2..x20) y duplicar la macro.
- Futuro, no implementado: programación horaria (requiere alarmas exactas), atajos dinámicos del launcher
  (`ShortcutManager`) y widget de inicio para ejecutar una macro con un toque.

## Iteración 4 (Explorador de comandos y perfil Huawei confirmado)

- Perfil `huawei_ec2108v5_nec_b3` ajustado con lo probado en un EC2108V5 real de ETB: dirección 0xB3 correcta;
  dígitos 0-9, ABAJO, IZQUIERDA y DERECHA funcionan; el comando 0x88 es **MUTE** (se publicaba como HOME y se retiró).
  El nivel del perfil es MEDIUM (dirección confirmada); `lowKeys` marca como "?" el resto (POWER, CH+/-, VOL+, OK, INFO,
  BACK). El test del asistente envía MUTE (`CodeProfile.preferredTestKey`), no POWER, que no funciona en ETB.
- Nueva pantalla **Explorador de comandos** (menú ⋮ del control "Explorar comandos" y botón en el editor de botones):
  barre comandos (o, opcionalmente, direcciones con comando fijo) de un protocolo para descubrir qué hace cada código y
  asignarlo a una tecla estándar o a un botón personalizado del dispositivo. No depende de `ProfileSync`: sirve para
  corregir cualquier tecla (p. ej. Encender) de dispositivos ya creados.
- Lógica en `:ircore` (`core/explore/CommandExplorer.kt`): `SweepSpec` (validación por `IrProtocol.commandBits/addressBits`,
  tope 255, intervalo 400-3000 ms), `SweepState` (siguiente/anterior/saltar con clamp, nunca envuelve), `CommandExplorer.assign`
  (una tecla = un botón; reemplazar conserva id, etiqueta y repetible; personalizados por etiqueta sin distinguir mayúsculas).
- UI: `ExplorerViewModel` (sobrevive a la rotación) + `ExplorerScreen`. Se pausa en `ON_PAUSE`/salida (nunca transmite en
  segundo plano), mantiene la pantalla encendida solo mientras barre (`FLAG_KEEP_SCREEN_ON` en un `DisposableEffect`) y
  reutiliza `IrSender` (mutex: nunca dos transmisiones a la vez). Tras asignar, el barrido avanza al siguiente comando y
  queda en pausa (el usuario pulsa Iniciar para seguir).
- Modo "Barrer direcciones": incluido (comando fijo, direcciones 0..255; tope 255 también en NEC extendido de 16 bits).
- Pendiente: barrido de direcciones de 16 bits completas, protocolos con campo extra (Panasonic), asignar a Pronto/Raw.

## Iteración 5 (latencia del decodificador y pantalla "Códigos asignados")

Problema: en un Huawei EC2108V5 (ETB) las teclas asignadas con el explorador no funcionaban al probarlas: el equipo reacciona
con retraso y, al pulsar "¡Ese reaccionó!", ya se había enviado el comando siguiente.

- **Pantalla "Códigos asignados"** (menú ⋮ del control y botón en el explorador, ruta `codes/{deviceId}`, `CodesViewModel`):
  lista todos los botones con protocolo, dirección y comando en decimal y hex (Pronto/Raw solo lectura), origen (perfil,
  explorador, editado a mano, desconocido), "Probar", afinado `◀ −1`, `+1 ▶`, `−10`, `+10` (guardan y transmiten al instante),
  "Editar" (dirección/comando con validación de rango por protocolo), "Deshacer" (valor al abrir la pantalla), buscador,
  y "Copiar lista" / "Compartir lista" (texto plano para pasar los códigos al desarrollador). Autoguardado, indicado arriba.
- **Explorador**: intervalo por defecto 1500 ms (rango 400-3000), aviso de latencia, historial de los últimos 8 comandos y
  "Retraso de reacción" (0-3, recordado en ajustes, defecto 1). "¡Ese reaccionó!" detiene el barrido, abre el diálogo con los
  candidatos actual/-1/-2/-3 (edad en segundos, botón "¿Este es?" que lo reenvía), reenvía el preseleccionado y asigna el
  que el usuario confirme. Tras asignar aparece "Probar ahora" y "Seguir" (el barrido sigue en pausa hasta pulsar).
- Modelo: `RemoteButton.origin` y `AppSettings.explorerReactionSteps`, ambos opcionales en el respaldo (sin cambio de versión).
