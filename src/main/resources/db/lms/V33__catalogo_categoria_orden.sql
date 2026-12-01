-- el orden de la categoría (categoria.orden) para listar el catálogo por colección (ADR-0047); null = sin categoría o sin
-- orden, al final. lo escribe CatalogProjection como el resto de la fila: el orden entra en el hash, así que el primer
-- refresco tras esta migración reescribe todas las filas y la columna queda rellena
ALTER TABLE lms.catalogo_publicado ADD COLUMN categoria_orden integer;
