# Base de códigos y formatos

## 1. Política de confianza (`Confidence`)

Cada `CodeProfile` (un juego de códigos por marca y tipo) declara `confidence`:

| Valor | Significado | Uso en la app |
|---|---|---|
| `HIGH` | Valores ampliamente publicados (tablas LIRC/IRremote, documentación del protocolo) y verificados contra otra representación en los tests (p. ej. el valor LIRC `0x20DF10EF` de LG power equivale a dirección 0x04, comando 0x08). Aun así dependen del modelo. | El asistente recomienda la prueba interactiva. |
| `MEDIUM` | Recordado de fuentes comunitarias, no cruzado contra hardware. | Advertencia amarilla en el asistente; la prueba interactiva es obligatoria en la práctica. |
| `LOW` | Intento de respaldo o parcial (p. ej. Sony SIRC de 20 bits). | Igual que MEDIUM. |

**Nada de la base fue medido en hardware real por este proyecto.** Los perfiles MEDIUM y LOW requieren la prueba
interactiva ("¿respondió tu equipo? Sí / No, probar el siguiente código"). Cada marca puede tener varios juegos
alternativos; el asistente los recorre en orden (`BrandEntry.profiles`).

**No incluido a propósito** (no se pudo recordar con confianza suficiente): Xiaomi Mi Box / Mi TV, Roku, Apple TV,
Amazon Fire TV, aires acondicionados (cualquier marca: usan tramas de estado largas), soundbars distintas de Sony,
proyectores, ventiladores, decodificadores. Se agregan con el editor de botones.

## 2. Perfiles incluidos

| id | Protocolo / dirección | Confianza | Teclas |
|---|---|---|---|
| `samsung_tv_s32_07` | Samsung32, dir 0x07 | HIGH | power, vol, mute, canal, input, menú, info, D-pad/OK, back, exit, home, 0-9 |
| `samsung_tv_s32_07_discrete` | Samsung32, dir 0x07 | MEDIUM | power off 0x98 / on 0x99 |
| `lg_tv_nec_04` | NEC, dir 0x04 | HIGH (con teclas MEDIUM/LOW, ver 2.1) | power 0x08, vol+ 0x02, vol- 0x03, mute 0x09, ch+ 0x00, ch- 0x01, input, menú/ajustes 0x43, home, D-pad/OK, back, exit, 0-9 (0x10-0x19) + teclas ampliadas de 2.1 |
| `lg_tv_nec_04_discrete` | NEC, dir 0x04 | MEDIUM | on 0xC4 / off 0xC5 |
| `sony_tv_sirc12_1` | SIRC 12, dir 1 | HIGH | power 21, vol+ 18, vol- 19, mute 20, ch+ 16, ch- 17, input 37, dígitos |
| `sony_tv_sirc15_1` | SIRC 15, dir 1 | MEDIUM | igual |
| `sony_tv_sirc20_1` | SIRC 20, dir 1 | LOW | igual |
| `sony_audio_sirc12_16` | SIRC 12, dir 16 | MEDIUM | power, vol, mute |
| `philips_tv_rc5_0` | RC-5, sistema 0 | HIGH | power 12, mute 13, vol 16/17, canal 32/33, 0-9 |
| `philips_tv_rc6_0` | RC-6 modo 0, sistema 0 | MEDIUM | igual |
| `panasonic_tv_kaseikyo` | Kaseikyo vendor 0x2002, addr 0x0080 | MEDIUM | solo power (0x3D) |
| `toshiba_tv_nec_40` | NEC, dir 0x40 | MEDIUM | power, vol, mute, canal, 0-9 |
| `huawei_ec2108v5_nec_b3` | NEC, dir 0xB3 | MEDIUM (ver 2.3) | confirmadas: 0-9, abajo, izq., der., mute (0x88); LOW: power, canal, vol+, OK, info, atrás |

Los comandos de Sony en `HIGH` son solo los básicos; no se incluyeron teclas de navegación porque no se
pudieron confirmar.

### 2.1 LG: teclas ampliadas (iteración 2)

Comandos NEC con dirección 0x04 (valor LIRC MSB entre paréntesis; los tests comprueban la equivalencia).
La confianza por tecla vive en `CodeProfile.mediumKeys` / `lowKeys` (el resto hereda la del perfil).

| Tecla | Comando | Confianza |
|---|---|---|
| Info 0xAA (20DF55AA) | | HIGH |
| Play 0xB0, Pausa 0xBA, Stop 0xB1, FF 0x8E, Rew 0x8F | | HIGH |
| Rojo 0x72, Verde 0x71, Amarillo 0x63, Azul 0x61 | | HIGH |
| Q.Menu 0x45, Aspecto 0x79, Dormir (sleep) 0x0E, Netflix 0x56, Prime Video 0x5C | | HIGH (confirmadas en un LG real por el usuario) |
| Guía 0xAB (20DFD52A), Subtítulos 0x39, Teletexto 0x20, Favoritos 0x1E, Lista de canales 0x53 | | MEDIUM (sin probar) |

En la pantalla del control las teclas MEDIUM/LOW llevan una "?" hasta que el usuario las prueba (pulsarlas; si no
responden, modo edición para cambiar el código, o botón personalizado).

**No incluido (no se pudo respaldar):** YouTube, Disney+ y Apps (los controles IR LG no los traen o el código no se
recuerda con seguridad; el magic remote usa RF/Bluetooth), 3D, AD, Simplink, Flashback, TV/Radio, teclas de
pantalla táctil. "Ajustes" comparte el comando 0x43 con `MENU` (no se duplica); `StdKey` ya existen `NETFLIX`,
`PRIME_VIDEO`, `YOUTUBE`, `DISNEY_PLUS`, `SETTINGS`, `APPS` para que otras marcas o botones editados los usen.

### 2.2 Dispositivos existentes y perfiles

El dispositivo guarda un *snapshot* de sus botones; no referencia el perfil por id. `ProfileSync` (en `:ircore`)
localiza el perfil por marca + tipo y comprobando que al menos un botón conserve el código del perfil, y
añade las teclas que faltan sin tocar ni borrar las existentes. En la UI: tarjeta "Añadir teclas nuevas" en el
control y menú "Actualizar teclas desde el perfil". Un botón que el usuario borró vuelve a aparecer si se ejecuta la
actualización (acción explícita).

### 2.3 Huawei EC2108V5 (ETB Colombia)

Probado por el usuario en un decodificador real: la dirección NEC 0xB3 es correcta. **Confirmados en dispositivo**
(sin marca "?", nivel MEDIUM del perfil): dígitos 0-9, ABAJO, IZQUIERDA, DERECHA y MUTE = comando 0x88
(`rev8(0x11)`, valor `0xCD3211EE` del gist que allí figuraba como HOME). **No confirmados** (`lowKeys`, "?"): POWER
(se sabe que no funciona), CH+/CH-, VOL+, OK, INFO, BACK, copiados de un proyecto de otro operador. UP y VOL- siguen
omitidos (códigos duplicados en la fuente). HOME ya no existe en el perfil. Para completar el resto de teclas usa el
**Explorador de comandos** (§6). El test del asistente envía MUTE (`preferredTestKey`).

## 3. Convenciones de dirección / comando

- Valores **lógicos**, como en IRremote ("address 0x04, command 0x08"). El orden de bits en el cable lo resuelve `IrEncoder`.
- Los valores LIRC en notación MSB (`0x20DF10EF`) se convierten invirtiendo bits de cada byte: `0x20->0x04`, `0x10->0x08`.
- `NEC`: dirección 8 bits + complemento. `NEC_EXT`: dirección de 16 bits (byte bajo primero). `NEC2`: igual que NEC pero repite el frame completo.
- `SAMSUNG32`: dirección 8 bits enviada dos veces + comando + complemento.
- `SONY12/15/20`: comando 7 bits; dirección 5 / 8 / 13 bits (en 20 bits los 8 superiores son el campo extendido). 3 frames por pulsación.
- `RC5`: dirección 0-31, comando 0-63. `RC5X`: comando 0-127 (bit 6 invertido en S2). `RC6`: modo 0, dirección y comando de 8 bits. El bit toggle alterna en cada pulsación.
- `PANASONIC` (Kaseikyo 48 bits): bytes `[vendor lo, vendor hi, addr lo, addr hi, comando, addr lo ^ addr hi ^ comando]`;
  `extra` = vendor (0 = 0x2002); `address` = `addr lo | addr hi << 8` (el nibble bajo de `addr lo` es la paridad del vendor, para 0x2002 vale 0).
  Equivale al Pronto `4004 0100 BCBD` notación MSB (power).
- `JVC`: 16 bits, la repetición omite la cabecera. `SHARP`: 15 bits en dos frames (el segundo con comando invertido). `RCA`: 12 bits + 12 invertidos.

### Confianza por protocolo (implementación)

| Protocolo | Confianza | Nota |
|---|---|---|
| NEC, Samsung32, Sony SIRC, RC5 | Alta | Tiempos y estructura estándar; tests con vectores a mano y decodificadores independientes. |
| RC6, Kaseikyo/Panasonic, JVC, NEC2, RC5X | Media | Estructura estándar; periodos de frame y detalles (p. ej. 107 ms en RC6, 130 ms en Kaseikyo) tomados de memoria. |
| Sharp, RCA | Baja/Media | Segundo frame de Sharp y periodos de RCA recordados de referencias, sin verificación cruzada. |

## 4. Pronto Hex

Se soporta el tipo `0000` (modulado): `0000 FFFF ONCE REPEAT <pares>`. La frecuencia es `1e6 / (FFFF * 0.241246)`.
La secuencia "once" se usa como primer frame y la "repeat" como frame de repetición; si solo existe "repeat" se usa
para ambos. `Pronto.toPronto` genera un código de una sola secuencia. Se rechazan tipos distintos de `0000`.

## 5. Formato JSON de respaldo (versión 1)

```json
{
  "format": "irremote-backup",
  "version": 1,
  "settings": { "haptics": true, "repeatIntervalMs": 110, "theme": "system", "defaultMacroDelayMs": 500, "explorerReactionSteps": 1 },
  "devices": [{
    "id": "uuid", "name": "TV Sala", "room": "Sala", "type": "tv", "brand": "LG", "favorite": false,
    "buttons": [{
      "id": "uuid", "key": "power", "label": "Power", "repeatable": false, "origin": "explorer",
      "action": { "kind": "protocol", "protocol": "nec", "address": 4, "command": 8, "extra": 0 }
    }]
  }],
  "macros": [{
    "id": "uuid", "name": "Ver película", "favorite": false,
    "steps": [
      { "type": "press", "deviceId": "uuid", "buttonId": "uuid" },
      { "type": "wait", "millis": 1500 }
    ]
  }]
}
```

- `action.kind`: `protocol` (`protocol` = `IrProtocol.id`), `pronto` (`hex`), `raw` (`frequency`, `pattern` en us).
- `type`: `tv, stb, ac, audio, dvd, projector, fan, custom`. `key`: `StdKey.id` o `null` (botón personalizado).
- `origin` (opcional, `explorer` o `edited`; solo se escribe si se conoce) y `settings.explorerReactionSteps` (0..3) se añadieron
  en la iteración 5 sin cambiar `version`: los respaldos antiguos siguen cargando.
- Campos faltantes se toleran con valores por defecto; una versión mayor a la soportada se rechaza.
- Los ajustes se sanean al importar (`repeatIntervalMs` 40-500, esperas 0-60000 ms).
- Los ids de `IrProtocol`, `StdKey` y `DeviceType` son parte del formato: no renombrar.

## 6. Cómo agregar un perfil

1. Añade un `CodeProfile` en `BrandDatabase.kt` con `confidence` honesta y `notes` que digan de dónde sale.
2. Inclúyelo en `BrandDatabase.all` (el primero de cada marca es el más probable).
3. Añade un test de punto de control (valor publicado en otra notación). `BrandDatabaseTest` valida que todo
   comando se codifique, que no haya comandos duplicados y que solo los perfiles esperados sean `HIGH`.

## 6. Explorador de comandos (`core/explore`)

Herramienta para descubrir códigos desconocidos barriendo valores de un protocolo y asignándolos a teclas.

- `SweepSpec(protocol, mode, fixed, from, to, intervalMs)`: `COMMANDS` (dirección fija, barre comando) o `ADDRESSES`
  (comando fijo, barre dirección). Rango válido: 0..min(255, 2^bits-1) con los bits de `IrProtocol`; intervalo 400-3000 ms
  (defecto 1500 desde la iteración 5). Protocolos ofrecidos: NEC, NEC_EXT, NEC2, SAMSUNG32, SONY12/15/20, RC5, RC5X, RC6, JVC.
- `SweepState`: posición actual; `next/previous/jumpTo` acotan al rango (no envuelven ni lanzan); `position/total` para "N/256".
- `CommandExplorer.defaultSpec(device)`: protocolo/dirección más usados por los botones del dispositivo, si no los de su
  perfil (`ProfileSync.matchingProfile`), si no NEC dirección 0. `keysFor(type)`: teclas estándar según el tipo de equipo.
- `CommandExplorer.assign(device, AssignTarget, action)`: añade o reemplaza. Tecla estándar existente: se conserva `id`,
  etiqueta y `repeatable` y solo cambia la acción; si no existe se crea. Botón personalizado: se reemplaza el de igual
  etiqueta (sin distinguir mayúsculas), si no se crea. Nunca hay dos botones con la misma tecla. El resultado se persiste con
  el formato de respaldo existente (sin cambios de versión).

### 6.1 Latencia y afinado (iteración 5, `core/explore/CodeTuning.kt`)

- `SendHistory` (últimos 8 comandos enviados con su instante) y `ReactionCandidates.build`: candidatos "actual, -1, -2..." sin
  duplicados, nunca más de 4, con edad en ms; si no hay historial usa el comando actual. `defaultIndex(candidates, latencia)`
  preselecciona el candidato `latencia` pasos atrás (acotado a la lista). La asignación usa el candidato elegido, no el actual.
- `CodeTuner`: `adjustCommand/adjustAddress(±N)` saturan en 0..máximo de `IrProtocol.commandBits/addressBits` (no envuelven);
  `withCommand/withAddress` validan rango (null si no cabe); `replaceAction` cambia solo un botón del `Device`.
- `TuneSession`: estado original (acción + origen) del primer cambio de cada botón en una visita, para "Deshacer".
- `CodeRows` / `CodeListFormatter`: filas para la pantalla "Códigos asignados" (origen `PROFILE/EXPLORER/EDITED/UNKNOWN`, tipo
  `PROTOCOL/PRONTO/RAW`) y texto exportable neutral en idioma (una línea por botón:
  `mute "Mute": NEC addr=0xB3 (179) cmd=0x88 (136) [explorer]`).
- `ButtonOrigin` en `RemoteButton.origin`: `EXPLORER` al asignar con el explorador, `EDITED` al editar a mano o afinar.
