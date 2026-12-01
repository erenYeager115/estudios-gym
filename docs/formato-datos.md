# Formato de los datos publicados (esquema 1)

Es el contrato entre el recopilador y la app. Todo son ficheros estáticos en la misma carpeta web. Las fechas son `AAAA-MM-DD` y las horas ISO 8601 en UTC.

## `manifest.json`

```json
{
  "schema": 1,
  "version": 42,
  "generated_at": "2026-12-01T05:00:00+00:00",
  "snapshot": {"path": "snapshot-42.json.gz", "sha256": "…", "bytes": 123, "count": 9000},
  "deltas": [{"version": 42, "path": "delta-42.json.gz", "sha256": "…", "bytes": 45}]
}
```

- `generated_at`: última ejecución correcta, haya cambios o no. Sirve para avisar si el catálogo lleva más de 7 días sin actualizarse.
- `version`: sube solo cuando cambia algún estudio.
- `deltas`: como mucho los 30 últimos.

## Instantáneas y cambios

Ficheros JSON comprimidos con gzip:

```json
{"schema": 1, "version": 42, "studies": [Estudio], "removed": ["id"]}
```

- La instantánea contiene el catálogo completo (`removed` vacío).
- `delta-V` contiene los estudios cuya última modificación fue en la versión V y los identificadores retirados en ella. Puede estar vacío.

## Cómo sincroniza la app

1. Leer `manifest.json`. Si `schema` no es 1, avisar de que hay que actualizar la app.
2. Si la versión local es igual a `version`, no hay nada que descargar.
3. Si hay versión local `a` menor que `version` y están en `deltas` **todas** las versiones `a+1 … version`, aplicarlas en orden: añadir o reemplazar `studies` y borrar `removed`.
4. En cualquier otro caso (primera vez, faltan cambios o la versión local es mayor), descargar la instantánea y sustituir el catálogo.
5. Comprobar `sha256` de cada fichero. Si no coincide, volver a leer el manifiesto más tarde o descargar la instantánea. Los ficheros `delta-V` cambian de contenido entre publicaciones: no guardarlos en caché por su nombre.
6. Aplicar todo en una sola transacción; la versión local se guarda solo si termina bien.

Los estudios marcados por el usuario (guardados) se conservan en la app aunque aparezcan en `removed`.

## Estudio

| Campo | Tipo | Significado |
|---|---|---|
| `id` | texto | `doi:…` (en minúsculas), `pmid:…` o `epmc:FUENTE:ID`. No cambia nunca |
| `source`, `source_id` | texto | Identificador en Europe PMC, para pedir el resumen oficial |
| `doi`, `pmid`, `pmcid` | texto o null | |
| `title` | texto | Título original |
| `title_es` | texto o null | Título traducido; null si no hay resumen |
| `authors`, `journal` | texto | Pueden estar vacíos |
| `published` | fecha | |
| `added_version`, `added_at` | entero, hora | Cuándo entró en el catálogo |
| `categories` | lista | `pecho, espalda, hombros, biceps, triceps, antebrazo, abdomen, gluteos, cuadriceps, isquiotibiales, gemelos, general, proteina, creatina, cafeina, otros_suplementos, dieta_energia` |
| `design` | texto | `meta_analysis, systematic_review, rct, trial, observational, narrative_review, unknown, case_opinion` |
| `participants`, `duration_weeks`, `included_studies` | número o null | `duration_weeks` 0 = sesión única |
| `citations` | entero | |
| `retracted` | booleano | Mostrar aviso destacado |
| `score` | objeto | `{total, provisional, parts: [{factor, label, points, max}]}` |
| `summary` | objeto o null | `{one_line, why, limitations[], source, model, generated_at}`; `source` es `fulltext` o `abstract` |
| `links` | objeto | `{web, pdf}`; `pdf` puede ser null y puede fallar la descarga |
| `similar` | lista de `id` | Hasta 5, de más a menos parecido |
| `evidence` | lista | `{other_id, verdict, explanation, other_is_newer, highlight, created_at}` |

### Relaciones

- `verdict`: `confirma, amplia, contradice, sin_relacion`. Siempre describe lo que hace el estudio **nuevo** respecto al **antiguo**.
- `other_is_newer`: true si el otro estudio es el nuevo.
- Aviso destacado "hay evidencia más reciente": entradas con `highlight` y `other_is_newer` en true. En el estudio nuevo, la misma pareja sirve para enlazar de vuelta.
- Todo se muestra como "interpretación automática".

## Resumen oficial

No se publica. La app lo pide cuando lo necesita:

`https://www.ebi.ac.uk/europepmc/webservices/rest/search?query=EXT_ID:{source_id}%20AND%20SRC:{source}&resultType=core&format=json`

El texto está en `resultList.result[0].abstractText` y puede contener etiquetas HTML.
