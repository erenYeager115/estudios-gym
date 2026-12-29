# Fallos y detalles pendientes

Apuntados el 2026-12-25, al cerrar la 2.7, por petición del usuario («apunta todos esos fallos para corregirlos posteriormente»). Marca cada uno al corregirlo, con el commit. Ninguno bloquea la 2.7.

El detalle de cada medida está en `.superpowers/sdd/2026-12-22-biblioteca/` (no versionado): `progress.md`, `movimiento.md`, `review.md` y los informes. Lo aplazado en las fases anteriores sigue en `docs/historial-sdd/` y en `docs/ESTADO.md` §6.

## 1. Comprobar en un móvil real

- [x] **Fluidez de las animaciones** (2026-12-25, móvil del usuario: 2312DRAABG, Android 15, pantalla a 120 Hz, APK de release 2.7). Un solo ejercicio, `buenos-dias`, 10 s por aspecto: 25 fotogramas por segundo en «Anatomía» y 27 en «Animación»; el peor hueco, 83 ms; sin cierres. La app los limita a unos 30 a propósito (`MIN_STEP_SECONDS` en `ClipPlayer.kt`).
- [ ] El ritmo no es del todo regular (huecos de 33 a 58 ms). Mirar si con la pantalla a 120 Hz se pueden repartir mejor o subir el tope en móviles que puedan.
- [ ] **Calor y batería** tras unos 5 minutos seguidos, y la fluidez en un móvil más modesto.
- [ ] **Analizar un vídeo en Técnica con el APK de release.** En el emulador, el de la 2.6 se cierra (SIGSEGV en `libmediapipe_tasks_jni.so`); la versión de depuración no. Se cree que es por traducir las bibliotecas ARM, sin confirmar. En el de la 2.7 no se ha probado.
- [ ] **Tirones al repetir**, a velocidad real. Vistas las 145 en 5 instantes cada una, y solo seis en vídeo.
- [ ] **Teclado en la biblioteca con Android 8–10:** arreglado sin poder probarlo en esas versiones.
- [ ] La 2.6 dejó de responder una vez al volver del selector de archivos, con el ordenador casi sin memoria. No se repitió; causa desconocida.

## 2. Pantallas

- [x] Con letra al 200 % se cortan los nombres de la barra inferior («Entre», «Anat»). Previsto para la 2.8. **Corregido en la 2.8 (918b18c).**
- [x] Con letra al 200 % el cuerpo queda muy pequeño en la pantalla Anatomía. **Corregido en la 2.8 (758ea23: la página se desplaza y el cuerpo mide 280 dp).**
- [x] Créditos de Anatomía en vertical: el tope de 80 dp va justo; subirlo a unos 112 dp. Previsto para la 2.8. **Corregido en la 2.8 (918b18c).**
- [x] «Capas» encoge la letra pero no el espaciado: a 200 % y 320 dp podría cortarse «Superficial» (calculado, no visto). Previsto para la 2.8. **Corregido en la 2.8 (918b18c).**
- [ ] Sin mirar con letra al 200 %: la ficha de ejercicio. La de músculo se miró en la 2.8 y sus pestañas ya no se cortan (9a27d3b).
- [ ] En tema oscuro, el suelo de las animaciones sale casi blanco y resalta mucho (visto en el móvil del usuario). Para la ronda estética.
- [ ] En horizontal, de los créditos de la ficha solo se ve la primera línea; el resto se lee desplazando.

## 3. Piel y cabeza (aspecto «Animación»)

- [ ] **Axila con los brazos arriba:** hoyito, algo peor que antes del remate.
- [ ] **Codo:** muesca por fuera; se nota en la sentadilla frontal.
- [ ] Punta del pie, garganta y redondez del hombro, a medias.
- [ ] Quiebro en la suela vista de perfil, picaditas junto a las clavículas y bulto leve sobre el trapecio.

Los tres primeros puntos piden otra tanda de 3–5 horas y tocar la forma o las animaciones: forzarlos ahora rompe tres curls o estira más la piel.

- [x] **Corte recto bajo la cabeza** de dibujo y tapa gris, en «Anatomía». **Decidido el 2026-12-25: se queda así.**

## 4. Animaciones

### Sin animación
- [ ] `flexiones-diamante`: no salió una postura creíble; antes hay que revisar el giro del antebrazo y la muñeca del esqueleto.
- [ ] `contractora-pecho` y `contractora-inversa`: falta dibujar la máquina.

### Se ve mal o tapado
- [ ] `maquina-triceps`: manos como garfios y brazo en el aire junto al hombro.
- [ ] `press-hombro-maquina`: la barra cruza la barbilla a mitad de recorrido.
- [ ] `hip-thrust-barra` y `maquina-abductora`: el glúteo se ve solo en parte.
- [ ] `pajaros-polea`: el brazo del fondo queda detrás de la columna al final.
- [ ] `superman`: recorrido tan corto que apenas se aprecia.
- [ ] `jalon-brazos-rectos`: piel retorcida en la muñeca y columna delante.
- [ ] Material esquemático: hombreras de la hack como pomos, pared grande en `sentadilla-bulgara-corporal`, almohadilla de la barra en el hip thrust, losa suelta tras el banco de su máquina, y almohadilla sin unir a la palanca en `elevaciones-laterales-maquina` (12 mm).

### Partes que se meten unas en otras
- [ ] Dedos en el hombro (`sentadilla-frontal`), en el muslo (`peso-muerto-sumo`) y en el canto del banco (`fondos-banco`, 29–35 mm).
- [ ] Manos en la cabeza al empezar `crunch-polea` (11 mm) y placa en los dedos en `remo-polea-sentado` (7 mm).
- [ ] Antebrazos en el tronco en `press-pallof` (11–15 mm).
- [ ] Brazo en el tórax en `press-militar-barra` (25 mm), curl martillo con cuerda (25), `extension-polea-cuerda` (20) y `extension-polea-barra` (10); en el muslo, en los curls de muñeca (10–20 mm).
- [ ] `aperturas-polea`: el cable roza la piel del antebrazo (3 mm).

### Técnica mejorable
- [ ] `flexiones-arqueras`: la punta del pie patina 4–5 cm (a propósito, manda la técnica).
- [ ] `rotacion-externa-polea`: recorrido corto (76°) y la muñeca sube 39 mm.
- [ ] `elevaciones-laterales-polea`: el codo se adelanta 4 cm a media subida y vuelve.
- [ ] `remo-t`: disco a la altura de la cara y muñeca al límite. `remo-maquina`: codos a 47°.
- [ ] `remo-invertido`: el talón resbala 5 mm y la rodilla oscila 5°.
- [ ] `buenos-dias`: espinillas 19° hacia atrás (se puede bajar a 14–15°). `pull-through`: 12,8°.
- [ ] `flexiones-pica`: el antebrazo se inclina a media bajada. `press-militar-barra`: la barra arranca 14 mm adelante.
- [ ] `press-arnold` y press de hombro de pie: codo 13° alto; mancuernas del Arnold a 6 cm.
- [ ] `face-pull`, `pullover-mancuerna` y extensión sobre la cabeza con mancuerna: muñeca muy doblada.
- [ ] `curl-barra`: agarre algo ancho. Leñador: el pie cercano no gira. `crunch-maquina`: codos altos.
- [ ] `elevaciones-y-t`: rodillas y muslos a 3–4 cm del suelo. `remo-banco-inclinado`: pelvis a 22 mm del banco.
- [ ] Elevaciones colgado: el peso del cuerpo queda hasta 38 mm por delante de la barra.
- [ ] **Tobillo hasta 38° sin fuente que lo respalde:** buscar una referencia o corregirlo y repasar las sentadillas.

## 5. Textos de los ejercicios (decidido por el usuario el 2026-12-30, hecho en la 2.9: commit «textos decididos por el usuario…»)

- [x] `fondos-banco`: pasa a intermedio. Un principiante sin material y con el codo molesto se queda sin ejercicio directo de tríceps; la app lo avisa.
- [x] `remo-menton`: solo en la biblioteca (`libraryOnly`). No sale en las rutinas nuevas ni como sustituto sugerido; se puede añadir a mano.
- [x] Se queda como está. `curl-inclinado`: elegir un ángulo entre 45 y 60°; el más prudente es 60°.
- [x] `curl-nordico`: solo compañero o anclaje firme; avisa de no usar un mueble.
- [x] `plancha-copenhague`: el texto explica primero el apoyo corto y dice que la animación enseña el largo.
- [x] Se queda como está. `gemelos-prensa`: los seguros cambian según la prensa.
- [x] `press-frances`: explica cómo colocar y dejar la barra sin ayuda, desde los muslos.
- [x] `sentadilla-pistola`: sugiere practicarla con un banco detrás.
- [x] Se queda como está. `peso-muerto` y `peso-muerto-sumo`: cuándo soltar el aire con cargas altas.
- [x] Se queda como está. `curl-femoral-sentado`: inclinar el torso y «pégala al respaldo» parecen contradecirse.
- [x] Se queda como está. `face-pull`: hacia dónde miran los pulgares; hay dos escuelas.
- [x] Se queda como está. `aperturas-polea`: altura de las poleas.
- [x] Se queda como está. `hip-thrust-mancuerna`: «empuja con los talones» frente a «planta entera apoyada».
- [x] Los ejercicios con barra y discos dicen que se pongan los cierres; los que usan soporte, junto con los topes.
- [ ] Animar el apoyo corto de `plancha-copenhague` (hoy enseña el largo).

## 6. Datos del catálogo (`exercises.json`)

Salen de `review.md` y siguen así en el catálogo a 2026-12-25. Al cambiarlos, mira si cambian las rutinas que propone la app.

**Corregidos en la 2.8 (93b621b, 7300eaf, f85f6a3).** Las rutinas ya guardadas no cambian. Dos excepciones, a propósito: `flexiones-inclinadas` no lleva SHOULDER (era el único ejercicio de pecho que quedaba con molestia de hombro) y `elevaciones-y-t` no se tocó (su dato ya era «trapecio medio e inferior»). El material se declara en un campo informativo, `support`, que no quita ejercicios de las rutinas.

- [x] Zonas de molestia (`stresses`) que faltan:
  - LOWER_BACK: `sentadilla-frontal`, `hip-thrust-mancuerna`.
  - SHOULDER: `dominada-negativa`, `dominada-supinacion`, `contractora-pecho`, `flexiones-rodillas`, `flexiones-inclinadas`.
  - ELBOW: `press-cerrado`, `fondos-asistidos`, `extension-polea-cuerda`.
  - HIP: `buenos-dias`, `peso-muerto-rumano`, `peso-muerto-rumano-mancuernas`, `peso-muerto-piernas-rigidas`, `zancada-inversa`.
- [x] Material sin declarar: `fondos-banco`, `sentadilla-bulgara-corporal`, flexiones inclinadas y declinadas, `curl-concentrado`, curls de muñeca, `hip-thrust-mancuerna`, `remo-mancuerna-una-mano`. Por eso algunos «sin material» piden silla, banco o anclaje.
- [x] `remo-t`: falta ERECTORS como secundario.
- [x] `elevaciones-y-t`: la Y trabaja también el trapecio inferior.
- [x] `plancha-copenhague`: ADDUCTORS debería ser principal o compartirlo.
- [x] `sentadilla-pared` y `sentadilla-pared-una-pierna`: constan como CORE y son de cuádriceps.

## 7. Código y pruebas (no se ve en la app)

- [ ] `RoutinesFlowTest` falla la primera vez en una instalación limpia: no espera el permiso de notificaciones ni el aviso de la burbuja del cronómetro. Darles respuesta en la prueba. No es un fallo de la app.
- [ ] La comprobación de mano vacía no salta si falta todo el material del clip.
- [ ] La comprobación de apoyo solo detecta el cuerpo entero en el aire.
- [ ] Sin prueba propia: brazo contra el costado, brazo contra la cabeza, ruta puente `anatomy/clips` y que «Reintentar» no monte el 3D dos veces.
- [ ] `nearStops`: margen fino entre pausas buenas (12 %) y fallos (20–29 %).
- [ ] Límites del pantalón fijos en `AnatomyRenderer.kt` y `skull_C` repetido en tres sitios.
- [ ] `RETOQUES` y `APOYO_BRAZO` solo se comprueban a mano (ver `tools/anatomia/README.md`).
- [ ] `docs/clips-ejercicios.md`: «Subir a un banco» dice 5° o menos y el clip tiene 8°.
- [ ] Quitar la ruta puente `anatomy/clips` dentro de un par de versiones.
- [ ] `ZoneRowsTest.turningThePhone…` espera tiempos fijos (1,5 y 2 s) y falla si el ordenador va cargado. Esperar a que la cámara se pare.
- [ ] La compilación release puede salir sin la base de datos generada (ver `ESTADO.md` §4i). Que la compilación falle si falta `AppDatabase_Impl`.

## 8. Pendiente de la 2.8 (Anatomía)

Ninguno impide usarla. El detalle está en `.superpowers/sdd/2026-12-25-anatomia2/final-review.md` (no versionado); entre paréntesis, su clave allí.

### Se ve en la app
- [ ] Unos 3 segundos en blanco, sin rueda de carga, al abrir «Qué hace» a pantalla completa (M24). Medido solo en el emulador: mirarlo en un móvil.
- [ ] A pantalla completa, en vertical, el codo o el antebrazo pueden salirse por un lado; se arregla alejando con los dedos (N3).
- [ ] Nombres largos de músculo con puntos suspensivos en la tarjeta de Anatomía, en móviles estrechos con letra algo grande (M13), y hueco vacío a 320 dp y 200 % (M11).
- [ ] La porción del músculo sale en el color principal y podría parecer un enlace (M16). Para la ronda estética.
- [ ] Zonas de origen e inserción que se ven poco o pequeñas: redondo mayor (2.ª), dorsal (4.ª), romboides, tríceps (1.ª y 3.ª) e isquiotibiales (1.ª).
- [ ] Dos zonas del dorsal quedan a 10,6 y 12,7 mm del hueso. No regenerar `anatomy_zones.json` a la ligera: con la herramienta de hoy cambiarían 62 de las 73.
- [ ] En horizontal con poca altura hay que deslizar para ver enteros «Acercar» y «Ver entero».
- [ ] Un músculo ancho acercado en horizontal puede perder los bordes al pasar a vertical (N2, sospecha).
- [ ] En algunas animaciones con barra se puede acercar menos que en la 2.7 (N4).
- [ ] Si se para a mitad, el botón sigue diciendo «Ver entero»; se resuelve con dos toques (M9).
- [ ] Coste de buscar la mejor vista de cada zona, sin medir en un móvil modesto (M19).

### Solo código y pruebas
- [ ] `viewOf` y `ray` no filtran valores no válidos (M2); `setBounds` no limita el centro actual (M5); deriva mínima al pellizcar y mover a la vez (M10) y al mover en ángulos rasantes (M7).
- [ ] Limpieza: comentarios (M3, M8), validación duplicada (M4), nombre `CameraView` repetido (M6), nombre de una prueba (M14), `playback` sin uso en `ClipPlayer` (M25), `HashMap` nuevo por recomposición (M22).
- [ ] Rueda sin fin si faltara un archivo de la app; «Atrás» sale (M21).
- [ ] Pruebas que faltan: reparto exacto de textos (M15), soltar la zona con doble toque y que vuelva el músculo (M20), ángulo conservado y zoom perdido al volver a la tarjeta (M23), matar el proceso con la pantalla completa abierta.

## 9. Entrenamiento adaptado a molestias (función nueva)

Decisión del usuario (2026-12-25): va **después de la 2.8, con diseño propio**. Su idea: con una molestia conviene seguir entrenando, con menos peso, sin mucha flexión de la articulación y con menos volumen total.

- [x] Diseño aprobado el 2026-12-29 (`specs/2026-12-29-molestias-design.md`) y plan escrito (`plans/2026-12-29-molestias.md`), rama `feat/molestias`. Hecho en la 2.9 (`ESTADO.md` §4i).
- [x] Con «un poco» de hombro ya no falta el pecho. Con «bastante» no queda ninguno de pecho, y con muñeca y sin material tampoco: la app lo avisa.

### Decidido por el usuario
- [x] Peso muerto y peso muerto sumo cargan también la rodilla (commit «con molestia de rodilla tampoco sale el peso muerto»): con molestia de rodilla, «un poco» o «bastante», no salen en las rutinas nuevas.

### Límites conocidos
- [ ] Ejercicios que el catálogo no marca para la zona siguen a 3 series: curl martillo y patada de tríceps (codo), pájaros y face pull (hombro).
- [ ] Con «un poco» de zona lumbar las variantes suaves salen poco.
- [ ] Si se borra la rutina con el entreno a medias, se pierde la etiqueta y el trato suave (evitarlo pide tocar la base de datos).
- [ ] Un sustituto suave que carga además otra zona molesta no se etiqueta por la segunda.

### Para la ronda estética (letra al 200 %)
- [ ] El título «Cambiar ejercicio» y la columna «hecha» se cortan; «Siguiente» queda a la izquierda al bajar de línea.
- [ ] El cronómetro flotante puede tapar texto (se arrastra).
- [ ] Mayúscula tras los dos puntos en «Si te molesta un poco el hombro: …» de la ficha.
