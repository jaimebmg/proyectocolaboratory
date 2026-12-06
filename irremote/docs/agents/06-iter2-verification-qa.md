# 06 - Verificación y QA, iteración 2

Base: 8b85728 (CI verde). Verificador independiente; `:app` no se puede compilar localmente (lo compila la CI).

## Hallazgos

| ID | Sev. | Estado | Descripción |
|---|---|---|---|
| V2-01 | Alta | Corregido | Netflix 0x56 estaba MEDIUM y Guía 0xAB HIGH sin fuente independiente. En IRDB (`codes/LG/TV/4,-1.csv`, NEC1 dispositivo 4) no aparecen 0xAB (Guía), 0x56 (Netflix) ni 0x5C (Prime). Guía baja a MEDIUM, Netflix a LOW (Prime ya LOW). Ningún valor sin respaldo es HIGH. |
| V2-02 | Media | Corregido | Test del Diseñador circular (valores LIRC escritos por él mismo). Nuevo `Iter2QaTest.lgKeysMatchIndependentIrdbTable` usa los números decimales copiados de IRDB y exige que toda tecla HIGH esté en esa tabla o sea del conjunto básico ya probado por el usuario. |
| V2-03 | Media | Corregido | Una grabación de macro seguía activa al salir de la pantalla del control (VM la conserva) sin ninguna indicación en Inicio. Ahora Inicio muestra la tarjeta de grabación con "Terminar y editar" / "Descartar". |
| V2-04 | Baja | Corregido | Botones del editor de macros "xN", "▲" y "▼" sin descripción de accesibilidad. Añadidos `contentDescription` (strings es/en nuevas `macro_step_up/down`, `macro_repeat`). |
| V2-05 | Baja | Aceptado | Un botón borrado reaparece al ejecutar la sincronización. DECISIÓN: aceptable porque solo ocurre por acción explícita (tarjeta o menú); no hay persistencia de "borrados" sin cambiar el formato de respaldo. Limitación: la tarjeta "Añadir teclas nuevas" vuelve a aparecer en cada apertura si el usuario borró teclas del perfil a propósito (molesto, no dañino). |
| V2-06 | Baja | Aceptado | Edición del macro (nombre/pasos) se pierde si el proceso muere (`remember`, no `rememberSaveable`); la rotación no afecta (`configChanges` en el manifest). Un borrador sin guardar tras gesto atrás se limpia en el siguiente "Crear macro". |
| V2-07 | Info | OK | Teclas atenuadas (sin botón) no transmiten: `onDown` solo llama a `pressStart` si hay botón; en modo edición abre el editor y no graba. Ejecución concurrente: `runMacro` rechaza si hay una activa. Repetición xN limitada a 1..20 y total 200 pasos; el grabador se limita a 100 pulsaciones. Reordenar usa `MacroTools.move` con límites. Paridad es/en verificada por test. |
| V2-08 | Info | Limitación | Casos límite de ProfileSync: botón personalizado (sin `key`) con el código de una tecla del perfil no cuenta como esa tecla, así que la sincronización añade la tecla estándar (código duplicado, inofensivo). |

## Códigos LG (dirección 0x04), contraste con IRDB

Confirmadas en IRDB (HIGH o MEDIUM por dependencia del modelo): Info 0xAA, Play 0xB0, Pausa 0xBA, Stop 0xB1, FF 0x8E, Rew 0x8F,
Rojo 0x72, Verde 0x71, Amarillo 0x63, Azul 0x61 (HIGH); Q.Menu 0x45, Aspecto 0x79 (ARC), Subtítulos 0x39 (CC), Teletexto 0x20,
Favoritos 0x1E (FAV), Lista 0x53, Sleep 0x0E (existen en IRDB, pero la función depende del modelo; se dejan MEDIUM).
No confirmadas: Guía 0xAB (MEDIUM), Netflix 0x56 y Prime 0x5C (LOW). Home 0x7C no tiene etiqueta fiable en IRDB, pero es la tecla básica
que ya funcionó al usuario (conjunto básico).
La conversión MSB (LIRC 20DFxxxx) a LSB (NEC) se comprobó con la inversión de bits en `Iter2Test`; los números de IRDB están en decimal.

## Cambios de confianza
Guía HIGH -> MEDIUM; Netflix MEDIUM -> LOW. Sin eliminaciones.

## Tests añadidos (`Iter2QaTest`)
Tabla IRDB independiente; ninguna tecla sin fuente es HIGH; todo patrón de todos los perfiles válido y comandos LG únicos; ProfileSync
idempotente, sin duplicados, sin sobrescribir códigos editados, borrado, marca/tipo/mayúsculas, perfil discreto, botones personalizados;
plantillas con dispositivos sin POWER_ON/INPUT; abrir un respaldo JSON de la versión anterior (con clave desconocida), sincronizar y
volver a serializar.

## No se pudo verificar
- Compilación y ejecución de `:app` (solo CI); comportamiento real en pantalla (recomposición, diálogo xN, tarjeta de grabación en Inicio).
- Respuesta real de cada tecla en el LG del usuario; solo hay fuentes de terceros (IRDB), no el modelo concreto.
- Guía, Netflix y Prime: sin fuente consultable.

## Pruebas manuales en el LG
Seguras (HIGH, probar primero): Info, Play/Pausa/Stop, Rew/FF, 4 colores.
MEDIUM (la tecla lleva "?"): Q.Menu, Aspecto, Subtítulos, Teletexto, Favoritos, Lista de canales, Dormir, Guía.
LOW (probablemente no respondan en tu modelo): Netflix, Prime Video; si fallan, edita la tecla en modo edición o crea un botón personalizado.
YouTube, Disney+ y Apps no tienen código: hay que asignarlos a mano.
Macros: crear desde plantilla "Ver TV" y ejecutarla; grabar una macro, salir al inicio y comprobar la tarjeta de grabación; probar xN y reordenar.

## CI
Commit ad5fa8a, run 47592529845: verde. Tests 118 (ircore 115, app 3), 0 fallos. Lint: 28 incidencias, 0 errores (26 Warning, 2 Information; ninguna nueva de severidad Error).
