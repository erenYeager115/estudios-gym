# Puesta en marcha del recopilador

Se hace una sola vez. Las cuentas y las claves las creas e introduces tú: no las pegues en el chat ni en ningún fichero del proyecto.

## Antes de empezar

- El repositorio será **público**: cualquiera verá el código, la carpeta `docs/` y los datos publicados.
- Cada cambio guardado en el repositorio lleva tu **nombre y correo**. Ahora mismo es tu correo de la universidad. Si no quieres publicarlo, activa en GitHub *Settings → Emails → Keep my email addresses private* y avisa antes de subir el código, para cambiarlo en el historial.

## 1. Cuenta de GitHub

Crea una cuenta en <https://github.com> (o usa la que tengas).

## 2. Clave de Gemini (resúmenes)

1. Entra en <https://aistudio.google.com/apikey> con tu cuenta de Google.
2. Crea una clave en un proyecto **sin facturación**. No actives la facturación ni añadas tarjeta: así es imposible que te cobren.
3. Copia la clave y guárdala en un lugar privado.

En la capa gratuita, Google puede usar lo que se le envía para mejorar sus productos. Aquí solo se envían textos de estudios publicados.

## 3. Clave de OpenAlex (citas y retractaciones)

Crea una cuenta gratuita en <https://openalex.org> y copia tu clave de API desde los ajustes de la cuenta. No añadas medios de pago.

## 4. Repositorio

1. En GitHub, crea un repositorio **público** y vacío (sin README).
2. Sube el proyecto a la rama `main`. Pídele al asistente que lo haga; te pedirá permiso antes.

## 5. Secretos

En el repositorio: *Settings → Secrets and variables → Actions → New repository secret*. Crea:

| Nombre | Valor |
|---|---|
| `GEMINI_API_KEY` | tu clave de Gemini |
| `OPENALEX_API_KEY` | tu clave de OpenAlex |

Opcional, en la pestaña *Variables*: `GEMINI_MODEL` (por defecto `gemini-4-hydrogen`) y `GEMINI_MAX_CALLS` (llamadas por ejecución, por defecto 500).

## 6. Activar la web de datos

*Settings → Pages → Build and deployment → Source:* **GitHub Actions**.

## 7. Primera ejecución

1. Pestaña *Actions* → **Recopilar estudios** → *Run workflow*.
2. Si termina en verde, abre `https://TU-USUARIO.github.io/TU-REPOSITORIO/manifest.json`.
3. Las advertencias amarillas explican si faltó una clave o se agotó un cupo. Agotar el cupo gratuito es normal: continúa al día siguiente.

A partir de aquí se ejecuta solo cada día. Si una ejecución falla, GitHub te avisa por correo y los datos anteriores se mantienen.

## Si algo va mal

- **Falla "Restaurar estado":** no borres la release `state`; es la memoria del recopilador.
- **Falla por `PublishGuardError`:** la ejecución habría publicado bastantes menos estudios que la anterior y se ha detenido a propósito. Hay que revisar la causa.

## Probar en tu ordenador

Desde la carpeta `collector`:

```powershell
python -m venv .venv
```

```powershell
.\.venv\Scripts\python -m pip install -e ".[dev]"
```

```powershell
.\.venv\Scripts\python -m pytest -q
```

```powershell
.\.venv\Scripts\python -m gymsci run --state state.db --out site
```

Sin claves, recopila y publica en la carpeta `site` sin resúmenes.
