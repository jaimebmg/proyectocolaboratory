# Iteración 4 - diseño (agente diseñador)

## Qué cambió
1. **Perfil Huawei** (`BrandDatabase.huaweiStb`): 0x88 pasa de HOME a MUTE (confirmado en un EC2108V5 de ETB); HOME eliminado.
   Perfil MEDIUM; `lowKeys` = POWER, CH+, CH-, VOL+, OK, INFO, BACK. Nuevo campo `CodeProfile.preferredTestKey` (el asistente
   prueba MUTE en vez de POWER). `HuaweiStbTest` separa "confirmados en dispositivo" de "no confirmados" y mantiene el test de
   bits MSB-first con los valores del gist.
2. **Explorador de comandos** (entregable principal): `:ircore` `core/explore/CommandExplorer.kt` (+ `CommandExplorerTest`, 11 tests:
   límites, saltos, rangos inválidos, bits por protocolo, barrido de direcciones, asignación sin duplicados, reemplazo conserva
   id/etiqueta, filtro por tipo, valores por defecto, respaldo JSON ida y vuelta). `:app`: `ExplorerViewModel`, `ExplorerScreen`,
   ruta `explorer/{deviceId}/{keyId}`, entradas en el menú ⋮ del control y en el editor de botones.
3. Strings es/en (45 claves `explorer_*`, paridad), `contentDescription` del comando actual/progreso, estado en ViewModel (rotación).
4. Docs: DESIGN.md (iteración 4), CODEBASE.md (§2.3 y §6).

## Decisiones
- Tras "¡Ese reaccionó!" y guardar, el barrido avanza al siguiente comando pero queda **en pausa** (no retransmite sin acción explícita).
- El valor mostrado es el ULTIMO ENVIADO; por la latencia humana el usuario puede usar Anterior + Repetir este antes de asignar.
- Barrido de direcciones incluido (tope 255, también en NEC extendido); direcciones de 16 bits completas quedan pendientes.
- Cualquier tecla de un dispositivo ya creado se puede reemplazar desde el explorador (no depende de `ProfileSync`).

## Qué revisar (la CI es el compilador de `:app`)
- Compilación de `ExplorerScreen`/`ExplorerViewModel` (imports Compose, `viewModel<ExplorerViewModel>(factory)`).
- `init` del VM en `LaunchedEffect`; pausa en ON_PAUSE y al salir; flag KEEP_SCREEN_ON solo mientras `running`.
- Que el diálogo de asignación sobreviva a la rotación (estado `rememberSaveable`) y que el barrido no se reinicie.
- Navegación desde el editor pierde cambios sin guardar del formulario (documentado, aceptable).
