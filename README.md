# Generador Profesional de Libros (Android)

Aplicación Android nativa en Kotlin y Jetpack Compose para crear, editar y exportar libros a **PDF**, **Word (DOCX)** y **EPUB (eBook)**, preservando la lógica completa del proyecto original.

## Funcionalidades

- **Gestión de Proyectos (JSON)**: Guarda y carga proyectos completos `.json` compatibles con la estructura original (`chapters`, `images`, `fontSize`, `cover`).
- **Portada Opcional**: Selecciona una imagen de portada mediante el Photo Picker de Android sin permisos de almacenamiento.
- **Configuración de Letra y Páginas Estimadas**: Control deslizante de `8 pt` a `32 pt` con cálculo en tiempo real.
- **Buscar y Reemplazar**: Reemplazo global en todos los capítulos con opción sensible a mayúsculas.
- **Automatización de Prompts `({ ... })`**: Modo mutuamente excluyente para eliminar prompts o reemplazarlos automáticamente por `[Insertar imagen: imagen (N)]`.
- **Gestión de Capítulos e Imágenes**:
  - Añadir capítulos individualmente, después de un capítulo existente o en lote.
  - Insertar imagen en la posición exacta del cursor (`[IMAGEN: id_...]`) o cargar múltiples imágenes por capítulo (`[Insertar imagen: nombre]`).
  - Marcadores rápidos `Marcar A`, `Marcar B` y `Copiar A→B` al portapapeles.
  - Modo de edición en pantalla completa.
- **Exportación Nativa**:
  - **PDF**: Generación A4 multipágina con `PdfDocument`, soporte de portada, encabezados, listas, tablas e imágenes.
  - **Word (DOCX)**: Generación OOXML con secciones A4, estilos, imágenes embebidas y tablas.
  - **EPUB (eBook)**: Generación EPUB 3.0/NCX con CSS, tabla de contenidos (`toc.ncx`), portada e imágenes embebidas.
