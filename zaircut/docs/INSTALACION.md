# Instalación y uso de ZairCut

## Instalar la APK en el Galaxy S24 Ultra

1. En el teléfono, abre **github.com/zairvek/zairauto/releases/tag/zaircut-pruebas** y descarga **ZairCut.apk**.
2. Ábrela. Android pedirá permitir instalar apps de esa fuente (Chrome o Mis archivos): acéptalo solo para esta instalación.
3. Abre ZairCut. No hace falta cuenta.

Tipo de APK: **compilación de pruebas** (*release* sin ofuscar, `minSdk 29`, `targetSdk 36`, solo ABI `arm64-v8a`, la del S24 Ultra; no se instala en emuladores x86_64, para eso está la APK *debug* de CI). Va firmada con una clave de pruebas generada en CI y conservada en la caché de GitHub Actions, para que las actualizaciones se instalen encima sin borrar proyectos. Si esa caché caduca (7 días sin compilaciones), la siguiente APK tendrá otra firma y habrá que desinstalar antes; guarda tus proyectos como paquete (`.zcpkg`) antes de hacerlo.

Para una firma permanente propia, crea los secretos del repositorio `ZAIRCUT_KEYSTORE_B64` (keystore en base64, alias `zaircut`) y `ZAIRCUT_KEYSTORE_PASSWORD`; el workflow los usa automáticamente.

## Compilar desde el código

Requisitos: JDK 21, Android SDK con plataforma 36 y build-tools 36, acceso a Google Maven y Maven Central.

```bash
cd zaircut
./gradlew :core:test                 # pruebas del núcleo (no necesita Android)
./gradlew :app:assembleRelease       # app/build/outputs/apk/release/app-release.apk
./gradlew :app:connectedDebugAndroidTest   # pruebas en un emulador o teléfono conectado
```

Sin acceso a Google Maven se puede compilar y probar solo el núcleo: `ZAIRCUT_CORE_ONLY=1 ./gradlew :core:test`.

## Uso básico

1. **Inicio → Nuevo proyecto**: se abre la galería del teléfono; elige uno o varios videos y fotos y toca *Añadir*. El proyecto se crea con el formato del primer video (vertical 9:16, horizontal 16:9 o cuadrado) y se abre el editor. Para elegir nombre y formato a mano, archivos de otras carpetas o un proyecto vacío, usa **Más opciones**.
2. **Editor**:
   - Arriba: cerrar (se guarda solo), nombre del proyecto, buscar herramienta y **Exportar**.
   - En el centro, la vista previa; debajo, tiempo, deshacer, reproducir y rehacer.
   - **Línea de tiempo**: desliza con un dedo para moverte (sigue deslizando con inercia al soltar), pellizca para acercar o alejar, toca un clip para seleccionarlo, arrastra sus bordes blancos para recortarlo y mantén pulsado para moverlo. El botón **+** al final de la pista principal añade más videos.
   - **Barra inferior por categorías**: Editar, Añadir, Audio, Texto, Stickers, Capas, Efectos, Filtros, Formato, IA y Más. Las categorías con varias herramientas abren una segunda fila; la flecha vuelve.
   - **Con un clip seleccionado**: Dividir, Velocidad, Cortar, Audio, Color, Imagen, Animar, IA y Borrar. *Listo* quita la selección.
   - Los paneles se abren abajo con el botón **Listo**; la vista previa sigue visible.
3. **Guardar**: automático; el texto bajo el nombre dice «Guardado» o «Guardando…».
4. **Exportar**: resolución hasta 4K, 24–60 FPS, H.264 o H.265, bitrate automático o propio con estimación de tamaño, galería o carpeta, solo audio, GIF o fotograma. El botón **Exportar** está siempre abajo. La exportación sigue en segundo plano con una notificación y al terminar comprueba duración, tamaño y orientación.

## Si algo falla

**Ajustes → Informe de errores** comparte un registro con los fallos de importación, vista previa, exportación, cámara y cierres inesperados (modelo del teléfono y versión de Android, sin claves ni contenido de los proyectos). Envíalo para poder ver la causa exacta en tu teléfono.

## Recuperación y archivos movidos

- Si la app se cierra sin guardar, el proyecto aparece como **Recuperable** y al abrirlo se ofrece el autoguardado.
- Si un video original se movió o borró, el editor lo avisa y permite **buscarlo automáticamente** (por nombre, tamaño y duración) o elegirlo a mano. El proyecto no se pierde.
- Activa **Ajustes → Copiar los archivos importados al proyecto** si quieres que el proyecto no dependa de los originales.

## Copias de seguridad

- Menú de cada proyecto → **Guardar paquete con medios** (`.zcpkg`): un ZIP con el proyecto, sus medios y datos derivados. Se puede guardar en Google Drive u otra app y abrir con **Inicio → Abrir paquete**.
- **Ajustes → Cuenta y nube**: subir y restaurar paquetes en un servidor WebDAV propio (Nextcloud, ownCloud, NAS).
