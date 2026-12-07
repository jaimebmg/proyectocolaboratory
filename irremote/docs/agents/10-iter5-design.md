# Iteración 5 - diseño (agente diseñador)

## Qué cambió
1. `:ircore` `core/explore/CodeTuning.kt`: `SendHistory`, `ReactionCandidates`, `CodeTuner`, `TuneSession`, `CodeRows`,
   `CodeListFormatter`; `ButtonOrigin` + `RemoteButton.origin`; `AppSettings.explorerReactionSteps` (0..3, defecto 1);
   `SweepSpec.DEFAULT_INTERVAL_MS` 1000 -> 1500; `CommandExplorer.assign` marca `EXPLORER`. Respaldo: `origin` y
   `explorerReactionSteps` opcionales (version sigue en 1).
2. `:app`: `CodesViewModel` + `CodesScreen` (ruta `codes/{deviceId}`, menú ⋮ del control y botón del explorador);
   `ExplorerViewModel` con historial, candidatos, retraso de reacción, `justAssigned`; diálogo de asignación con candidatos;
   el editor marca `EDITED` si cambia el código.
3. Strings es/en (paridad, 337 claves cada una), `contentDescription` en afinado/probar/retraso, estado en ViewModel (rotación).

## Tests nuevos (`CodeTuningTest`, 18)
Candidatos (orden, límite en 0, máximo del protocolo, historial corto, sin duplicados, fallback, edad no negativa), capacidad
del historial, `defaultIndex`, saturación del afinado ±N, edición directa con rango, fusión sin tocar otras teclas, deshacer,
origen y tipo de filas, filtro, texto exportable (golden), marca de origen del explorador, intervalo por defecto, respaldo
ida y vuelta y compatibilidad con respaldos antiguos, sanitizado del retraso.

## Qué revisar (la CI es el compilador de `:app`)
- Compilación de `CodesScreen` (ClipboardManager, `LazyColumn`/`items`, semantics) y de los cambios del diálogo del explorador.
- Que `selectCandidate` no registre en el historial (confirmaciones no son del barrido) y que `assign` use el candidato elegido.
- El barrido continúa desde el último enviado + 1 tras asignar un candidato anterior; queda en pausa.
- El afinado transmite en cada pulsación (el `IrSender` serializa con su mutex).
- Diálogo de asignación en horizontal con 4 candidatos: la lista de teclas se limitó a 200 dp.
