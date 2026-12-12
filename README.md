# Bankai Box

Prototipo Android 0.1.0. Reproductor nativo sin servidor propio ni publicidad integrada.

## Funciones
- Catálogo de demostración con Big Buck Bunny (Blender Foundation, CC BY 3.0).
- Streaming MP4, HLS y DASH mediante Media3.
- Archivos locales mediante el selector del sistema.
- Búsqueda, favoritos y posición de reproducción local.
- Descargas MP4 de la demostración mediante Android DownloadManager.
- Importación de catálogos JSON locales, sin ejecución de código externo.

El proveedor predeterminado es Blender Open Movies. No incluye extractores de sitios de distribución no autorizada ni compatibilidad binaria con CloudStream o Stremio.

## Compilación
JDK 17, Android SDK 35, Gradle 8.9. Ejecutar `gradle :app:assembleDebug`. En GitHub Actions, descargar el artefacto Bankai-Box-0.1.0.

## Formato de catálogo
Importar un archivo JSON con un objeto que tenga `items`, lista de objetos con `title`, `url` HTTPS directa y `description` opcional. Solo incluir contenido cuyo acceso se encuentre autorizado. Ejemplo en examples/catalog.json.

## Créditos
Big Buck Bunny © 2008 Blender Foundation, https://www.bigbuckbunny.org/ — CC BY 3.0, https://creativecommons.org/licenses/by/3.0/.
Motor: AndroidX Media3.
