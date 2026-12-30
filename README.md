# 📚 Biblioteca

**Biblioteca** es una aplicación Android para llevar el registro personal de tus libros, controlar tu avance de lectura por capítulos o páginas y leer archivos **EPUB** integrados dentro de la misma app.

Funciona **100 % local y sin conexión** (sin cuentas, sin inicio de sesión y sin sincronización en la nube). Solo se conecta a internet cuando buscas libros, portadas o índices de capítulos en **Open Library**.

---

## ✨ Características principales

### 🏠 Inicio
- Resumen visual con contadores por estado de lectura: **`pendiente`**, **`leyendo`**, **`leido`** y **`pausado`**.
- Sección **«Estás leyendo»**: muestra tus lecturas activas con portada, título, autor, barra de porcentaje y el título del siguiente capítulo sin leer.
- Sección **«Últimos terminados»**: libros completados ordenados por fecha de lectura descendente.
- Acceso rápido a la ficha de cualquier libro, a la creación de nuevos libros y a **Ajustes**.

### 📖 Lectura
- Muestra por defecto únicamente los libros en estado **`leyendo`**.
- Filtro rápido para alternar entre lecturas activas y todas las lecturas (`pendiente`, `leyendo`, `leido`, `pausado`).
- Desde cada tarjeta puedes cambiar el estado, abrir la ficha del libro o continuar leyendo directamente en el **lector EPUB**.

### 🗂️ Colección
- Organización jerárquica plegable: **Editorial → Serie → Libros**.
- Los libros dentro de una serie se ordenan por orden de serie ascendente (y los que no tienen orden van al final ordenados por título). Los libros sin serie se agrupan bajo **«Sin serie»**.
- Los libros leídos se ocultan por defecto, con filtro exacto de tres opciones:
  - **Ocultar leídos**
  - **Ver los leídos**
  - **Ver todos**
- Buscador en tiempo real por título, autor, serie y editorial.

### 🏢 Editoriales
- Listado de editoriales con el número de libros asociados a cada una.
- Registro automático al guardar un libro con una editorial nueva.
- **Renombrar editorial** actualiza automáticamente todos los libros que la usaban.
- **Eliminar editorial** conserva intactos los libros (mantienen el nombre como texto libre).

### 📝 Ficha del libro y búsqueda en Open Library
- Formulario completo: título, autor, editorial, serie, orden en serie, formato (`Digital`, `Tapa blanda`, `Tapa dura`, `Físico`, `Audiolibro`, `Otro`), tenencia (`tengo`, `quiero`, `prestado`), estado de lectura, páginas totales, página actual, calificación con estrellas de `0` a `5` en pasos de `0.5`, notas, fecha de lectura (`YYYY-MM-DD`), URL de portada con vista previa y búsqueda automática, ISBN y año.
- **Búsqueda en Open Library**: busca por título (y opcionalmente autor), visualiza candidatos con portada y metadatos, y autorrellena el formulario sin guardar hasta que confirmes.
- Validaciones integradas (título obligatorio, página actual menor o igual al total de páginas y formato de fecha) y eliminación con confirmación y borrado en cascada de capítulos.

### 📑 Guía de lectura por capítulos
- Lista ordenada de capítulos por libro con acciones para agregar, renombrar, eliminar (renumerando los restantes) y marcar o desmarcar como terminados.
- **Pegar capítulos**: reemplaza la lista desde texto (una línea por capítulo) conservando el estado terminado en títulos con coincidencia exacta.
- **Búsqueda automática de capítulos**: consulta el índice de Open Library por ISBN/ediciones y recurre a búsqueda web si no está disponible.
- **Cálculo único de progreso (`BookProgressUseCase`)**:
  - Con capítulos: `capítulos terminados / total de capítulos × 100`.
  - Sin capítulos: `página actual / páginas totales × 100`.
  - Al terminar el último capítulo, el libro pasa automáticamente a **`leido`** con la fecha de hoy (si no tenía una).
  - Al desmarcar un capítulo de un libro leído, vuelve automáticamente a **`leyendo`**.

### 📲 Lector EPUB integrado (100 % offline)
- Importación mediante **Storage Access Framework** (`application/epub+zip`) y copia local privada en `files/epubs/<bookId>.epub` sin depender de la URI original.
- Análisis con **`epublib-core`** (spine, manifiesto, recursos internos, tabla de contenido NCX y navegación EPUB 3).
- Renderizado XHTML en `WebView` con CSS legible, resolución offline de imágenes/recursos internos e interceptación de enlaces internos.
- **Personalización** (guardable por libro o de forma global): tamaño de fuente, altura de línea, márgenes, temas **Claro**, **Sepia** y **Oscuro**, modo **desplazamiento continuo** o **por páginas**, y opción para mantener la pantalla encendida.
- Guarda y restaura la última posición exacta (capítulo, desplazamiento/página y ancla).
- **Sincronización bidireccional con los capítulos del libro**:
  - Al vincular un EPUB a un libro sin capítulos, genera la guía de lectura desde el índice del EPUB.
  - Al vincular o reemplazar un EPUB en un libro con capítulos existentes, los enlaza por título normalizado, coincidencia por contenido o posición.
  - Tocar un capítulo en la ficha abre el lector exactamente en ese capítulo y ancla.
  - Llegar al final de un capítulo en el lector lo marca automáticamente como terminado y actualiza el progreso en toda la app.
  - Quitar el EPUB conserva tus capítulos y tu progreso.

### 🌐 Idioma y diseño
- Interfaz bilingüe en **Español** e **Inglés**, intercambiable al instante desde **Ajustes**, con fechas en formato local.
- **Material 3** con soporte de **Dynamic Color**, modo claro y oscuro, tipografía editorial (`Lora` + `Plus Jakarta Sans`) y confirmaciones mediante diálogos y `Snackbar`.

---

## 🛠️ Stack tecnológico y arquitectura

- **Lenguaje**: Kotlin 2.x + Coroutines & Flow
- **UI**: Jetpack Compose, Material 3, Navigation Compose, Coil
- **Arquitectura**: MVVM + Clean Architecture (`ui` / `domain` / `data`)
- **Persistencia local**: Room (SQLite con migraciones y borrado en cascada) + DataStore Preferences
- **Red**: Retrofit 2, OkHttp, Moshi (API de Open Library) + Jsoup
- **EPUB**: `epublib-core` + `WebView` offline
- **Pruebas**: JUnit 4, Kotlin Coroutines Test, Robolectric + Compose UI Test
- **Requisitos**: Android 8.0+ (`minSdk 26`)

---

## 🧪 Pruebas unitarias

El proyecto incluye pruebas unitarias y con Robolectric para:
- Cálculo de progreso con y sin capítulos y transiciones automáticas de estado.
- Enlace bidireccional de capítulos con EPUB (por título normalizado y por posición), pegado y renumeración.
- Análisis de tabla de contenido (orden, `href`, ancla y `spineIndex`) sobre un EPUB de prueba.
- Migración de Room (`v1 → v2`), borrado en cascada de capítulos y reglas de editoriales.
- Mapeo de respuestas de Open Library.
- Flujo de interfaz de búsqueda y alta de libros.

Para ejecutarlas localmente:

```bash
./gradlew :app:testDebugUnitTest
