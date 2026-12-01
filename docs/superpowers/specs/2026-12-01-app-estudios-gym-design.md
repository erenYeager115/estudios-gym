# Diseño: app Android de estudios científicos de gimnasio

Fecha: 2026-12-01. Estado: aprobado el 2026-12-01.

Las decisiones marcadas con **(propuesta)** las ha tomado el asistente y se pueden cambiar. El resto salen de lo pedido o elegido en la conversación.

## 1. Qué es y para qué

Una app solo para Android que recopila estudios científicos sobre gimnasio y nutrición, los organiza, relaciona y resume. De momento es para un único usuario; si la versión funcional convence, se estudiará ampliarla.

Ejemplo del tipo de respuesta que debe dar: "es mejor el curl femoral sentado que tumbado porque…".

## 2. Objetivos

1. Clasificar los estudios por músculo o tema de nutrición, antigüedad y fiabilidad.
2. Traer estudios nuevos sin intervención: al abrir la app aparecen las novedades.
3. Relacionar estudios y avisar cuando uno más reciente y sólido confirma, amplía o contradice a otro.
4. Ver cada estudio en la app, descargar el PDF si es gratuito y, si no, abrir su enlace.
5. Resumir cada estudio de forma fácil de entender.
6. **(propuesta)** Coste de funcionamiento: 0 €.

### Fuera de alcance

- iPhone, publicación en Google Play, cuentas de usuario, varios usuarios.
- Servidor propio.
- Temas de lesiones, recuperación y sueño (se pueden añadir después).
- **(propuesta)** Notificaciones, recomendaciones de rutinas o dietas personalizadas.
- Acceder a artículos de pago por vías no autorizadas.

### Lo que haría que fuese un fracaso

- Un resumen que afirme algo que el estudio no dice.
- Presentar la nota de fiabilidad o las relaciones como verdades en vez de orientaciones.
- Que genere un cobro inesperado: ningún servicio se configura con facturación activada.
- Que deje de actualizarse sin que el usuario se entere.

## 3. Enfoques considerados

| Enfoque | A favor | En contra |
|---|---|---|
| A. Todo en el móvil | Una sola pieza, sin nube | Lenta al abrir, relacionar es difícil, la clave de IA va en el móvil |
| **B. App + recopilador en GitHub (elegido)** | App rápida, todo llega procesado, fácil de ampliar, gratis | Dos piezas, cuenta de GitHub, datos públicos, resúmenes progresivos |
| C. Servidor propio | Potente para muchos usuarios | Mantenimiento y coste; excesivo para uno |

El usuario eligió **B**.

## 4. Arquitectura

```
Europe PMC ─┐
            ├─> Recopilador (GitHub Actions, diario) ─> Datos publicados ─> App Android
OpenAlex  ──┘            │
                       Gemini (capa gratuita)
```

- **Recopilador:** programa en Python **(propuesta)** que se ejecuta a diario en un repositorio público de GitHub.
- **Datos publicados:** ficheros estáticos (por ejemplo en GitHub Pages).
- **App:** Kotlin, base de datos local, Android 8.0 o superior **(propuesta)**. Se instala con el archivo APK.

## 5. Recopilador

### 5.1 Qué estudios entran

Cifras de referencia consultadas en Europe PMC el 2026-12-01 (búsqueda en título y resumen, desde 2015): unos 22.100 sobre entrenamiento de fuerza e hipertrofia, de los que unos 6.600 son ensayos aleatorizados o revisiones; unos 4.500 sobre suplementos y proteína junto a ejercicio; unos 200 nuevos de entrenamiento en el último mes.

Con la IA gratuita no se pueden resumir decenas de miles en poco tiempo, así que **(propuesta)**:

- **Temas:** ejercicios, técnica, volumen, frecuencia, fuerza, hipertrofia; proteína, creatina, cafeína, otros suplementos, dieta y energía en relación con el entrenamiento.
- **Carga inicial:** metaanálisis, revisiones sistemáticas y ensayos aleatorizados publicados desde 2015.
- **A diario:** todo tipo de estudio nuevo que cumpla los temas.
- **Población:** adultos sanos de cualquier edad, entrenados o no, incluidos los mayores sanos. Se excluyen estudios centrados en enfermedades, rehabilitación, menores y animales o células.
- Se excluyen los borradores sin revisar (*preprints*) y los estudios sin resumen oficial en inglés o español.
- Un mismo estudio no se repite (se identifica por DOI o PMID).
- Un primer filtro por reglas descarta lo claramente ajeno; la IA, al resumir, confirma que encaja y si no, lo retira.

### 5.2 Fuentes

- **Europe PMC:** búsqueda, datos del estudio, tipo de publicación, resumen oficial, texto completo y PDF de acceso abierto.
- **OpenAlex:** citas, referencias entre estudios, retractaciones y enlaces a PDF abiertos. Requiere clave gratuita; hay que respetar su cupo diario.

### 5.3 Categorías

- **Músculo:** pecho, espalda, hombros, bíceps, tríceps, antebrazo, abdomen, glúteos, cuádriceps, isquiotibiales, gemelos, general.
- **Nutrición (propuesta):** proteína, creatina, cafeína, otros suplementos, dieta y energía.
- Un estudio puede tener varias. Se asignan primero por palabras clave y la IA las corrige al resumir.

### 5.4 Fiabilidad (propuesta)

Nota de 0 a 100, siempre con su desglose.

| Factor | Puntos |
|---|---|
| Tipo | Metaanálisis 50, revisión sistemática 45, ensayo aleatorizado 38, otro ensayo 28, observacional 18, revisión narrativa o tipo desconocido 10, caso u opinión 5 |
| Participantes (hasta 20) | menos de 10: 2; 10–19: 6; 20–39: 11; 40–99: 16; 100 o más: 20; sin dato: 0 |
| Duración (hasta 10), ensayos y observacionales | menos de 4 semanas: 2; 4–7: 5; 8–11: 8; 12 o más: 10; sesión única o sin dato: 0 |
| Estudios incluidos (hasta 10), revisiones y metaanálisis | menos de 5: 3; 5–9: 6; 10 o más: 10; sin dato: 0 |
| Citas por año (hasta 20) | 0: 0; más de 0 y menos de 2: 5; 2 a menos de 5: 10; 5 a menos de 10: 15; 10 o más: 20 |

- Publicado hace menos de 12 meses: las citas valen 10 fijos, indicado como "demasiado reciente".
- Retractado: nota 0 y aviso destacado.
- Colores: 70 o más verde, 45–69 ámbar, menos de 45 rojo.
- Participantes, duración y número de estudios los extrae la IA. Hasta entonces la nota se marca como "provisional".

### 5.5 Resúmenes

- En español: título traducido, conclusión en una frase, por qué (resultados y mecanismo que proponga el propio estudio) y limitaciones.
- Se generan a partir del texto completo cuando es de acceso abierto; si no, del resumen oficial. La app indica cuál.
- La IA solo puede usar el texto facilitado. Si falta información, lo dice.
- **Orden (propuesta):** primero los publicados en los últimos 3 meses, después el resto por nota provisional y fecha.
- Al agotar el cupo gratuito, el proceso para y continúa al día siguiente. El modelo es configurable.
- Antes de dar por bueno el sistema se revisan a mano 20 resúmenes contra sus estudios.

### 5.6 Relaciones

- **Parecidos:** hasta 5 por estudio, según categorías compartidas, similitud del texto y citas entre ellos.
- **Evidencia:** para parejas muy parecidas y ya resumidas, la IA compara conclusiones: *confirma*, *amplía*, *contradice* o *sin relación clara*.
- Se avisa en el estudio antiguo ("hay evidencia más reciente") cuando el nuevo es posterior, tiene nota igual o mayor y lo confirma, amplía o contradice. El estudio nuevo enlaza de vuelta.
- Las comparaciones que no cumplen esa condición solo se ven en la pestaña Relacionados, sin aviso destacado.
- En Novedades, "cambios en la evidencia" son los avisos surgidos desde la última visita.
- Todo se etiqueta como "interpretación automática".

### 5.7 Mantenimiento y publicación

- Citas y retractaciones se revisan al menos una vez por semana.
- La app descarga el catálogo completo la primera vez y después solo los cambios; si va muy atrasada, vuelve a descargarlo entero.
- Los datos públicos contienen datos bibliográficos, categorías, notas, relaciones, resúmenes propios y enlaces. No se republican resúmenes oficiales ni textos completos: la app pide el resumen oficial a Europe PMC cuando hace falta.
- Las claves se guardan como secretos de GitHub, nunca en el código ni en la app.
- Si una ejecución falla, se conservan los datos anteriores.
- GitHub puede desactivar tareas programadas en repositorios públicos tras 60 días sin actividad; hay que evitarlo o comprobar que las publicaciones diarias cuentan como actividad.

## 6. App

Cuatro pestañas: **Novedades**, **Explorar**, **Guardados**, **Ajustes**.

### Novedades (inicio elegido: C)

```
Novedades
CAMBIOS EN LA EVIDENCIA
│ Un estudio nuevo contradice uno que guardaste
7 NUEVOS DESDE TU ÚLTIMA VISITA
(87) Curl femoral sentado frente a tumbado
     Isquiotibiales · hace 2 meses
```

- "Nuevos": añadidos desde la última visita y publicados en los últimos 90 días **(propuesta)**.
- Los avisos que afectan a estudios guardados van primero.
- Si no hay novedades, muestra las últimas publicaciones.

### Explorar (propuesta)

Cuadrícula de músculos y temas de nutrición; al tocar uno, lista con buscador y filtros por categoría, antigüedad (6 meses, 1, 3, 5 años, todo) y fiabilidad. Orden por fecha o por nota.

### Guardados

Estudios marcados con la estrella.

### Ajustes (propuesta)

Fecha de la última actualización, actualizar ahora, borrar PDF descargados y explicación de la nota de fiabilidad.

### Pantalla de un estudio (elegida: B, con pestañas)

Cabecera con título, categorías, antigüedad y nota. Pestañas:

- **Resumen:** aviso de evidencia más reciente si existe, conclusión, por qué, limitaciones, origen del resumen. Si aún no hay resumen: "pendiente" y el resumen oficial en inglés.
- **Fiabilidad:** desglose de la nota.
- **Relacionados:** avisos de evidencia y estudios parecidos. Muestra además el título original y autores.

Botones: **Descargar PDF** (solo si hay PDF gratuito; se guarda en Descargas) y **Abrir en la web** (siempre). Si la descarga falla o no devuelve un PDF, se ofrece el enlace.

### Comportamiento

- Al abrir, comprueba si hay datos nuevos sin bloquear la pantalla.
- Funciona sin conexión con lo ya descargado.
- Avisa si el catálogo lleva más de 7 días sin actualizarse **(propuesta)**.
- Interfaz en español.

## 7. Requisitos que debe aportar el usuario

- Cuenta de GitHub.
- Clave gratuita de Gemini (Google AI Studio), sin facturación.
- Clave gratuita de OpenAlex.
- Un móvil Android.

El usuario crea las cuentas y claves y las introduce él mismo; se le guiará paso a paso.

## 8. Riesgos

- Los límites gratuitos de Gemini u OpenAlex pueden cambiar: la carga inicial puede tardar semanas.
- La IA puede equivocarse al resumir, clasificar o comparar.
- Muchos estudios no tienen PDF gratuito.

## 9. Criterios de éxito

- Tras una ejecución del recopilador, la app muestra los estudios nuevos al abrirla.
- Se puede filtrar por músculo, tema, antigüedad y fiabilidad.
- Cada estudio tiene enlace; los de acceso abierto con PDF disponible se pueden descargar.
- Los estudios resumidos muestran el resumen en español y su origen.
- Las relaciones y avisos aparecen entre estudios del catálogo.
- No se ha pagado nada.

## 10. A criterio de quien lo construya

Librerías, formato de los ficheros publicados, dónde guarda su estado el recopilador, medida de similitud, detalles visuales no descritos, estrategia de pruebas y orden de construcción. También verificar los campos y límites actuales de cada servicio y el entorno de compilación Android del equipo.
