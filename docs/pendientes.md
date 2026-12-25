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

- [ ] Con letra al 200 % se cortan los nombres de la barra inferior («Entre», «Anat»). Previsto para la 2.8.
- [ ] Con letra al 200 % el cuerpo queda muy pequeño en la pantalla Anatomía.
- [ ] Créditos de Anatomía en vertical: el tope de 80 dp va justo; subirlo a unos 112 dp. Previsto para la 2.8.
- [ ] «Capas» encoge la letra pero no el espaciado: a 200 % y 320 dp podría cortarse «Superficial» (calculado, no visto). Previsto para la 2.8.
- [ ] Sin mirar con letra al 200 %: la ficha de músculo y la ficha de ejercicio.
- [ ] En tema oscuro, el suelo de las animaciones sale casi blanco y resalta mucho (visto en el móvil del usuario). Para la ronda estética.
- [ ] En horizontal, de los créditos de la ficha solo se ve la primera línea; el resto se lee desplazando.

## 3. Piel y cabeza (aspecto «Animación»)

- [ ] **Axila con los brazos arriba:** hoyito, algo peor que antes del remate.
- [ ] **Codo:** muesca por fuera; se nota en la sentadilla frontal.
- [ ] Punta del pie, garganta y redondez del hombro, a medias.
- [ ] Quiebro en la suela vista de perfil, picaditas junto a las clavículas y bulto leve sobre el trapecio.

Los tres primeros puntos piden otra tanda de 3–5 horas y tocar la forma o las animaciones: forzarlos ahora rompe tres curls o estira más la piel.

- [ ] **Corte recto bajo la cabeza** de dibujo y tapa gris, en «Anatomía». Lo decide el usuario.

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

## 5. Textos de los ejercicios (decide el usuario)

- [ ] `fondos-banco`: consta como principiante y carga mucho el hombro. Propuesta: intermedio.
- [ ] `remo-menton`: ¿en las rutinas o solo en la biblioteca?
- [ ] `curl-inclinado`: elegir un ángulo entre 45 y 60°; el más prudente es 60°.
- [ ] `curl-nordico`: sujetarse con un mueble es poco seguro; aconsejar solo compañero o anclaje.
- [ ] `plancha-copenhague`: ¿animar el apoyo corto, que es el que se recomienda para empezar?
- [ ] `gemelos-prensa`: los seguros cambian según la prensa.
- [ ] `press-frances`: no explica cómo colocar la barra sin ayuda.
- [ ] `sentadilla-pistola`: sugerir practicarla con un banco detrás.
- [ ] `peso-muerto` y `peso-muerto-sumo`: cuándo soltar el aire con cargas altas.
- [ ] `curl-femoral-sentado`: inclinar el torso y «pégala al respaldo» parecen contradecirse.
- [ ] `face-pull`: hacia dónde miran los pulgares; hay dos escuelas.
- [ ] `aperturas-polea`: altura de las poleas.
- [ ] `hip-thrust-mancuerna`: «empuja con los talones» frente a «planta entera apoyada».
- [ ] Ninguna ficha dice si hay que poner los cierres de la barra.

## 6. Datos del catálogo (`exercises.json`)

Salen de `review.md` y siguen así en el catálogo a 2026-12-25. Al cambiarlos, mira si cambian las rutinas que propone la app.

- [ ] Zonas de molestia (`stresses`) que faltan:
  - LOWER_BACK: `sentadilla-frontal`, `hip-thrust-mancuerna`.
  - SHOULDER: `dominada-negativa`, `dominada-supinacion`, `contractora-pecho`, `flexiones-rodillas`, `flexiones-inclinadas`.
  - ELBOW: `press-cerrado`, `fondos-asistidos`, `extension-polea-cuerda`.
  - HIP: `buenos-dias`, `peso-muerto-rumano`, `peso-muerto-rumano-mancuernas`, `peso-muerto-piernas-rigidas`, `zancada-inversa`.
- [ ] Material sin declarar: `fondos-banco`, `sentadilla-bulgara-corporal`, flexiones inclinadas y declinadas, `curl-concentrado`, curls de muñeca, `hip-thrust-mancuerna`, `remo-mancuerna-una-mano`. Por eso algunos «sin material» piden silla, banco o anclaje.
- [ ] `remo-t`: falta ERECTORS como secundario.
- [ ] `elevaciones-y-t`: la Y trabaja también el trapecio inferior.
- [ ] `plancha-copenhague`: ADDUCTORS debería ser principal o compartirlo.
- [ ] `sentadilla-pared` y `sentadilla-pared-una-pierna`: constan como CORE y son de cuádriceps.

## 7. Código y pruebas (no se ve en la app)

- [ ] La comprobación de mano vacía no salta si falta todo el material del clip.
- [ ] La comprobación de apoyo solo detecta el cuerpo entero en el aire.
- [ ] Sin prueba propia: brazo contra el costado, brazo contra la cabeza, ruta puente `anatomy/clips` y que «Reintentar» no monte el 3D dos veces.
- [ ] `nearStops`: margen fino entre pausas buenas (12 %) y fallos (20–29 %).
- [ ] Límites del pantalón fijos en `AnatomyRenderer.kt` y `skull_C` repetido en tres sitios.
- [ ] `RETOQUES` y `APOYO_BRAZO` solo se comprueban a mano (ver `tools/anatomia/README.md`).
- [ ] `docs/clips-ejercicios.md`: «Subir a un banco» dice 5° o menos y el clip tiene 8°.
- [ ] Quitar la ruta puente `anatomy/clips` dentro de un par de versiones.
