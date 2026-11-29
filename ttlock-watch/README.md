# TTLock desde Galaxy Watch (Wear OS)

Reloj -> mensaje Data Layer "/unlock" -> móvil -> SDK TTLock -> Bluetooth -> cerradura.

## Pasos
1. Regístrate en open.ttlock.com (para clientId/clientSecret). El SDK ya va como dependencia Maven `com.ttlock:ttlock:3.5.7`; no hay que descargar nada.
2. Obtén `lockData` de tu cerradura con la API en la nube (`/v3/lock/list`).
3. Compila: `./gradlew :mobile:assembleDebug :wear:assembleDebug` (necesita Android Studio / Gradle wrapper).
4. Instala `mobile` en el móvil y `wear` en el reloj (depuración ADB por Wi-Fi). Ambos usan el mismo applicationId.
5. En el móvil, guarda MAC y lockData y prueba "Probar abrir"; luego usa el botón del reloj.

Nota: aún no compilado; nombres del SDK tomados del demo oficial.
