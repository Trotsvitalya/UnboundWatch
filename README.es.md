# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · **Español** · [Deutsch](README.de.md) · [Français](README.fr.md)

Aplicación independiente para Android que funciona sin conexión con el Blackview X20. Esta versión de desarrollo busca dispositivos Bluetooth LE, muestra sus servicios y solicita el nivel de batería. También permite leer los pasos en dispositivos compatibles.

**Pendiente de pruebas con un X20 real.** Queda por comprobar la configuración inicial sin Iowolite y la compatibilidad con cada versión de firmware.

## Cómo probarla

1. Usa un teléfono con Android 8.0 o posterior y Bluetooth LE. Conserva el emparejamiento, detén Iowolite y activa la pantalla del reloj.
2. Pulsa **Buscar mi reloj**, permite el acceso a dispositivos cercanos y selecciona tu X20. En Android 8–11, concede el permiso de ubicación y activa la ubicación para buscar dispositivos.
3. Comprueba el porcentaje y la hora de lectura. **Actualizar** solicita otra lectura. Si se puede leer la característica de pasos, aparecerá **Leer pasos (experimental)** después de leer la batería.
4. El menú superior derecho permite cambiar el idioma o volver al del sistema.

La aplicación cierra la conexión BLE al pasar a segundo plano. Mantiene las lecturas en memoria, no solicita acceso a Internet ni modifica los ajustes del reloj. Todavía no sincroniza el historial, el sueño ni la frecuencia cardíaca.

## Compilación y pruebas

Usa JDK 17, Android SDK Platform 34 y Build Tools 34.0.0. Define `ANDROID_HOME` o configura `sdk.dir` en `local.properties`. El repositorio incluye Gradle Wrapper.

**Windows (PowerShell)**

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

**Linux / macOS**

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

El APK de desarrollo se genera en `app/build/outputs/apk/debug/app-debug.apk`.

[Hoja de ruta](ROADMAP.md) · [Protocolo](docs/protocol.md) · [Pruebas con el reloj](docs/device-tests.md)
