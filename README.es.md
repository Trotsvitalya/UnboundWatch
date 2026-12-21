# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · **Español** · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md)

Una aplicación independiente para usar el **Blackview X20** con Android. Conecta el reloj por Bluetooth, consulta la batería y la actividad, explora el sueño e instala esferas. La sincronización y el historial local funcionan sin cuenta.

[**Descargar APK**](https://github.com/Trotsvitalya/UnboundWatch/releases/download/v0.3.17-dev/UnboundWatch-0.3.17-dev.apk) · [Versión 0.3.17](https://github.com/Trotsvitalya/UnboundWatch/releases/tag/v0.3.17-dev) · [Capturas de pantalla](docs/screenshots/README.md) · [Historial de cambios](CHANGELOG.md)

## Funciones

- Batería, pasos, última sincronización, reconexión automática, modo en segundo plano y widget de Android.
- Gráficas por día, semana, mes y año con escala, máximo y media. Las metas de pasos y calorías se ajustan en **Más → Meta diaria**.
- Pantalla de sueño con noches anteriores. Toca una fase para ver la hora y la duración.
- Catálogo MoYoung, archivos BIN locales y editor de esferas con foto. Puedes seleccionar un fotograma de un GIF como fondo.
- Notificaciones seleccionadas, tiempo, control multimedia, cámara, configuración de llamadas por Bluetooth en Android y paseos GPS con exportación GPX.

## Instalación

1. Descarga el APK desde **Assets**. El teléfono necesita Android 8 o posterior y Bluetooth Low Energy.
2. Conserva el emparejamiento, cierra la otra aplicación del reloj y abre **Inicio → Buscar mi reloj**. En Android 8–11, activa los servicios de ubicación para buscar.
3. Selecciona el X20 y comprueba la batería y los pasos. Usa la pestaña del reloj para activar los controles compatibles o instalar una esfera.

La lectura de batería y pasos y la instalación de una esfera del catálogo y otra personalizada con foto se probaron en un X20 con `MOY-J602-2.0.0`. La compatibilidad con otras revisiones y la configuración inicial necesitan más pruebas.

## Compilación y pruebas

Usa JDK 17, Android SDK Platform 34 y Build Tools 34.0.0. Configura `ANDROID_HOME` o `sdk.dir` en `local.properties`. El APK se genera en `app/build/outputs/apk/debug/app-debug.apk`.

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest lintDebug
```

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

[Guía de instalación](docs/installation.md) · [Datos y permisos](docs/privacy.md) · [Hoja de ruta](ROADMAP.md) · [Pruebas con el reloj](docs/device-tests.md) · [Contribuir](CONTRIBUTING.md) · [Informar de un problema](https://github.com/Trotsvitalya/UnboundWatch/issues/new/choose)
