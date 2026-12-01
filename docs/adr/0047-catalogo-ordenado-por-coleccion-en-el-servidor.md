# ADR-0047: El catálogo se ordena por colección en el servidor

**Estado**: aceptada · 2026-12-01 · [#415](https://github.com/wasichai/elearning-backend/issues/415), parte de
[elearning-frontend#251](https://github.com/wasichai/elearning-frontend/issues/251)

## Contexto

- La lámina del catálogo de Colofón (`docs/design-system/colofon/Catalog.dc.html` del frontend) agrupa los cursos por
  colección: cada colección aparece una sola vez, con su encabezado y su total.
- En los seguimientos del rediseño ([#239](https://github.com/wasichai/elearning-frontend/issues/239), `docs/HISTORY.md`
  del 2026-11-09) el frontend agrupaba las filas consecutivas de una misma colección **dentro de la página**, sin tocar el
  orden del servidor. Con `sort=upcoming` las filas van por fecha, así que una colección reaparecía en la misma página y
  en las siguientes, con su encabezado repetido.
- La colección es la `categoria` del curso. Su campo `orden` (`model/model.json`) no llegaba a la proyección
  `lms.catalogo_publicado` ([ADR-0011](0011-catalogo-publico-leido-de-una-proyeccion.md)): solo `categoria_slug` y
  `categoria_nombre`. `facets.categories` iba por nombre.

## Decisión

1. **La proyección guarda el orden de la categoría** en `lms.catalogo_publicado.categoria_orden` (`V33`). Como
   `destacado_orden` ([ADR-0046](0046-curso-destacado-en-la-portada.md)), no está en la ficha y entra en el hash de la
   fila: el primer refresco tras la migración reescribe todas las filas y la columna queda rellena, sin una migración de
   datos aparte.
2. **`sort=collection`** en `GET /api/lms/public/catalog/courses` ordena por `categoria_orden NULLS LAST`,
   `categoria_nombre NULLS LAST` y `categoria_slug`, y dentro de cada colección como `upcoming`, que termina en el slug.
   Así el orden es total y la paginación determinista: una colección cortada por el tamaño de página continúa en la
   siguiente y no vuelve a aparecer. Los cursos sin categoría (y las categorías sin orden) van al final.
3. **El defecto sigue siendo `upcoming`.** La lámina pide `sort=collection` de forma explícita; quien lista sin `sort` no
   ve ningún cambio.
4. **`facets.categories` va en el mismo orden** (`orden`, sin orden al final, luego el nombre) y cada faceta gana `order`
   (`categoria.orden`, o `null`). Los encabezados de la lámina toman su total de `count`, aunque la colección esté
   repartida entre páginas.
5. **El contrato OpenAPI enumera los valores de `sort`** (`upcoming`, `title`, `duration`, `collection`), para que el
   cliente generado los conozca.

Reemplaza la decisión de agrupar las filas consecutivas dentro de la página, registrada en `docs/HISTORY.md`
(2026-11-09, «Catálogo por colección»), que no era un ADR.

## Alternativas descartadas

- **Seguir agrupando dentro de la página:** una colección puede repetirse en la misma página y entre páginas; el total
  del encabezado no coincide con lo que se ve.
- **Pedir una página por colección** (una llamada con `category=` por cada faceta): N peticiones por pantalla y una
  paginación por colección que la lámina no tiene.
- **Ordenar por la ficha (`ficha->'category'`):** el orden no está en la ficha, y meterlo cambiaría el contrato público
  de `category` en el resumen y la ficha para algo que solo sirve para ordenar.
- **Cambiar el defecto a `collection`:** cambia lo que reciben los clientes que ya listan sin `sort`.

## Consecuencias

- La lámina pinta cada colección una sola vez, en el orden que la institución da a sus categorías, y con su total.
- Cambiar el `orden` de una categoría tarda hasta un intervalo de refresco (`lms.catalog.refresh`) en verse.
- El primer refresco después de desplegar reescribe todo el catálogo una vez (cambia el hash de cada fila).
