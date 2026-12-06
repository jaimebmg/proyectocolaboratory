# Política de privacidad / Privacy policy

## Español

**IR Remote Universal** no recopila, transmite ni comparte ningún dato personal.

- **Internet solo bajo demanda**: la app declara `INTERNET`, pero únicamente se conecta cuando tú pulsas «Buscar actualizaciones»
  (Ajustes > Actualizaciones) y, si lo pides, «Descargar e instalar». Solo consulta la API pública de GitHub
  (`api.github.com`, repositorio `jaimebmg/proyectocolaboratory`) y descarga el APK desde GitHub por HTTPS. No envía datos
  personales, identificadores ni datos de uso; GitHub ve tu dirección IP como en cualquier descarga. No hay comprobaciones
  automáticas ni en segundo plano. El APK descargado se verifica con SHA-256 antes de ofrecerse al instalador del sistema.
- **Sin analítica, publicidad ni rastreadores**: no incluye SDK de terceros de ese tipo.
- **Permisos**: `TRANSMIT_IR` (emisor infrarrojo), `INTERNET` (solo para la función de actualizaciones, ver arriba) y
  `REQUEST_INSTALL_PACKAGES` (para entregar la actualización al instalador del sistema; Android te pide además permitir
  «instalar apps desconocidas» para esta app). No pide
  ubicación, contactos, micrófono, cámara ni almacenamiento.
- **Datos locales**: tus dispositivos, botones, actividades y ajustes se guardan únicamente en el almacenamiento
  privado de la app en tu teléfono (`irremote-data.json`). Se eliminan al desinstalar la app.
- **Copias de seguridad**: la exportación/importación usa el selector de archivos de Android (Storage Access
  Framework); tú eliges dónde guardar o desde dónde leer el archivo JSON. La copia automática de Android está desactivada
  (`allowBackup=false`).

## English

**IR Remote Universal** does not collect, transmit or share any personal data.

- **Internet only on demand**: the app declares `INTERNET` but connects only when you tap "Check for updates"
  (Settings > Updates) and, if you choose, "Download and install". It only queries GitHub's public API
  (`api.github.com`, repository `jaimebmg/proyectocolaboratory`) and downloads the APK from GitHub over HTTPS. It sends no personal
  data, identifiers or usage data; GitHub sees your IP address as with any download. There are no automatic or background
  checks. The downloaded APK is verified with SHA-256 before being handed to the system installer.
- **No analytics, ads or trackers.**
- **Permissions**: `TRANSMIT_IR` (infrared emitter), `INTERNET` (only for the update feature, see above) and
  `REQUEST_INSTALL_PACKAGES` (to hand the update to the system installer; Android also asks you to allow "install unknown
  apps" for this app). It does not request
  location, contacts, microphone, camera or storage access.
- **Local data**: your devices, buttons, activities and settings live only in the app's private storage on your phone and are
  removed when the app is uninstalled.
- **Backups**: export/import goes through Android's file picker (Storage Access Framework); you choose where the JSON file is
  written or read from. Android auto-backup is disabled (`allowBackup=false`).
