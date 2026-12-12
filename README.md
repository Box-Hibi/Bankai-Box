# Bankai Box 0.4.0

Reproductor Android independiente, sin anuncios propios ni servidor propio.

- Navegación inferior: Inicio, Explorar, Biblioteca y Más.
- Explorar: Fuentes y Extensiones, búsqueda y activación/desactivación de dos proveedores integrados (Internet Archive y Blender Open Movies). No son APK externos.
- Catálogo remoto de Internet Archive y cinco películas abiertas de Blender.
- Streaming nativo MP4, HLS, DASH, WebM y MOV cuando el dispositivo admite el códec.
- Caché LRU de hasta 192 MiB; inicio de reproducción tras 1,5 segundos de búfer como objetivo, 15–45 segundos de búfer durante streaming. El tiempo de carga real depende de la fuente.
- Internet Archive prioriza versiones ligeras y prueba hasta tres alternativas ante errores de reproducción.
- Catálogos JSON HTTPS, biblioteca, favoritos, posición guardada, archivos locales, descargas autorizadas y reproducción offline.
- No se incluyen extractores de páginas HTML, código de CloudStream ni extensiones Cuevana/AnimeFLV.

## Catálogo externo
El endpoint debe devolver JSON con un objeto `items` que contiene una lista de objetos con `title`, `url` (HTTPS directo) y `description` opcional. Utiliza contenido autorizado. Ejemplo en examples/catalog.json.

## Compilación
JDK 17, Android SDK 35, Gradle 8.9. `gradle :app:assembleDebug`. Descargar el artefacto Bankai-Box-0.4.0 en Actions.

## Créditos
AndroidX Media3, Internet Archive (licencias individuales), Blender Foundation: Sintel y Big Buck Bunny (CC BY 3.0), Tears of Steel (CC BY 3.0), Elephants Dream (CC BY 2.5), Spring (CC BY 4.0). Archivos de Blender y Wikimedia Commons.

## Repositorios externos de extensiones
En Explorar → Extensiones → Añadir repositorio, introduce un índice HTTPS JSON compatible. Formato: `{"schemaVersion":1,"extensions":[{"id":"mi-catalogo","name":"Mi catálogo","description":"Películas autorizadas","catalog":"https://example.org/catalog.json"}]}`. Cada catálogo devuelve el formato `items` indicado arriba. Se pueden instalar, desinstalar, buscar y actualizar descripciones de proveedores, sin ejecutar código remoto. No hay compatibilidad con extensiones binarias de otras aplicaciones ni extractores HTML.
