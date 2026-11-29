# Unidad de demostración con Anthropic (2026-11-29)

Primera ejecución de la unidad de demostración con un proveedor real y con el trabajador de render de verdad. Los JSON
están tal cual en [`2026-11-29-anthropic/`](2026-11-29-anthropic/). **Resultado: la unidad se generó, se revisó, se
publicó y la lee el estudiante; la opinión de consistencia falló las dos veces (`INVALID_OUTPUT`) y el render del vídeo
falló (`FALLIDO`) en la comprobación con `ffprobe`, así que el vídeo no llegó a revisión ni a publicación.**

- Commit de la aplicación: rama `test/demo-unit-video` (PR #409) en `0beb655`, sin cambios en `src/main` respecto de
  `main`. Commit de `fuente/`: `9a2ec14acab58aba35000842c6e2087a3d0399cb` (`origin/main`), con su `sha256` en
  `runs/c7ed20c2-….json` (`sources`).
- Proveedor y modelos por paso (de `GET /api/lms/ai/runs`): análisis `claude-haiku-5-5`, diseño `claude-sonnet-5-5`,
  borrador `claude-sonnet-5-5`, opinión `claude-haiku-5-5`, guion `claude-sonnet-5-5`. El arranque registró
  `AI: provider anthropic`, no el doble determinista.
- Versiones de instrucciones y plantilla: `source-analysis@1`, `course-design@1`, `lesson-draft@2` (plantilla
  `lesson-draft@1`), `consistency-review@1`, `video-script@1`; el validador, `draft-validator/1`.
- Trabajador de render: `render-worker` 0.1.0 con Remotion 4.0.540 (de `render-worker/package.json`; no hay
  `artefacto_generado` porque el render falló). Ejecutado de forma nativa en macOS (arm64), en `127.0.0.1:8095`, con el
  Chrome del sistema (`RENDER_WORKER_BROWSER`) y el `ffprobe` que trae Remotion (`@remotion/compositor-darwin-arm64`), sin
  Docker. Licencia de Remotion: la decide [ADR-0039](../../../../adr/0039-remotion-como-motor-de-render-con-licencia-por-despliegue.md);
  el mantenedor autorizó esta ejecución.
- Tarifas usadas (por millón de tokens, USD, desde 2026-11-29): `claude-haiku-5-5` 0,10 de entrada y 0,50 de salida;
  `claude-sonnet-5-5` 2,00 y 10,00. Presupuesto del curso: 5 USD.
- Base de datos: el PostgreSQL de staging (autorizado por el mantenedor), sin vaciarla. El coste se aísla por curso:
  `DEMO-F5-20261129` / `demo-f5-20261129` (`ecd06f21-f642-45a3-b610-e23c9bb2e4a7`), edición `DEMO-F5-20261129-A`. El
  modelo y los usuarios demo ya existían; no se ejecutó `model/apply.py --demo`. Las contraseñas de `creador`, `revisor` y
  `estudiante` se restablecieron antes, con autorización del mantenedor, por la API de usuarios de Wasichai.
- Quién ejecutó y quién hizo de revisor: agente Claude Code en la sesión del mantenedor; los roles de autora, revisor y
  publicador los hacen los usuarios demo `creador`, `revisor` y `admin`.

| Paso                | Estado                      | Tokens entrada/salida | Coste (USD) | Duración | Descartes y avisos (`validations`)                                                                                   |
| ------------------- | --------------------------- | --------------------- | ----------- | -------- | -------------------------------------------------------------------------------------------------------------------- |
| Análisis            | `DONE` / `SUCCEEDED`        | 1667 / 1262           | 0,000798    | 5,2 s    | 2 conceptos, 2 procedimientos, sin descartes                                                                         |
| Diseño              | `DONE` / `SUCCEEDED`        | 2640 / 2617           | 0,031450    | 15,9 s   | 3 unidades, 4 resultados, 3 evaluaciones; sin problemas, descartes ni resultados sin evaluar                         |
| Borrador            | `DONE` / `SUCCEEDED`        | 4890 / 5126           | 0,061040    | 51,5 s   | 3 unidades, 5 lecciones, 3 evaluaciones, 11 preguntas; sin problemas ni descartes; `linksToReview` vacío             |
| Validación 1        | `DONE` / `SUCCEEDED`        | —                     | —           | 0,5 s    | bloqueantes: 0; 1 aviso `UNASSESSED_OBJECTIVES` (unidad «El tablón de anuncios y su ciclo de vida»)                  |
| Opinión 1           | `FAILED` / `INVALID_OUTPUT` | 11746 / 4000          | 0,003175    | 17,5 s   | veredicto: ninguno; «The AI output is not valid: the model output does not match the expected type»                  |
| Validación 2        | `DONE` / `SUCCEEDED`        | —                     | —           | 0,6 s    | bloqueantes: 0; el mismo aviso `UNASSESSED_OBJECTIVES`                                                               |
| Opinión 2           | `FAILED` / `INVALID_OUTPUT` | 11848 / 4000          | 0,003185    | 17,5 s   | veredicto: ninguno; el mismo error                                                                                   |
| Revisión y publica  | `PUBLICADA`                 | —                     | —           | —        | intervenciones en la ejecución: `EDITED` (autora, instrucciones de una evaluación) y `ACCEPTED` (revisor, APROBADA)  |
| Guion del vídeo     | `DONE` / `SUCCEEDED`        | 2290 / 1661           | 0,021190    | 9,5 s    | violaciones: ninguna; 4 secciones, 60 s para un objetivo de 60 s                                                     |
| Render y validación | `FALLIDO` (1 intento de 3)  | —                     | —           | 3 min    | error: el trabajador respondió 422, `ffprobe failed: dyld … Library not loaded: libavdevice.dylib` (ver incidencias) |
| Vídeo: revisión     | no ejecutado                | —                     | —           | —        | previsualizado por: nadie; sin versión con vídeo no hay nada que revisar ni publicar                                 |

- Coste total del curso (suma de `cost` de `ejecuciones.json`): **0,120838 USD** (el 2,4 % del presupuesto de 5 USD).
- Correcciones humanas antes de revisión: la autora (`creador`) retocó las instrucciones de la evaluación «Cuestionario sobre
  el tablón y el ciclo de vida del anuncio» para nombrar lo que pregunta (qué es el tablón, quién lo ve y por qué estados
  pasa un anuncio desde que se publica hasta que se retira), por `PATCH /api/objects/evaluacion/records/{id}`. Queda como
  intervención `EDITED` en la ejecución del borrador. No quitó el aviso: el validador lo da porque esa evaluación está en
  una lección de la unidad 3 y el objetivo es de la unidad 1, y unas instrucciones no cambian dónde está la evaluación.
- Enlaces marcados para revisión (`linksToReview`): ninguno.
- El aula del estudiante muestra las unidades y lecciones publicadas: **sí** (`aula-estudiante.json`). Las tres unidades,
  con 2, 2 y 4 entradas; las evaluaciones aparecen como entradas de su lección.
- El vídeo: no hay vídeo que comparar. El guion (`guion.json`, `transcripcion-guion.txt`) declara 60 s en 4 secciones y
  trae su VTT. `ffprobe.json` no existe porque no hubo MP4 que descargar.
- Lectura humana (rúbrica: fidelidad a la fuente, objetivos medibles, evaluación alineada, claridad): **pendiente de una
  persona**. Lo que sí se ve sin juzgar: los cuatro resultados del borrador (O1–O4) siguen los dos procedimientos y las dos
  frases descriptivas de la fuente, y el validador avisa de que la unidad 1 no tiene evaluación propia.
- Orden de la revisión: `POST …/versions/{id}/submit` respondió `409` cuando se llamó antes de enviar y aprobar las
  versiones de recurso de las lecciones (el orden del paso 5 de la guía). No se guardó el cuerpo de ese `409`. Con las
  cinco versiones de recurso publicadas, el mismo `submit` respondió `EN_REVISION`. La decisión de la autora dio `403`
  («Missing permission APROBAR»); la del revisor, `APROBADA`, y la publicación por `admin`, `PUBLICADA`.

## Incidencias

1. **Opinión de consistencia: `INVALID_OUTPUT` las dos veces.** En cada opinión Embabel hizo dos intentos, y el registro
   del backend dice `Could not parse the given text to the desired target type: "" into class elearning.ai.ConsistencyReview`
   y «Maximum attempts of 2 have been reached». Cada ejecución registra 4000 tokens de salida, es decir, dos veces el
   `max_tokens` del paso (`lms.ai.max-tokens.consistency`, 2000, en `modelSettings`). Que la respuesta se cortara en el
   límite y llegara vacía al convertidor encaja con estos datos, pero no se ha verificado. La opinión no es bloqueante y la
   revisión siguió. No se repitió.
2. **Render `FALLIDO` en `ffprobe`.** Remotion renderizó durante unos 3 minutos y el trabajador rechazó el resultado
   (422) al comprobarlo. `render-worker/src/ffprobe.mjs` lanza el `ffprobe` de Remotion con un entorno mínimo que solo
   pone `LD_LIBRARY_PATH`, y el `dyld` de macOS no lo lee. Comprobado aparte: ese binario falla igual con
   `LD_LIBRARY_PATH` y arranca con `DYLD_LIBRARY_PATH` o desde su carpeta. En Linux (la imagen del `Dockerfile`, el
   despliegue documentado) `LD_LIBRARY_PATH` es lo correcto. El fallo es del arranque nativo en macOS y la variable
   `FFPROBE` del trabajador lo evitaría. El render no se repitió: el trabajo queda `FALLIDO`, sin versión nueva ni
   artefactos, y los pasos de previsualización, aprobación y publicación del vídeo no se ejecutaron.
3. La base de staging no tiene el objeto `curso_destacado` (de #407, en `main`): el registro muestra
   `catalog projection refresh failed … Object 'curso_destacado' does not exist`. No afectó a la demo.
4. Errores del proveedor o reintentos de la cola: ninguno. Cada paso terminó en su primer intento.

## Archivos

| Archivo                                  | Qué es                                                                                                |
| ---------------------------------------- | ----------------------------------------------------------------------------------------------------- |
| `ejecuciones.json`                       | `GET /api/lms/ai/runs?courseId=…`: las 8 ejecuciones del curso                                        |
| `runs/<id>.json`                         | `GET /api/lms/ai/runs/{id}` de cada una                                                               |
| `trabajo-*.json`                         | el estado final de cada trabajo de la cola (análisis, diseño, borrador, guion y las dos validaciones) |
| `validacion-1.json`, `validacion-2.json` | `GET /api/lms/ai/validations?versionId=…` después de cada validación                                  |
| `aula-estudiante.json`                   | `GET /api/lms/classroom/enrollments/{id}` del estudiante                                              |
| `guion.json`, `transcripcion-guion.txt`  | el `guion_video` de la versión 1 del recurso `VIDEO` y su transcripción                               |
| `render-job.json`                        | `GET /api/lms/studio/video-renders/{id}`: el render `FALLIDO` con su `error`                          |
