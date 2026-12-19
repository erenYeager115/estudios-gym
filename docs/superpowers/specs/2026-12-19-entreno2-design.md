# Diseño · Revisión 1, bloque 1: rutinas propias, entreno con cronómetro y estadísticas

Fecha: 2026-12-19. Estado: **aprobado por el usuario el 2026-12-19.**
Rama prevista: `feat/entreno2` (sale de `feat/tecnica`). Versión prevista: 2.4.

Lo marcado **(usuario)** lo decidió el usuario; **(propuesta)** lo propuso Claude y el usuario no lo ha corregido.

---

## 1. Qué se quiere y por qué

Primera ronda de correcciones del usuario (solo funcionales; el estilo va después). Este bloque es el uso diario en el gimnasio: **registrar sus propias rutinas sin depender de la propuesta de la app**, **usar la app durante el entreno** con un cronómetro que se pueda pausar, ver un **resumen rico** al terminar y **estadísticas por semana, mes y trimestre**. Bloques siguientes (otros diseños): biblioteca de ejercicios y mejoras de Anatomía.

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
1. **Rutinas propias (usuario):** una **lista simple** de rutinas **(usuario: opción A)**, cada una con el nombre que quiera y sin límite de cantidad (p. ej. 14 entrenamientos distintos que elige según el día). Cada rutina: ejercicios con series, repeticiones y **peso previsto** que el usuario puede rellenar. Crear, renombrar, editar, reordenar y borrar.
2. **Dos formas de crear rutinas (usuario):** «Crear rutina vacía» y «Proponme una rutina» (el cuestionario actual, que **deja de ser obligatorio**).
3. **Cuestionario corregido (usuario):** el peso objetivo deja de admitir cualquier cifra, y hay un **aviso** cuando la relación peso/altura (actual u objetivo) es muy desproporcionada.
4. **Ayuda para modificar una rutina (usuario):** «Más volumen» / «Menos volumen» (la app decide dónde) y «Cambiar ejercicio» (alternativas equivalentes, p. ej. press banca con mancuernas en vez de con barra).
5. **Hacer un entreno (usuario):** desde una rutina o desde cero, rellenando pesos y repeticiones sobre la marcha.
6. **Cronómetro flotante (usuario):** botón flotante con el tiempo del entreno, visible mientras se usa el resto de la app; pausar y reanudar.
7. **Resumen del entreno (usuario):** ficha con estadísticas (§6).
8. **Estadísticas por franjas (usuario):** gráficas y las mismas métricas por **semana, mes y trimestre** (§7).

**No objetivos**
- Planes que agrupen rutinas por semana (opción B, descartada por el usuario).
- Entrenar desde el reloj; compartir entrenos. (La notificación de «Entreno en curso» sí entra, porque la exige la burbuja sobre otras apps, §5.1.)
- Cambios de estilo (colores, tipografías, iconos): ronda estética.

**Antiobjetivos**
- **Perder datos** del usuario al migrar la rutina actual o la base de datos (tiene datos reales).
- Un cronómetro que **se pierda** o mienta al cambiar de pantalla, girar o cerrar la app.
- Que el cuestionario o las ayudas **animen a objetivos de peso extremos** o a cargar más (regla del proyecto; los avisos informan, no juzgan).
- Romper lo que ya funciona: rangos, mapa del cuerpo, gráficas por ejercicio, Técnica, exportar/importar.

## 3. Restricciones

Las del proyecto (CLAUDE.md): español, kg, coma decimal; gratis y sin red nueva; solo emulador para pruebas con dispositivo; nada de push/fusiones sin preguntar; Room con migración probada (pasa de la versión 3 a la 4).

## 4. Rutinas

### 4.1 Modelo **(propuesta)**
- `Rutina { id estable, nombre, posición, ejercicios: [EjercicioDeRutina] }`.
- `EjercicioDeRutina { exerciseId, series: [SeriePrevista {repeticiones (o segundos), pesoKg?}], descansoSegundos }`. El peso previsto es opcional: si falta, la app sigue sugiriendo peso y repeticiones como hoy **(usuario)**.
- **Migración:** cada día de la rutina actual pasa a ser una rutina con su nombre («Torso A»…) y sus ejercicios; las series previstas se crean a partir de `sets` y `repMax` actuales sin peso (sugerencia como hoy). El historial sigue enlazado (los entrenos guardan `dayName`; se añade `routineId` opcional).

### 4.2 Pantallas
```
Entreno
 [ ▶ Empezar entreno ]            (elige rutina o «Entreno libre»)
 Mis rutinas                [+]
   Pierna pesada   5 ejercicios  ›
   Empuje          6 ejercicios  ›
   …
 Historial · Mi peso · Progreso
```
- **[+]** abre: «Crear rutina vacía» / «Proponme una rutina» (cuestionario).
- **Ficha de una rutina:** nombre (editable), lista de ejercicios con sus series previstas (repeticiones y kg editables en línea), añadir/quitar/reordenar ejercicios y series, «Empezar esta rutina», menú con **Más volumen**, **Menos volumen**, **Renombrar**, **Duplicar** **(propuesta)**, **Borrar** (con confirmación; el historial no se borra).
- En cada ejercicio: **Cambiar ejercicio** (§4.4).

### 4.3 Más / menos volumen **(usuario: la app decide dónde; propuesta: cómo)**
- Un toque = **±20 %** de las series de trabajo de la rutina abierta, redondeando a series enteras (mínimo ±1).
- **Subir:** primero los grupos marcados como prioritarios en el perfil; después los que más lejos están de sus series semanales objetivo (`weeklyTargets`) contando las rutinas hechas en los últimos 7 días; se suma 1 serie por ejercicio, repartiendo, sin pasar de 6 series por ejercicio ni de 10 series directas de un grupo en la rutina (los topes del generador).
- **Bajar:** al revés: primero los grupos no prioritarios y los que más se pasan de su objetivo; nunca baja un ejercicio de 1 serie (para quitarlo, se quita a mano).
- Un mensaje dice qué cambió («+1 serie en Press inclinado, +1 en Jalón…») y se puede **deshacer**.
- Sin perfil (no hizo el cuestionario): se reparte por igual entre los ejercicios de la rutina.

### 4.4 Cambiar ejercicio **(usuario)**
- Usa `alternatives()` actual: mismo músculo principal y patrón, material disponible, respeta las molestias marcadas. Lista ordenada por parecido; elegir uno sustituye el ejercicio conservando series y repeticiones (el peso previsto se borra porque no se traslada entre ejercicios).
- También disponible durante el entreno (ya existe «Cambiar»).

### 4.5 Cuestionario corregido **(usuario; propuesta: límites)**
- **Peso objetivo** limitado a ±30 % del peso actual y a un IMC resultante entre 16 y 40.
- **Aviso** (no bloquea) cuando el IMC actual o el del objetivo sale de 17–35: «Tu peso y tu altura dan una relación poco habitual. Si es correcto, sigue; si tienes dudas, consúltalo con un profesional.». Sin juicios ni consejos médicos.

## 5. Entreno y cronómetro

- **Empezar entreno:** elegir una rutina (se carga con sus series previstas) o «Entreno libre» (vacío, se añaden ejercicios del catálogo sobre la marcha). Se pueden añadir, quitar o cambiar ejercicios y series durante el entreno.
- **Cronómetro flotante (usuario):** botón flotante redondo con el tiempo (mm:ss, h:mm:ss si pasa de una hora) en todas las pantallas mientras haya un entreno en curso; tocarlo abre un panel pequeño: **Pausar/Reanudar**, **Volver al entreno**, **Terminar**. Se puede **arrastrar** a otra esquina **(propuesta)**. El descanso entre series sigue como hoy.
- **Tiempo fiable:** se guarda la hora de inicio y las pausas (inicio y acumulado) en la base de datos; el tiempo se calcula, así que sobrevive a girar, cambiar de pestaña, pasar a segundo plano o cerrar la app. Solo un entreno en curso a la vez; al abrir la app con uno en curso, aparece el botón flotante.
- **Burbuja sobre el resto del móvil (usuario: opción B):** ver §5.1.
- **Terminar:** si hay series sin marcar se avisa como hoy; se abre el resumen. Desde una rutina, ofrecer **«Guardar estos pesos en la rutina»** **(propuesta)** para que la próxima vez salgan los de hoy.

### 5.1 Burbuja sobre otras apps **(usuario: opción B)**
- Al salir de la app con un entreno en curso, el cronómetro sigue visible como una **burbuja flotante encima de las demás apps**, que el usuario puede arrastrar; tocarla abre un panel con **Pausar/Reanudar** y **Volver al entreno**. Dentro de la app se ve el botón flotante de §5.
- Android lo exige así y la app lo explica antes de pedirlo: el usuario concede a mano el permiso **«Mostrar sobre otras aplicaciones»** (se abre la pantalla de Ajustes del sistema con una explicación previa) y, mientras dure el entreno, hay un **servicio en primer plano con una notificación fija** «Entreno en curso · 42:10» con los mismos botones (Android 13+: se pide también el permiso de notificaciones). La notificación y la burbuja desaparecen al terminar o descartar el entreno.
- Si el usuario **no concede** el permiso de superposición, todo funciona igual salvo la burbuja fuera de la app: queda la notificación con el tiempo y el botón flotante dentro de la app; se puede activar más tarde desde Ajustes de la app.
- Nada de esto usa la red ni envía datos. El tipo de servicio en primer plano y su declaración (Android 14+) los elige quien construya, documentando lo que pide Google Play.

## 6. Resumen del entreno **(usuario: tonelaje, tiempo, tonelaje por grupo, series, repeticiones; propuesta: el resto)**

- **Tiempo** activo (sin pausas) y total.
- **Tonelaje** total (kg × repeticiones de las series de trabajo; con peso corporal: se usa el peso del día si el ejercicio es de peso corporal, como en el progreso actual) y **por grupo muscular** (barras; el tonelaje de un ejercicio cuenta para su músculo principal **(propuesta)**).
- **Series** de trabajo, **repeticiones** totales, **ejercicios** hechos.
- **Densidad**: kg por minuto activo.
- **Mejores marcas del día**: récords de 1RM estimado, de repeticiones o de peso por ejercicio, como en los rangos.
- **Comparación** con la última vez que se hizo esa rutina (tonelaje, tiempo, series ±).
- **Mapa del cuerpo** con los grupos trabajados (reutiliza la figura de Progreso).
- El resumen se puede volver a abrir desde el Historial.

## 7. Estadísticas por franjas **(usuario)**

- En Progreso › Gráficas, un selector **Semana · Mes · Trimestre** (además de lo actual por ejercicio).
- Para cada franja: las métricas de §6 sumadas (tiempo, tonelaje, tonelaje por grupo, series, repeticiones, número de entrenos, densidad media) y **gráficas de barras por periodo** (p. ej. tonelaje por semana de las últimas 12 semanas, por mes de los últimos 12 meses, por trimestre de los últimos 8). Navegación con flechas al periodo anterior/siguiente **(propuesta)**.
- Las semanas empiezan en lunes; los meses y trimestres son naturales **(propuesta)**.
- Las gráficas por ejercicio existentes ganan las mismas franjas como agrupación (mejor marca por semana/mes/trimestre) **(propuesta)**.

## 8. Datos

- Room 3 → 4: tabla(s) nuevas para rutinas y series previstas; `sessions` gana `routineId` (nulo) y los campos de pausa (`pausedAt`, `pausedMs`). Migración escrita o automática, **probada con una base v3 con datos** (como `MigrationTest`), incluida la conversión de la rutina actual en rutinas.
- **Copia de seguridad:** formato 3 con las rutinas nuevas; los formatos 1 y 2 se siguen importando (su rutina de días se convierte como en la migración).
- Borrar una rutina no borra entrenos; el historial enseña el nombre que tenía.

## 9. Pruebas

- Unitarias: migración de rutina de días a lista; ±volumen (reparto, topes, deshacer, sin perfil); alternativas; límites y aviso del cuestionario; cálculo del cronómetro con pausas; métricas del resumen y agregados por semana/mes/trimestre (lunes, meses naturales, cambio de año).
- Instrumentadas (emulador): migración 3 → 4 con datos; crear rutina, entrenar, pausar, terminar y ver el resumen.
- Comprobación en el emulador con el perfil de prueba (`tools/emulador/perfil_prueba.py`): la actualización conserva todo.

## 10. Para quien construya

Esquema exacto de tablas, disposición de las pantallas, componentes de gráficas (reutilizar `Charts.kt`), cómo se arrastra el botón flotante, orden de tareas y reparto.

## 11. Decisiones tras la revisión del constructor (todas **propuesta**)

1. **Entreno en curso al migrar y entrenos olvidados (usuario: límite más bajo y con mensaje):** un entreno sin terminar se conserva y se retoma con el cronómetro calculado desde su inicio. Si al abrir la app hay uno abierto desde hace **más de 3 horas**, se muestra un mensaje «Tienes un entreno abierto desde hace 5 h» con **Terminarlo** (`endedAt` = hora de la última serie marcada), **Seguir** o **Descartar**; nunca se cierra sin preguntar. Si hubiera varios abiertos (datos antiguos), los más viejos se cierran a su última serie y solo queda el más reciente para el mensaje.
2. **Tiempo de entreno = tiempo en el gimnasio (usuario):** cuenta de principio a fin con los descansos incluidos; solo la **pausa explícita** del cronómetro lo descuenta. Varias pausas se acumulan en `pausedMs`; `pausedAt` marca una pausa en curso.
3. **Series de trabajo en las métricas:** se excluyen siempre los calentamientos. Las series sin peso cuentan como series y repeticiones; aportan tonelaje solo los ejercicios con carga y los de peso corporal cuando hay peso corporal del día (si no, el último peso apuntado; si no hay ninguno, 0 y no se cuenta). Las series por tiempo cuentan como series y suman sus segundos aparte, no repeticiones. Mismo criterio que Progreso.
4. **Peso previsto frente a sugerencia:** lo que se rellena en un entreno se guarda solo en el entreno; la rutina cambia únicamente si se pulsa «Guardar estos pesos en la rutina». Al empezar, **manda el peso previsto** de la rutina si existe; si no, la sugerencia actual. La sugerencia se muestra igualmente como pista («La app sugiere 62,5 kg × 8»).
5. **Series previstas:** cada ejercicio de rutina conserva su **rango de repeticiones** (repMin–repMax, que usa la progresión) y además una lista de series previstas con repeticiones y peso opcionales por serie. La migración crea `sets` series previstas con `repMax` repeticiones y sin peso, y conserva repMin–repMax.
6. **Identidad:** la comparación con «la última vez» se ancla a `routineId`. En la migración, los entrenos antiguos reciben el `routineId` de la rutina creada a partir de su día (por `dayIndex`, que es exacto en ese momento). Renombrar no rompe la comparación; duplicar crea otra rutina sin historial; borrar deja los entrenos con su nombre y sin comparación.
7. **«Proponme una rutina»:** crea **varias rutinas, una por día** propuesto («Torso A», «Pierna A»…), añadidas a la lista. Ya no hay rutina «activa»: la progresión y las sugerencias salen del historial de cada ejercicio, como hoy.
8. **Más/Menos volumen:** el reparto mira solo la rutina abierta y el perfil (prioridades y `weeklyTargets` como guía de qué grupos necesitan más, comparando la proporción de series de la rutina); no se usa el historial de 7 días. Si no se puede subir (todo en los topes) o bajar (todo a 1 serie), se dice con un mensaje («Esta rutina ya está en el máximo razonable de series»).
9. **Cambiar ejercicio sin alternativas:** se dice «No hay alternativas con tu material y tus molestias» y se ofrece «Ver todo el catálogo de ese músculo». Sin cuestionario se usa todo el catálogo (sin filtros de material ni molestias).
10. **Importar una copia:** **sustituye** las rutinas, como hoy sustituye la rutina (los análisis de técnica siguen conservándose).
11. **Cuestionario:** el peso objetivo se elige de una lista ya limitada al rango permitido (intersección de ±30 % y IMC 16–40); si la intersección queda vacía, el rango es ±10 % del peso actual. La altura siempre existe (es pregunta obligatoria del cuestionario).
12. **Botón flotante dentro de la app:** vive en la raíz de la navegación; **no** se muestra en la pantalla del propio entreno (ahí el tiempo va en la cabecera con sus botones) ni con el teclado abierto o un diálogo encima. Fuera de la app, la burbuja de §5.1.

## 12. Pendiente

Nada.
