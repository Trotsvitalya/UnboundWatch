# UnboundWatch

[English](README.md) · [Українська](README.uk.md) · **Español** · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md)

**Aviso para 0.3.1** — Un X20 se reinició tras recibir datos del tiempo y notificaciones. Si te ha ocurrido, deja ambas funciones desactivadas. Cada conexión empieza en modo de solo lectura. El reenvío requiere una conexión compatible y que el reloj indique el tamaño máximo de los mensajes.

En **0.3.2**, desde **Reloj** puedes guardar el permiso de control y mantener la conexión en segundo plano. Abre **Reloj → Cámara**, deja la vista previa abierta y pulsa el disparador del X20. Activa la reanudación del reenvío en **Avisos**.

En **0.3.3**, **Reloj → Tiempo** permite actualizar cada 30, 60 o 180 minutos. **Avisos** ofrece reglas por aplicación y horas de silencio. **Inicio** muestra el estado de conexión. La cámara cuenta con temporizadores de 3 y 10 segundos. En **Salud** se guardan las rutas en el teléfono y se pueden exportar como GPX.

En **0.3.4**, **Reloj → Esferas** permite leer las ranuras instaladas y comprobar qué esfera quedó activa. También puedes abrir imágenes locales e inspeccionar encabezados BIN. Consulta las [notas sobre las esferas del X20](docs/watch-faces.md).

En **0.3.5** se pueden instalar archivos BIN locales en una variante X20 compatible con plataforma JieLi. Con el reloj conectado, abre **Reloj → Esferas → Archivos locales de esferas**. La aplicación comprueba la variante, la plantilla y el tamaño de bloque antes de transferir. Consulta las [notas de compatibilidad](docs/watch-faces.md).

La versión **0.3.6** recupera las categorías y vistas previas del catálogo actual de MoYoung para el X20.

En **0.3.7** puedes seleccionar una esfera de MoYoung, descargar el BIN en la aplicación e instalarlo tras comprobar la compatibilidad del reloj.

La versión **0.3.8** admite el X20 que devuelve el tamaño de bloque en la primera consulta de compatibilidad. La aplicación comprueba la plantilla del reloj antes de enviar el BIN.

La versión **0.3.9** lee las plantillas JieLi y el tamaño máximo del paquete cuando la consulta antigua devuelve una respuesta vacía.

La versión **0.3.10** usa la pausa de 20 ms de Iowofit entre fragmentos e indica el motivo de una interrupción de la transferencia.

La versión **0.3.11** añade una cronología de las fases en **Salud → Sueño**. Toca una fase para ver su horario y duración o revisa las noches sincronizadas. También corrige el orden de los bytes de la suma de comprobación que envía el X20 con revisión `JLQFNIPC1.0` al instalar una esfera.

La versión **0.3.12** solicita al reloj hasta seis noches anteriores y muestra los detalles de cada fase del sueño y registro de salud. En **Salud**, lee el intervalo del reloj para configurar las mediciones programadas de pulso o SpO₂ si el dispositivo las admite. Sincroniza las mediciones guardadas para verlas en los gráficos.

La versión **0.3.13** muestra las mediciones y los intervalos de sueño en la marca seleccionada del gráfico. En la revisión JieLi del X20 registrada, la instalación desde el catálogo envía el ID de la esfera tras comprobar el CRC, activa su ranura y lee ambos valores.

La versión **0.3.14** añade en **Reloj → Esferas** un editor con vista previa circular, color y posición de la hora y dos campos opcionales. La aplicación comprueba el formato indicado por el X20 antes de transferir la foto. **Reloj → Llamadas por Bluetooth** abre los ajustes de emparejamiento de Android.

**0.3.17** añade una escala, el máximo y la media a las gráficas de Salud. Las metas diarias de pasos y calorías fijan el límite superior de sus gráficas.

**0.3.16** incorpora un inicio en color grafito con el estado de conexión, la batería y una gráfica de pasos diarios. La pantalla de sueño permite elegir una noche y tocar sus fases. El estudio de esferas agrupa el fondo, la composición y el texto en pestañas y mantiene visible el botón de instalación en el X20.

La versión **0.3.15** añade fondos predefinidos, encuadre con desplazamiento y zoom, giro de 90°, oscurecimiento, borde de color y colores personalizados. Selecciona un fotograma de la vista previa de un GIF para usarlo como fondo en el X20.

UnboundWatch 0.3 es una aplicación independiente para el Blackview X20. La sincronización Bluetooth, los gráficos y el historial funcionan sin cuenta ni conexión. El tiempo, el catálogo de esferas, las consultas de actualizaciones y Home Assistant requieren red.

**Prueba física** — La versión anterior mostró batería y pasos en un X20 con `MOY-J602-2.0.0`. Falta comprobar los comandos nuevos, las unidades y la configuración inicial.

## Cómo probarla

1. En Android 8 o posterior, conserva el emparejamiento, detén Iowolite y activa el reloj. Pulsa **Buscar mi reloj**, permite el acceso a Bluetooth y elige tu X20. En Android 8–11 activa la ubicación.
2. **Sincronizar** lee los pasos y la batería. **Salud** muestra la última lectura de cada intervalo. Distancia, calorías y sueño son experimentales.
3. Para comprobar las lecturas, deja desactivados los comandos experimentales. Consulta los datos del dispositivo en **Reloj**.
4. **Avisos** solo reenvía las aplicaciones seleccionadas tras conceder acceso. **Más** incluye idioma, temas, sincronización opcional cada cinco minutos, copias y diagnóstico.

## Datos

Los registros se almacenan en SQLite en el teléfono. JSON permite restaurarlos y CSV facilita el análisis. Las exportaciones contienen datos personales. Las peticiones de red se inician a petición del usuario. La consulta de firmware envía la dirección Bluetooth y la versión a MoYoung. La aplicación no instala firmware.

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

[Hoja de ruta](ROADMAP.md) · [Protocolo](docs/protocol.md) · [Pruebas con el reloj](docs/device-tests.md) · [0.3](docs/0.3.md)
