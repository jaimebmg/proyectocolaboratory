# Informe del Aprobador (03-approval)

Commit evaluado: `98c4f68` (rama `claude/zen-goldberg-c2zqpx`). Fecha: 2026-12-05.

## Decision: APROBADO CON CONDICIONES (pasa a QA; NO listo para publicar)

El software esta listo para QA en dispositivo. No esta listo para publicacion: nada se ha probado en hardware real,
no se sabe si el Xiaomi 17 Pro Max tiene emisor IR, y falta que el dueno cree la clave de firma y los materiales de ficha de Play.
No hay hallazgos que justifiquen rechazo.

## Evidencia de CI (run 47471228384 sobre 98c4f68)

Leida por mi mismo con `gh api` (jobs y log del job `145520010212`):
- Job y todos los pasos: `success` (el paso "Prepare release signing" fue `skipped` porque no hay secretos `KEYSTORE_*`, esperado).
- `:ircore:test` y `:app:testDebugUnitTest` ejecutados dentro de un `BUILD SUCCESSFUL` (2m32s); `assembleDebug`, `lintDebug`
  (37 s, escribio `lint-results-debug.html`), `assembleRelease` + `bundleRelease` con R8/shrinkResources (`minifyReleaseWithR8`,
  `shrinkReleaseRes`, `packageReleaseBundle`, `signReleaseBundle`) `BUILD SUCCESSFUL` (1m31s).
- Anotaciones del job: solo 2 avisos de plataforma (Node 20 / setup-java v4 deprecados). Unico aviso del compilador:
  `app/build.gradle.kts:19:57` operador Elvis redundante (cosmetico).
- Los 5 artefactos existen y no estan expirados: irremote-debug-apk (8.97 MB), irremote-release-apk (1.17 MB), irremote-release-aab (3.2 MB), irremote-test-reports, irremote-lint-reports.
- LIMITACION: no pude descargar los zip de artefactos (el proxy bloquea `productionresultssa8.blob.core.windows.net`, 403). Por tanto
  NO inspeccione el contenido del reporte de lint ni los XML de tests. Indicio indirecto: el log de `lintDebug` no imprime
  "Lint found N errors/warnings" (AGP lo imprime cuando hay hallazgos), lo que sugiere reporte limpio o casi limpio, pero no esta confirmado.
  Con `abortOnError=false` cualquier error de lint habria sido ignorado por el build.
- Los conteos de tests (77 en `:ircore`) provienen del Verificador (local); el log de CI no los imprime. No hay tests instrumentados ni de UI.

## Checklist de criterios

| # | Criterio | Resultado | Evidencia |
|---|---|---|---|
| 1 | Cumple el objetivo (IR + funciones tipo control universal) | PASA (en codigo) / sin probar en hw | DESIGN.md sec. 3-4 y 01-design: dispositivos por habitacion y tipo, asistente por marca con prueba interactiva ("Si / No, siguiente"), editor de botones (protocolo, Pronto, raw), macros con esperas (`MacroPlanner`), respaldo JSON (SAF + `BackupCodec` con tests), hold-to-repeat (`IrSender.hold`, `RepeatTiming`, retardo 300 ms, tope 30 s). Compila y empaqueta en CI real. Funcionamiento real de transmision NO verificado. |
| 2 | Deteccion clara si no hay emisor IR | PASA | `IrTransmitter.hasIrEmitter()` (`manager?.hasIrEmitter() == true`), `NoIrScreen` con titulo/cuerpo/pista/"Continuar de todos modos" (es/en) y banner. `uses-feature consumerir required=false` permite instalar y explicar. |
| 3 | Sin INTERNET ni recoleccion; coherente con PRIVACY.md | PASA | Manifiesto solo `TRANSMIT_IR`; grep sin `INTERNET` ni `http` en fuentes/manifiesto; `allowBackup=false`; sin SDK de analitica/ads en dependencias (solo AndroidX, Compose, coroutines). PRIVACY.md (es/en) coincide con el manifiesto. Almacenamiento privado `irremote-data.json`. |
| 4 | Sin nombre/marca/assets de AnyMote | PASA | Busqueda sin coincidencias de "anymote" en fuentes, recursos y docs; nombre propio "IR Remote Universal", icono vectorial propio, solo `material-icons-core`. |
| 5 | Honestidad de perfiles de codigos | PASA | `CodeProfile.confidence` HIGH/MEDIUM/LOW mostrado en el asistente (`wizard_confidence`, advertencia si no es HIGH); CODEBASE.md declara "nada medido en hardware"; Toshiba recortado a lo confirmable (V-04); sin codigos para Xiaomi, Roku, Apple TV, A/C, etc. (no inventados). Nota: Samsung/LG HIGH se cruzaron solo contra memoria de LIRC, no contra equipos. |
| 6 | Preparado para publicar | PARCIAL | Pasa: firma de release por `KEYSTORE_FILE/PASSWORD/KEY_ALIAS/KEY_PASSWORD` (env o propiedades), secretos CI `KEYSTORE_BASE64`+3, sin secretos en el repo (`git ls-files` sin .jks/.env), AAB generado, BUILD.md completo, `versionCode=1`/`versionName=1.0.0`, R8 activo, icono adaptativo, PRIVACY.md. Falla/falta: ver "Pendiente del dueno" (release y AAB de CI estan SIN firmar; icono sin capa monocromatica ni PNG de 512 px; politica de privacidad sin URL publica). |

## Condiciones obligatorias antes/durante QA

C-1. QA debe usar el APK **debug** (`irremote-debug-apk`, firmado con clave debug). El APK release de CI esta sin firmar y no se puede instalar.
C-2. Descargar `irremote-lint-reports` desde GitHub (Actions > run 47471228384 > Artifacts) y revisar que no haya errores (severidad Error/Fatal). Si los hay, registrarlos como hallazgos antes de publicar (no bloquea QA). Yo no pude leerlo (ver limitacion arriba).
C-3. El primer paso de QA es confirmar `hasIrEmitter()` en el 17 Pro Max (pantalla "sin emisor IR" o no). Si el equipo NO tiene emisor, la app solo puede validarse a nivel de UI/respaldo y la publicacion queda condicionada a probar en otro telefono con IR.
C-4. Cualquier cambio de codigo posterior a 98c4f68 requiere nueva corrida de CI verde antes de volver a QA.

No hay condiciones de rechazo (cero bloqueantes). Los hallazgos V-12/V-13 quedan aceptados.

## Riesgos residuales aceptados

- R-1 Hardware: existencia del emisor IR en el 17 Pro Max sin confirmar; HyperOS puede restringir portadora o fondo (DESIGN.md riesgo 2); la app ajusta la portadora al rango de `getCarrierFrequencies()`.
- R-2 `ConsumerIrManager.transmit` bloqueante o no, patrones largos/impares (V-02) y el tope de 2048 entradas: sin probar en HAL real.
- R-3 V-11 (ABIERTO, baja): Sony repite 1 frame cada 110 ms en vez de 45 ms; puede no contar como "mantenido" en algunos TV. Aceptado para v1.0.0.
- R-4 Repeticion NEC/hold (retardo 300 ms): posible paso extra de volumen en algunos TV; el intervalo es ajustable.
- R-5 Datos MEDIUM/LOW (descretos on/off, Sony SIRC15/20, audio Sony, RC-6, Panasonic, Toshiba) y periodos RC6 107 ms / Kaseikyo 130 ms / segundo frame de Sharp sin cotejar con capturas.
- R-6 Cobertura de marcas limitada (sin Xiaomi Mi Box/TV, Roku, Apple TV, Fire TV, A/C, proyectores): el usuario debera crear botones personalizados/Pronto.
- R-7 Sin tests de UI/instrumentados; lint no bloqueante (`abortOnError=false`) y `:app` solo cubierto por compilacion y un test unitario.
- R-8 Cambios V-06/V-07/V-08 (ON_PAUSE, semantics, safeDrawingPadding) compilan en CI pero no se vieron en pantalla.
- R-9 Si se importa un backup con IDs que contengan `/` la navegacion falla (V-12).
- R-10 Deprecaciones de acciones de CI (Node 20, setup-java v4): funcionaran por ahora; actualizar a v5 despues.

## Pruebas manuales que el usuario debe hacer en el dispositivo (antes de publicar)

1. Instalar el APK debug (sideload: habilitar "instalar apps desconocidas"). Abrir: confirmar si aparece la pantalla "Este equipo no tiene emisor IR". Si aparece, detener pruebas de transmision.
2. Con emisor: verificar con la camara frontal de otro telefono (o camara que vea IR) que el LED emite al pulsar un boton (apuntar a ~10 cm).
3. Asistente por marca: agregar un TV Samsung / LG / Sony real; recorrer "No, probar el siguiente"; confirmar que power, vol +/-, mute y canales responden. Anotar que perfil funciono y su nivel de confianza.
4. Mantener pulsado volumen: toque corto = un solo paso (sin paso extra); mantener = repeticion continua, se detiene al soltar; probar con TV NEC/LG y Samsung, y con Sony (V-11).
5. Con una tecla pulsada, mandar la app a segundo plano / apagar pantalla: la repeticion debe parar (V-06).
6. Boton personalizado: protocolo+direccion+comando; Pronto Hex valido (p. ej. uno conocido de tu equipo) y uno invalido (debe rechazarlo con mensaje); raw.
7. Actividad/macro con esperas (p. ej. encender TV, esperar 3 s, cambiar entrada); cancelarla a mitad.
8. Respaldo: exportar JSON, borrar datos de la app, importar; verificar dispositivos, botones, macros y ajustes; probar tambien un archivo corrupto/ajeno.
9. Rotacion, modo oscuro/claro/dinamico, tamano de fuente grande, idioma es/en, gestos y barras del sistema (edge-to-edge, `NoIrScreen`).
10. Aire acondicionado: confirmar que el tipo se marca como experimental y que el control queda vacio (sin codigos inventados).
11. Rendimiento/bateria: uso prolongado sin crashes; ver que no hay trafico de red (sin permiso INTERNET: confirmarlo en Ajustes > Apps > Permisos).
12. Probar con otro equipo que tenga IR si el 17 Pro Max no lo tiene (R-1).

## Pendiente del dueno para publicar

Sideload (uso personal): suficiente instalar el APK debug de CI (artefacto `irremote-debug-apk`). Para un release firmado instalable por sideload:
1. Crear una clave: `keytool -genkeypair -v -keystore upload-keystore.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000` y guardarla fuera del repo con respaldo seguro (perderla impide actualizar).
2. Crear los secretos de repositorio en GitHub: `KEYSTORE_BASE64` (`base64 -w0 upload-keystore.jks`), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; relanzar el workflow para obtener APK y AAB firmados (hoy salen sin firmar: el paso de firma fue `skipped`).

Google Play:
3. Cuenta de desarrollador de Play (pago unico) y, segun el tipo de cuenta, requisitos de prueba cerrada antes de produccion (cuentas personales nuevas).
4. Crear la app, activar Play App Signing y subir el AAB firmado con la clave de subida; incrementar `versionCode` en cada subida.
5. Alojar PRIVACY.md en una URL publica (p. ej. GitHub Pages) y declararla; completar el formulario de Seguridad de los datos ("no se recopilan datos") y la clasificacion de contenido.
6. Materiales de ficha: icono 512x512, grafico de funciones 1024x500, capturas, descripcion es/en. Recomendado: anadir icono monocromatico (themed icon) y un PNG final del icono.
7. Declarar que el hardware IR es opcional (`consumerir required=false`) y aclarar en la descripcion que requiere un telefono con emisor IR y que los codigos no estan verificados en todos los modelos.
8. Antes de publicar: cumplir C-2 y las pruebas manuales 1-12; resolver o aceptar por escrito los riesgos R-1 a R-5.
