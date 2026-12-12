# Bankai Box

Prototipo Android 0.1.0. Reproductor nativo sin servidor propio ni publicidad integrada.

## Funciones
- Biblioteca inicialmente vacía y sección Mis fuentes: sitios web y enlaces de video directos configurados por el usuario.
- Streaming MP4, HLS y DASH mediante Media3.
- Archivos locales mediante el selector del sistema.
- Búsqueda, favoritos y posición de reproducción local.
- Descargas MP4 de la demostración mediante Android DownloadManager.
- Importación de catálogos JSON locales, sin ejecución de código externo.

No hay proveedor predeterminado. En Mis fuentes se pueden guardar, editar, abrir y eliminar URLs HTTPS. Los sitios web se abren en el navegador externo; los enlaces directos se reproducen en Media3. El catálogo de demostración queda como ejemplo opcional. No incluye extractores de sitios web ni código de CloudStream o Stremio.

## Compilación
JDK 17, Android SDK 35, Gradle 8.9. Ejecutar `gradle :app:assembleDebug`. En GitHub Actions, descargar el artefacto Bankai-Box-0.1.0.

## Formato de catálogo
Importar un archivo JSON con un objeto que tenga `items`, lista de objetos con `title`, `url` HTTPS directa y `description` opcional. Solo incluir contenido cuyo acceso se encuentre autorizado. Ejemplo en examples/catalog.json.

## Créditos
Big Buck Bunny © 2008 Blender Foundation, https://www.bigbuckbunny.org/ — CC BY 3.0, https://creativecommons.org/licenses/by/3.0/.
Motor: AndroidX Media3.
