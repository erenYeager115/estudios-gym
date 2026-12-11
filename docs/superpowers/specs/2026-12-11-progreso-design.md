# Progreso: gráficas, rangos y mapa corporal (entrega 2)

Fecha: 2026-12-11. Continúa la entrega 1 (`2026-12-11-entreno-design.md`), cuyas restricciones siguen valiendo.

El usuario delegó las decisiones de esta entrega («decide tú»). Lo marcado como **(propuesta)** lo he elegido yo y se puede cambiar; lo demás viene de lo que pidió.

## 1. Qué es y para qué

Pedido del usuario: guardar lo que levanta, ver **gráficas**, tener un **rango como en el LoL** según lo raro que es en el mundo lo que levanta, y un **mapa del cuerpo por músculos con código de colores**, como en las apps que ya lo tienen.

Para qué (mi lectura): ver de un vistazo si mejora, en qué va fuerte y en qué flojo, y tener una meta concreta que dé ganas de volver.

## 2. Objetivos y límites

**Objetivos**
- Rango general y por ejercicio, con lo que falta para subir expresado en kilos.
- Cuerpo coloreado, de frente y de espaldas, por fuerza y por trabajo de la semana.
- Gráficas de la evolución.

**No entra:** comparar con amigos o tablas mundiales (no hay cuentas ni servidor), cuerpo 3D (entrega 3), logros, notificaciones, cambios estéticos del resto de la app (se recogen aparte).

**Fracasaría si:** el rango se presentara como un dato exacto; animara a probar máximos peligrosos; la app necesitara conexión o enviara datos; o actualizar hiciera perder datos.

## 3. Enfoques considerados (para los rangos)

| Enfoque | A favor | En contra |
|---|---|---|
| **A. Tabla propia calculada con datos de competición de OpenPowerlifting y ajustada a gente que entrena** (elegido) | Datos reales, dominio público, reproducible, sin coste | El ajuste de competidores a gente de gimnasio es un modelo nuestro, no una medida |
| B. Percentiles directos de competidores | Sin suposiciones | Una persona normal saldría siempre abajo: desmotiva y engaña igual |
| C. Tabla escrita a mano | Muy simple | Números sin origen que defender |

No se usan las tablas de otras apps o webs: tienen dueño.

## 4. Datos de referencia

- Fuente: **OpenPowerlifting**, subconjunto `openipf` (federaciones IPF), `openipf-latest.zip` (unos 66 MB), de dominio público. Se cita en la app como atribución.
- Solo marcas **sin equipamiento (Raw)** y **con control antidopaje (Tested)**, una por persona (la mejor) **(propuesta)**.
- Un script del repositorio (`tools/rangos/`) genera una tabla pequeña por **sexo, tramo de edad y tramo de peso corporal** para sentadilla, press banca y peso muerto. Esa tabla va dentro de la app; el fichero descargado no se guarda en el repositorio.
- Tramos de edad **(propuesta)**: hasta 23, 24–39, 40–49, 50 o más. Con pocos datos en un tramo, se usa el vecino.

**Ajuste a gente que entrena (propuesta, y es una suposición):** se supone que la fuerza de la gente que entrena sigue una distribución log-normal en la que la **mediana de los competidores es el percentil 95** y el **percentil 95 de los competidores es el 99,7**. Control de cordura que la tabla generada debe cumplir: para un hombre de 24–39 años y 80 kg, la **mediana** en press banca debe quedar entre 65 y 90 kg. Si no, se revisa el ajuste con el usuario.

**Rebaja de sentadilla y peso muerto (decidida por el usuario tras la revisión final):** sus medianas se multiplican por 0,84 y 0,85, porque quien entrena los trabaja menos que un competidor. Para el mismo hombre de 80 kg, la mediana queda entre 100 y 115 kg en sentadilla y entre 125 y 140 kg en peso muerto.

## 5. Rangos

### Escalones **(propuesta)**

Percentil estimado entre personas que entrenan fuerza:

| Rango | Percentil |
|---|---|
| Hierro | 0–20 |
| Bronce | 20–40 |
| Plata | 40–60 |
| Oro | 60–75 |
| Platino | 75–85 |
| Esmeralda | 85–92 |
| Diamante | 92–97 |
| Maestro | 97–99 |
| Gran Maestro | 99–99,7 |
| Élite | 99,7 o más |

De Hierro a Diamante hay divisiones **IV, III, II, I** de igual anchura. Los emblemas son dibujos propios (no se copian los del LoL) y se llama «Élite» al último.

### Qué ejercicios puntúan

Solo los de barra, mancuernas o peso corporal, donde un kilo vale lo mismo en cualquier gimnasio. **Máquinas y poleas no puntúan.**

- Directos (hay datos): sentadilla con barra, press banca con barra, peso muerto.
- Derivados (equivalencia estimada con uno directo, **propuesta**; la app los marca como «aproximado»):

| Ejercicio | Equivale a |
|---|---|
| Sentadilla frontal | 0,80 × sentadilla |
| Peso muerto sumo | 1,00 × peso muerto |
| Peso muerto rumano (barra) | 0,80 × peso muerto |
| Hip thrust con barra | 1,15 × peso muerto |
| Press inclinado con barra | 0,82 × press banca |
| Press cerrado | 0,90 × press banca |
| Press banca con mancuernas (por mano) | 0,38 × press banca |
| Press inclinado con mancuernas (por mano) | 0,33 × press banca |
| Press militar con barra | 0,64 × press banca |
| Press de hombro con mancuernas (por mano) | 0,28 × press banca |
| Remo con barra | 0,85 × press banca |
| Curl con barra | 0,45 × press banca |
| Dominadas (prona o supina) | 1,20 × press banca en hombres, 1,45 en mujeres |
| Fondos (de pecho o de tríceps) | 1,30 × press banca en hombres, 1,55 en mujeres |

En dominadas y fondos lo que se compara es **peso del cuerpo más lastre**, y por encima de 12 repeticiones cuenta como 12. Las asistidas y las negativas no puntúan.

### Cómo se calcula

- Marca de un ejercicio: el **mejor 1RM estimado** (fórmula de Epley, series de 12 repeticiones o menos, sin calentamientos) de los **últimos 6 meses** **(propuesta)**, con el peso corporal apuntado en aquel entreno (si no lo hay, el apuntado más cercano en fecha y, si no, el del cuestionario).
- La app dice que **no hace falta probar el máximo**: se estima de tus series normales.
- Rango de un grupo muscular: el mejor percentil entre los ejercicios puntuables cuyo músculo principal es de ese grupo.
- Rango general: media de percentiles del mejor ejercicio en cada una de estas cinco familias: sentadilla, bisagra de cadera, empuje horizontal, empuje vertical y tirón. Cada ejercicio puntuable tiene su familia fijada en una lista: los dos tipos de fondos cuentan como empuje horizontal, y empuje vertical exige un press por encima de la cabeza. El curl no entra en ninguna: puntúa solo para bíceps. Con menos de **3 familias** no hay rango general: «Sin clasificar: te faltan N», como las partidas de posicionamiento **(propuesta)**.
- Sexo «Prefiero no decirlo»: la pestaña Rango pregunta con qué tabla compararte (hombres o mujeres) antes de enseñar nada. Esa elección decide también la figura del cuerpo; mientras no se haga, la pestaña Cuerpo usa la figura de hombre y deja cambiarla.
- Sin cuestionario contestado (por ejemplo, datos importados sin perfil): se pide contestarlo.

### Qué se ve

```
        [emblema]  ORO II  (estimado)
   Más fuerte que unas 7 de cada 10 personas que entrenan

   Press banca      Oro II     ▓▓▓▓▓▓░░  faltan 4 kg para Oro I
   Sentadilla       Plata I    ▓▓▓▓▓▓▓░  faltan 2,5 kg para Oro IV
   Remo con barra   Oro III ≈  ▓▓▓░░░░░  faltan 3 kg para Oro II
   Sin datos: peso muerto, press militar
   [ Cómo se calcula ]
```

- «Faltan X kg» se refiere al 1RM estimado.
- Al terminar un entreno, el resumen avisa de las subidas: «Press banca: subes a Oro I».
- No se avisa de bajadas.

## 6. Mapa corporal

- Figura **de frente y de espaldas**, versión de hombre o de mujer según el sexo del cuestionario.
- Formas tomadas de [react-native-body-highlighter](https://github.com/HichamELBSI/react-native-body-highlighter), licencia MIT, convertidas a dibujos de Android, con el aviso de licencia en la app. El repositorio no dice quién dibujó las figuras; es un riesgo pequeño que se acepta **(propuesta)** y, si molesta al publicar, se sustituyen.
- Se colorean los **11 grupos musculares** que ya usa la app.
- Dos vistas con un interruptor:
  - **Fuerza:** color del rango del grupo; gris si no tiene ejercicio puntuable con datos (gemelos, abdomen y antebrazo saldrán siempre grises).
  - **Trabajo:** series de los últimos 7 días frente a su objetivo semanal, en un solo color de menos a más intenso: nada, menos de la mitad, casi, cumplido. Cuenta como ya se cuenta en la rutina (principal 1, secundario 0,5). El antebrazo no tiene objetivo semanal: se ve gris y la lista dice sus series.
- Al tocar un músculo: nombre, rango, series de la semana, ejercicios hechos y enlace a sus estudios. Una lista debajo de la figura dice lo mismo en texto, para que no dependa del color.

## 7. Gráficas

Dibujadas por la app, sin librerías ni servicios nuevos. Periodo: 3 meses, 6 meses o todo.

- Por ejercicio: 1RM estimado en el tiempo (en los de tiempo, mejor marca en segundos; en los de ayuda, la menor ayuda; en peso corporal, más repeticiones en una serie; en dominadas y fondos, el 1RM estimado de peso del cuerpo más lastre). Se ve desde Progreso y desde la ficha del ejercicio.
- Entrenos y volumen total por semana.
- Peso corporal, con la línea del peso objetivo.
- Con menos de 2 datos no se dibuja: se dice cuántos faltan.

## 8. Dónde está

La barra inferior no cambia. En **Entreno** aparece una tarjeta «Tu rango: Oro II · Ver progreso» que abre **Progreso**, con tres pestañas: **Rango · Cuerpo · Gráficas**.

## 9. Datos

Todo se calcula en el móvil a partir del historial ya guardado: **no hacen falta tablas nuevas** en la base de datos ni cambia la copia exportada, salvo la elección de tabla (hombres o mujeres) de quien prefirió no decir su sexo **(propuesta)**. La app sigue sin enviar nada.

## 10. Criterios de éxito

- Con un historial dado se obtiene siempre el mismo rango, y los kilos que «faltan», al levantarlos, hacen subir de verdad.
- La tabla de referencia cumple el control de cordura y el usuario puede leerla.
- Se entiende que el rango es una estimación y de dónde sale.
- El cuerpo se puede usar sin distinguir colores.
- Todo funciona sin conexión y sin pagar nada.

## 11. A criterio de quien lo construya

Diseño de los emblemas y de las gráficas, tonos concretos (legibles en claro y oscuro), formato de la tabla de referencia, estructura del código.

## 12. Anotado para más adelante

- **Cambios estéticos** que quiere el usuario: pendientes de que los describa; se harán en una ronda propia.
- La figura 3D de la entrega 3 puede sustituir a la figura plana.
