# Bankai Box 0.2.0

Reproductor Android independiente, sin publicidad propia ni servidor propio.

- Catálogo remoto de películas de Internet Archive mediante su API de búsqueda y metadatos.
- Búsqueda de títulos y resolución de MP4 a partir de archivos de obras con licencia abierta declarada.
- Streaming nativo con Media3 (MP4, HLS, DASH); no se abren páginas web.
- Fuentes personales: enlaces directos de video y catálogos JSON HTTPS.
- Biblioteca local, favoritos, posición guardada y archivos locales.
- Descargas de películas abiertas y reproducción offline mediante Android DownloadManager.
- Las páginas HTML no son proveedores compatibles; no se incluyen extractores de Cuevana ni código de CloudStream.

## Catálogo externo
El endpoint debe devolver JSON con un objeto `items` que contiene una lista de objetos con `title`, `url` (HTTPS directo) y `description` opcional. Utiliza contenido autorizado. Ejemplo en examples/catalog.json.

## Compilación
JDK 17, Android SDK 35, Gradle 8.9. `gradle :app:assembleDebug`. Descargar el artefacto Bankai-Box-0.2.0 en Actions.

## Créditos
AndroidX Media3, Internet Archive (metadatos y archivos; licencias individuales). Ejemplo opcional Big Buck Bunny © 2008 Blender Foundation, CC BY 3.0.
