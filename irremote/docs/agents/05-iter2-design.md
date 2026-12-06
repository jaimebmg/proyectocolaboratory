# 05 - Diseño, iteración 2 (feedback del usuario en Redmi)

Feedback: (1) el LG no tenía todas las funciones Smart TV; (2) no se encontraban las macros.

## Qué cambió

**Códigos / modelo (`:ircore`)**
- Nuevas `StdKey` (ids persistidos): netflix, prime_video, youtube, disney_plus, settings, q_menu, apps, ch_list,
  favorites, subtitle, text, aspect, sleep.
- `CodeProfile.mediumKeys` / `lowKeys` + `keyConfidence(key)`. No se persisten (el perfil no se guarda), por lo que
  el formato JSON de respaldo no cambia.
- Perfil LG ampliado con 20 teclas (tabla y confianza en `CODEBASE.md` 2.1).
- `ProfileSync`: migración de dispositivos existentes (snapshot de botones) + `isUnverified` para marcar con "?".
- `MacroTools` (mover, repetir, duplicar, plantillas powerOnAll/powerOffAll/watchTv) y `MacroRecorder`.
- Tests: `Iter2Test` (equivalencia LIRC de cada tecla nueva, subconjuntos de confianza, sync, plantillas,
  mover/repetir/duplicar, grabador, paridad de strings es/en y que toda StdKey tenga `key_<id>`).

**App**
- `RemoteScreen`: secciones "Smart TV / Apps" y "Más teclas" (`Section.Group`: solo teclas presentes; en modo
  edición todas, atenuadas, para asignarles un código), tarjeta "Añadir teclas nuevas", nota de teclas con "?",
  icono de macros en la barra, menú "Grabar macro" y "Actualizar teclas desde el perfil", tarjeta de grabación.
- `HomeScreen`: pestaña "Macros", estado vacío con explicación, botón grande "Crear macro" y 3 plantillas.
- `MacroEditorScreen`: borrador (`macroDraft`), botón "xN" por paso, duplicar, reordenar mediante `MacroTools.move`.
- Strings es/en en paridad; "Actividades" -> "Macros" en toda la UI.

## Qué no se incluyó
- LG: YouTube, Disney+, Apps, 3D, AD y similares (sin código respaldable). Se pueden añadir como botón
  personalizado (modo edición: tocar la tecla atenuada y pegar el código).
- Atajos dinámicos del launcher y widget de inicio: pendientes (riesgo de compilación sin poder compilar `:app`
  localmente; requieren manifest/intent handling).
- Programación horaria/alarmas: futuro (permiso de alarma exacta).
- "Añadir a macro" por pulsación larga de una tecla: se resolvió con el modo "Grabar macro".

## Qué debe revisar el Verificador
1. Compilación de `:app` (no compilable localmente): `HomeScreen` (lambdas `onTemplate` con tipo funcional como
   parámetro), `RemoteScreen` (nuevo parámetro `onNewMacro`, `Section.Group`, imports `clickable`, `ListItem`,
   `PlayArrow`), `MacroEditorScreen` (`val leave`, diálogo de repetición con `remember` dentro de `if`).
2. Cada código LG nuevo contra una fuente independiente; sobre todo Netflix 0x56, Prime 0x5C (LOW), Sleep 0x0E,
   Lista 0x53.
3. `ProfileSync.matchingProfile` con dispositivos de usuario editados (si ningún botón conserva el código del
   perfil, no se actualiza).
4. Borrador de macro: se limpia al salir del editor con el botón de la barra; con el gesto atrás del sistema queda
   hasta el próximo "Crear macro" (que lo limpia), pero no afecta a plantillas/grabación nuevas.
5. Grabación: las pulsaciones se registran en `MainViewModel.pressStart` (también en otros controles);
   no se registran en modo edición.
