# Biblioteca y piel (versión 2.7): decisiones

Resumen del registro vivo `.superpowers/sdd/2026-12-22-biblioteca/progress.md` (no versionado: ahí está el detalle, con los informes y revisiones de cada tarea; no lo borres). Son decisiones que Claude tomó por su cuenta, con lo que cuesta deshacerlas si estaban mal.

## Lista, ficha, datos y notas

| Decisión | Coste si estaba mal |
|---|---|
| El diseño de la biblioteca se construyó sin que el usuario lo aprobara | rehacer pantallas |
| Importar una copia de formato 5 sustituye las notas, como el resto de datos | 1 línea |
| Una nota que no sea un entero invalida la copia entera (la app solo escribe enteros) | unas 10 líneas |
| «Sin material» excluye dominadas y fondos; aun así algunos piden silla, banco o anclaje (fondos-banco, plancha-copenhague, búlgara, curl-nordico: es del catálogo) | 1 línea |
| Máximo 6 alternativas en la ficha; los músculos ajenos en gris | 1 y 3 líneas |
| Al salir de la ficha de un músculo el teclado queda en «desplazar» (sin tocar el manifiesto) | 1 línea |

## Animaciones (145 de 148 ejercicios)

| Decisión | Coste si estaba mal |
|---|---|
| Casi cada ejercicio tiene clip propio (compartirlos enseñaría mal agarre, codos o ritmo) | más trabajo, no peor resultado |
| Sin animación: `contractora-pecho`, `contractora-inversa` (sin material creíble) y `flexiones-diamante` (no salió una postura creíble) | hacer 3 clips |
| Tobillo con carga de −20° a unos −38°, sin cita bibliográfica | un número del esqueleto y repasar sentadillas |
| Cadera hasta 135°; peso muerto con lumbar ≤ 5° (como mucho 10°) | un número del esqueleto y dos clips |
| Tiempos repartidos con una herramienta y prueba de suavidad («casi parada» incluida) para todo el catálogo | repasar tiempos; algún clip con pausa legítima tendrá que declararla |
| Prueba: una mano o pie fijado no gira sobre su apoyo; saltos de palanca ≥ 180° | declarar el giro en algún clip o quitar la prueba |
| En arqueras los pies pivotan a propósito (tope ≈10°): manda la técnica | la punta patina 4–5 cm en ese clip |
| `backWidthMm` (respaldo más ancho) y recorrido de palanca ±270° en `Equipment.kt` | unas líneas y rehacer 1–3 clips |
| `maquina-triceps` y la máquina de elevaciones laterales se quedan con animación aunque sean esquemáticas | quitar el clip y devolver su id a `WITHOUT_CLIP` |

## Piel, botón «Animación / Anatomía» y pesos

| Decisión | Coste si estaba mal |
|---|---|
| Se añade la piel a la app (se interpretó como un sí) con brazos C (elegido por el usuario) | el botón se puede quitar; los brazos son un parámetro y repetir comprobaciones |
| Piel en `skin.bin` aparte; por defecto «Anatomía»; tocar en la piel elige el músculo de debajo; con la piel las capas se desactivan; un solo ajuste para toda la app | medio día / una línea / una línea |
| La cabeza de dibujo se saca de `skin.bin` al cargar, no va en `anatomy.bin` | una línea |
| En la ficha de un músculo se usa el cráneo real, no la cabeza de dibujo | una línea (`head = null`) |
| Quedan a medias codo, punta del pie, garganta, redondez del hombro, muesca de fuera del codo y hoyito de la axila con brazos arriba: quitarlos rompía tres curls o subía las aristas de 288 a ~390 | otra tanda de 3–5 h, tocando forma o clips |
| Los permisos holgados de `SKIN_ALLOWED` ahora fallan | dos constantes |
| El húmero contra el costado no tiene prueba propia; se mira en imágenes | retocar algún clip |
| Revisión final antes de la pasada completa de pruebas y del APK | repetir la pasada |
| Créditos de Anatomía con tope de 80 dp y «Capas» sin encoger el espaciado: no se arreglan ahora | dos líneas |

## Menores aplazados

- **Para mirar en movimiento:** columna de polea o cojín que tapa el cuerpo de frente; el travesaño de la máquina de hombro tapa la cara; manos o dedos dentro del cuerpo en sentadilla frontal, peso muerto sumo, `crunch-polea` y press Pallof; `maquina-triceps` (brazo en el aire junto al hombro, manos como garfios); curls con el húmero algo dentro del muslo; la ficha de `crunch-maquina` habla de «asas» que el dibujo no tiene.
- **Piel:** quiebro en la suela de perfil; corte recto bajo la cabeza y tapa gris (lo decide el usuario); límites del pantalón fijos en `AnatomyRenderer.kt`; `RETOQUES`/`APOYO_BRAZO` solo se comprueban a mano (ver `tools/anatomia/README.md`).
- **Pantalla:** créditos de Anatomía con tope justo de 80 dp (subirlo a ~112 dp); «Capas» no encoge el espaciado de letra (320 dp y 200 %); etiquetas de la barra inferior cortadas a 200 %.
- **Código y pruebas:** regla de mano vacía no salta si falta todo el material del clip; la comprobación de apoyo solo detecta el cuerpo entero en el aire.
- **Visto en el cierre, en el emulador:** el APK de release se cierra al analizar un vídeo (MediaPipe ARM traducido; igual en la 2.6; sin comprobar en un móvil ARM); en horizontal los créditos de la ficha enseñan una sola línea.
- **Actualizar con «Animaciones de prueba» abierta:** el posible cierre no se reprodujo en API 37; se dejó igualmente una ruta puente.
