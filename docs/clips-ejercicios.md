# Animaciones de los ejercicios: reparto y guía de autor

Cada ejercicio con animación tiene una entrada en la tabla `exercises` de `android/app/src/main/assets/exercise_clips.json`
que dice qué clip usa. Los que no la tienen salen sin animación (y sin cargar el modelo 3D).

## Reparto de los 148

- **Propio:** el ejercicio tiene su clip, con su mismo id. Para escribirlo se puede partir de una copia de otro parecido.
- **Variante:** usa el clip de otro cambiando material o ángulos fijos. Solo cuando el resto del movimiento es idéntico.
- **Material esquemático:** cualquier pieza puede colgar de cualquier articulación (`attachTo`; una barra lisa corta,
  `lengthMm` desde 300 y `plates` 0, sirve de almohadilla), girarse y moverse con `move`; un `FLOOR` pequeño e inclinado
  hace de plataforma. Con eso se intentan las máquinas que no existen como pieza.
- **Difícil:** con el material o el esqueleto actuales saldría una técnica engañosa. Se publica sin animación y se lista
  al usuario; si se amplía el material, se revisa.

`params` tiene hoy **un solo campo, `angles`**, y hace falta para una sola variante (`curl-martillo`); la otra variante
(`curl-polea`) solo usa `equipment`. No hay parámetros de agarre ni de ritmo: cambiar el agarre o los codos cambia polos y
objetivos, y entonces es un clip propio. El ancho de agarre de una barra ya es un parámetro de la pieza (`gripMm`).

Total: 144 con clip propio, 2 variantes y 2 difíciles con el material o el esqueleto actuales.

### Tarea 5 — Sentadilla y zancada (15)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `sentadilla-barra` — Sentadilla con barra | Propio | Hecho. |
| `sentadilla-frontal` — Sentadilla frontal | Propio | Barra delante, codos altos y torso casi vertical. |
| `sentadilla-goblet` — Sentadilla goblet | Propio | Una mancuerna en vertical ante el pecho, sujeta con las dos manos. |
| `sentadilla-mancuernas` — Sentadilla con dos mancuernas | Propio | Brazos colgando con dos mancuernas; el tronco se inclina más que en goblet. |
| `prensa` — Prensa de piernas | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Plataforma: un `FLOOR` pequeño (`widthMm`/`lengthMm` desde 100) inclinado, que se mueve con `move` bajo los pies. |
| `sentadilla-hack` — Sentadilla hack | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Respaldo y plataforma con `FLOOR` inclinados; hombreras: barras lisas cortas en los hombros. |
| `sentadilla-multipower` — Sentadilla en multipower | Propio | Barra que baja recta y pies adelantados; el soporte hace de guías. |
| `zancada-mancuernas` — Zancadas con mancuernas | Propio | Paso al frente y vuelta. |
| `zancada-caminando` — Zancadas caminando | Propio | En el sitio (los pies se deslizan hacia atrás): un bucle no puede avanzar sin saltar. |
| `zancada-inversa` — Zancadas hacia atrás | Propio | Paso atrás, manos en la cintura. |
| `sentadilla-bulgara` — Sentadilla búlgara | Propio | Pie trasero en el banco, mancuernas a los lados. |
| `sentadilla-bulgara-corporal` — Sentadilla búlgara sin peso | Propio | Silla (un banco corto) y manos en la cintura: los brazos cambian. |
| `sentadilla-aire` — Sentadilla sin peso | Propio | Brazos al frente, sin material. |
| `sentadilla-pistola` — Sentadilla a una pierna | Propio | Una pierna; ojo con la profundidad: el tobillo solo da 20°. |
| `subida-cajon` — Subidas al banco | Propio | El banco hace de cajón. |

### Tarea 6 — Bisagra de cadera (13)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `peso-muerto` — Peso muerto | Propio | Desde el suelo, agarre por fuera de las piernas. |
| `hiperextensiones` — Extensiones de espalda en banco romano | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Apoyo de cadera: banco inclinado o barra lisa corta; otra barra sujeta los tobillos. |
| `peso-muerto-rumano` — Peso muerto rumano con barra | Propio | Rodillas algo dobladas y fijas, hasta media espinilla. |
| `peso-muerto-rumano-mancuernas` — Peso muerto rumano con mancuernas | Propio | Dos mancuernas: las manos ya no van a una barra. |
| `peso-muerto-piernas-rigidas` — Peso muerto con piernas rígidas | Propio | Piernas casi rectas y menos recorrido; la rodilla la decide la raíz, no un parámetro. |
| `buenos-dias` — Buenos días | Propio | Barra a la espalda, bisagra de cadera. |
| `hip-thrust-barra` — Hip thrust con barra | Propio | Espalda en el banco y barra en la cadera (declarar el contacto). |
| `hip-thrust-mancuerna` — Hip thrust con mancuerna | Propio | Una mancuerna atravesada en la cadera. Candidato a variante de `hip-thrust-barra` (cambiar `barra` por una de ~450 mm con discos pequeños), sin probar. |
| `hip-thrust-maquina` — Hip thrust en máquina | Propio | La palanca con rodillo va sobre la cadera; el banco hace de respaldo. |
| `peso-muerto-sumo` — Peso muerto sumo | Propio | Pies muy abiertos y manos entre las piernas. |
| `pull-through` — Pull-through en polea | Propio | Cable bajo por detrás, entre las piernas. |
| `puente-gluteo` — Puente de glúteos | Propio | Tumbado, sin material. |
| `puente-gluteo-una-pierna` — Puente de glúteos a una pierna | Propio | Un solo pie apoyado. |

### Tarea 7 — Empujes (25)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `press-banca-barra` — Press banca con barra | Propio | Hecho. |
| `press-inclinado-barra` — Press inclinado con barra | Propio | Respaldo a 30°: cambia toda la postura. |
| `press-banca-mancuernas` — Press banca con mancuernas | Propio | Dos mancuernas en el banco plano. |
| `press-inclinado-mancuernas` — Press inclinado con mancuernas | Propio | Respaldo a 30° y mancuernas. |
| `press-suelo-mancuernas` — Press en el suelo con mancuernas | Propio | En el suelo, con parada al tocar el codo. |
| `press-pecho-maquina` — Press de pecho en máquina | Propio | Sentado, respaldo vertical y palanca hacia delante. |
| `press-inclinado-maquina` — Press inclinado en máquina | Propio | Otra palanca y otra trayectoria (arriba y adelante). |
| `fondos-pecho` — Fondos en paralelas inclinando el torso | Propio | Paralelas, tronco inclinado y rodillas dobladas. |
| `flexiones-inclinadas` — Flexiones con las manos elevadas | Propio | Manos en un banco: otro ángulo del cuerpo. |
| `flexiones-rodillas` — Flexiones apoyando las rodillas | Propio | Rodillas en el suelo (no se pueden fijar: comprobar que no se muevan). |
| `flexiones` — Flexiones | Propio | En el suelo. |
| `flexiones-declinadas` — Flexiones con los pies elevados | Propio | Pies en una silla (banco). |
| `flexiones-arqueras` — Flexiones arqueras | Propio | Manos muy separadas, a un lado y a otro (`loop`). |
| `press-militar-barra` — Press militar con barra | Propio | De pie, la cabeza aparta la barra. |
| `press-hombro-mancuernas-sentado` — Press de hombro sentado con mancuernas | Propio | Sentado con respaldo casi vertical. |
| `press-hombro-mancuernas-pie` — Press de hombro de pie con mancuernas | Propio | De pie: piernas y raíz distintas del sentado. |
| `press-arnold` — Press Arnold | Propio | Gira las palmas mientras sube. |
| `press-hombro-maquina` — Press de hombro en máquina | Propio | Palanca hacia arriba. |
| `flexiones-pica` — Flexiones en pica | Propio | Cadera alta en V invertida. |
| `press-cerrado` — Press banca con agarre cerrado | Propio | Agarre estrecho y codos pegados: cambian los polos, no solo la barra. |
| `fondos-asistidos` — Fondos asistidos en máquina | Propio | Paralelas y una plataforma móvil (banco con `move`) bajo las rodillas. |
| `fondos-triceps` — Fondos en paralelas | Propio | Paralelas, torso vertical. |
| `fondos-banco` — Fondos entre bancos o sillas | Propio | Manos en la silla a la espalda. |
| `flexiones-cerradas-rodillas` — Flexiones cerradas apoyando las rodillas | Propio | Manos bajo los hombros, rodillas en el suelo. |
| `flexiones-diamante` — Flexiones diamante | Propio | Manos juntas bajo el pecho. |

### Tarea 8 — Tirones (16)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `remo-barra` — Remo con barra | Propio | Tronco inclinado, barra al ombligo. |
| `remo-t` — Remo en barra T | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Barra girada con un extremo en el suelo (`move` para subirla); como agarre, una barra lisa corta en las manos. |
| `remo-mancuerna-una-mano` — Remo con una mancuerna | Propio | Hecho. |
| `remo-mancuernas-inclinado` — Remo inclinado con dos mancuernas | Propio | Dos mancuernas, agarre neutro. |
| `remo-banco-inclinado` — Remo con el pecho en banco inclinado | Propio | Boca abajo en el banco inclinado. |
| `remo-polea-sentado` — Remo en polea sentado | Propio | Sentado en el suelo o banco bajo, cable al frente. |
| `remo-maquina` — Remo en máquina | Propio | Pecho contra el apoyo y palanca. |
| `jalon-pecho` — Jalón al pecho | Propio | Sentado, barra lisa con cable desde arriba. |
| `jalon-agarre-cerrado` — Jalón con agarre cerrado | Propio | Manos juntas y neutras, codos por delante. |
| `dominada-pronacion` — Dominadas | Propio | Hecho. |
| `dominada-supinacion` — Dominadas con las palmas hacia ti | Propio | Palmas hacia ti y codos por delante. |
| `dominada-negativa` — Dominadas negativas | Propio | Solo baja despacio (`loop` con la subida rápida) y con cajón. |
| `dominada-asistida` — Dominadas asistidas en máquina | Propio | Rodillas en una plataforma que sube (banco con `move`). |
| `remo-invertido` — Remo invertido bajo una barra | Propio | Barra en el soporte a la altura de la cadera, talones en el suelo. |
| `face-pull` — Face pull | Propio | Cable a la altura de la cara; dos cables hacen de cuerda. |
| `remo-menton` — Remo al mentón | Propio | Barra pegada al cuerpo, codos altos. |

### Tarea 9 — Aislamiento (57)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `aperturas-mancuernas` — Aperturas con mancuernas | Propio | Arco con codos fijos en banco plano. |
| `aperturas-polea` — Cruce de poleas | Propio | Dos cables altos. |
| `contractora-pecho` — Contractora de pecho | Difícil | La palanca de la máquina solo gira de delante atrás, no en cruz. Opción: brazos sin palanca y asas cortas en las manos, si no engaña. |
| `cruce-polea-baja` — Cruce de poleas desde abajo | Propio | Dos cables bajos, sube en arco. |
| `jalon-brazos-rectos` — Jalón con brazos rectos | Propio | Cable alto, brazos rectos. |
| `elevaciones-y-t` — Elevaciones en Y y T tumbado | Propio | Boca abajo; alterna Y y T (`loop`). |
| `pullover-mancuerna` — Pullover con mancuerna | Propio | Una mancuerna con las dos manos por detrás de la cabeza. |
| `encogimientos-barra` — Encogimientos con barra | Propio | Solo sube el omóplato (`scapula.elev`). |
| `encogimientos-mancuernas` — Encogimientos con mancuernas | Propio | Igual, con los brazos a los lados y dos mancuernas. |
| `elevaciones-laterales` — Elevaciones laterales con mancuernas | Propio | Brazos en cruz. |
| `elevaciones-laterales-polea` — Elevaciones laterales en polea | Propio | Un brazo y un cable cruzado. |
| `elevaciones-laterales-maquina` — Elevaciones laterales en máquina | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Almohadillas: barras lisas cortas unidas a `elbow_R` y `elbow_L`. |
| `pajaros-mancuernas` — Pájaros con mancuernas | Propio | Tronco muy inclinado, de pie. |
| `pajaros-banco` — Pájaros apoyado en banco inclinado | Propio | Boca abajo en el banco a 30°. |
| `contractora-inversa` — Contractora inversa | Difícil | La palanca no puede abrirse en horizontal. Opción: brazos sin palanca y asas cortas en las manos, si no engaña. |
| `pajaros-polea` — Pájaros en polea | Propio | Cables cruzados. |
| `elevaciones-frontales` — Elevaciones frontales con mancuernas | Propio | Brazos al frente. |
| `rotacion-externa-polea` — Rotación externa en polea | Propio | Codo al costado, gira el antebrazo. |
| `curl-barra` — Curl con barra | Propio | Curl de pie con barra. |
| `curl-mancuernas` — Curl con mancuernas | Propio | Base de curl martillo: brazos por ángulos, mancuernas en las manos. |
| `curl-martillo` — Curl martillo | Variante | `curl-mancuernas` con `params.angles` `forearm_R.pron` neutro (sin girar). |
| `curl-inclinado` — Curl en banco inclinado | Propio | Brazos colgando por detrás del torso. |
| `curl-concentrado` — Curl concentrado | Propio | Sentado, codo en el muslo. |
| `curl-predicador-maquina` — Curl en máquina predicador | Propio | Palanca y apoyo del brazo (pieza extra inclinada). |
| `curl-predicador-barra` — Curl predicador con barra | Propio | Banco predicador hecho con un banco inclinado. |
| `curl-polea` — Curl en polea baja | Variante | `curl-barra` con `equipment`: barra corta lisa y un cable unido a `barra.center`. |
| `curl-martillo-cuerda` — Curl martillo con cuerda | Propio | Dos cables y agarre neutro. |
| `extension-polea-barra` — Extensión de tríceps en polea con barra | Propio | Codos pegados, empuja abajo. |
| `extension-polea-cuerda` — Extensión de tríceps en polea con cuerda | Propio | Cuerda: dos cables, manos neutras que se separan. |
| `extension-sobre-cabeza-polea` — Extensión sobre la cabeza en polea | Propio | De espaldas a la polea. |
| `extension-sobre-cabeza-mancuerna` — Extensión sobre la cabeza con mancuerna | Propio | Una mancuerna con las dos manos tras la cabeza. |
| `patada-triceps` — Patada de tríceps | Propio | Tronco inclinado, un brazo. |
| `press-frances` — Press francés | Propio | Tumbado, barra a la frente. |
| `maquina-triceps` — Extensión de tríceps en máquina | Propio | Sentado, palanca. |
| `extension-cuadriceps` — Extensión de cuádriceps | Propio | Sentado, rodillo en el empeine (palanca). |
| `curl-femoral-tumbado` — Curl femoral tumbado | Propio | Boca abajo, palanca con rodillo tras los tobillos. |
| `curl-femoral-sentado` — Curl femoral sentado | Propio | Sentado, palanca. |
| `curl-femoral-pie` — Curl femoral de pie en máquina | Propio | De pie, una pierna, palanca. |
| `curl-femoral-mancuerna` — Curl femoral con mancuerna | Propio | Mancuerna sujeta entre los pies. |
| `curl-femoral-deslizante` — Curl femoral deslizando los pies | Propio | Puente y talones que se deslizan. |
| `curl-nordico` — Curl nórdico | Propio | La raíz gira alrededor de las rodillas (varios fotogramas). |
| `patada-gluteo-polea` — Patada de glúteo en polea | Propio | Cable en el tobillo. |
| `patada-gluteo-suelo` — Patada de glúteo en cuadrupedia | Propio | Cuadrupedia. |
| `maquina-abductora` — Máquina de abductores | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Sentado, con barras lisas cortas por fuera de `knee_R` y `knee_L`. |
| `abduccion-polea` — Abducción de cadera en polea | Propio | Cable en el tobillo, pierna al lado. |
| `abduccion-tumbado` — Abducción de cadera tumbado | Propio | De lado en el suelo (postura solo por ángulos). |
| `maquina-aductora` — Máquina de aductores | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Sentado, con barras lisas cortas por dentro de `knee_R` y `knee_L`. |
| `gemelos-pie-maquina` — Elevación de talones de pie en máquina | Propio | Hombreras con la palanca; escalón (banco bajo). |
| `gemelos-sentado-maquina` — Elevación de talones sentado en máquina | Propio | Sentado, rodillo sobre los muslos. |
| `gemelos-prensa` — Elevación de talones en prensa | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. La plataforma de `prensa`; solo giran los tobillos y la acompañan. |
| `gemelos-mancuernas` — Elevación de talones con mancuernas | Propio | Escalón y mancuernas a los lados. |
| `gemelos-barra` — Elevación de talones con barra | Propio | Barra a la espalda. |
| `gemelos-sentado-mancuerna` — Elevación de talones sentado con mancuerna | Propio | Sentado, mancuerna sobre el muslo. |
| `gemelos-peso-corporal` — Elevación de talones sin peso | Propio | Una mano en la pared: el brazo cambia. |
| `gemelos-una-pierna` — Elevación de talones a una pierna | Propio | Un solo pie en el escalón. |
| `curl-muneca` — Curl de muñeca | Propio | Antebrazos en los muslos, solo la muñeca. |
| `curl-muneca-inverso` — Curl de muñeca inverso | Propio | Palmas abajo: cambia el recorrido de la muñeca, no solo un ángulo fijo. |

### Tarea 10 — Core (22)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `superman` — Superman | Propio | Boca abajo; isométrico con respiración leve. |
| `sentadilla-pared` — Sentadilla isométrica en pared | Propio | Isométrico; la pared es un `FLOOR` girado. |
| `sentadilla-pared-una-pierna` — Sentadilla en pared a una pierna | Propio | Una pierna estirada. |
| `puente-mantenido` — Puente de glúteos mantenido | Propio | Isométrico arriba: otra curva de tiempo que `puente-gluteo`. |
| `crunch` — Encogimiento abdominal | Propio | Enrolla el tronco. |
| `crunch-polea` — Encogimiento en polea | Propio | De rodillas con cable alto. |
| `crunch-maquina` — Encogimiento en máquina | Propio | Sentado, palanca. |
| `elevacion-piernas-suelo` — Elevación de piernas tumbado | Propio | Tumbado. |
| `elevacion-rodillas-colgado` — Elevación de rodillas colgado | Propio | Colgado, rodillas. |
| `elevacion-piernas-colgado` — Elevación de piernas colgado | Propio | Colgado, piernas rectas. |
| `bicicleta` — Abdominal bicicleta | Propio | Alterno (`loop`, `linear`). |
| `giro-ruso` — Giro ruso | Propio | Alterno a los dos lados. |
| `dead-bug` — Dead bug | Propio | Alterno. |
| `press-pallof` — Press Pallof | Propio | Cable de lado. |
| `lenador-polea` — Leñador en polea | Propio | Diagonal con giro del tronco. |
| `plancha` — Plancha | Propio | Antebrazos en el suelo: brazos por ángulos (el codo no se puede fijar). |
| `plancha-lateral` — Plancha lateral | Propio | De lado sobre un antebrazo; por ángulos. |
| `hollow` — Hollow hold | Propio | Isométrico boca arriba. |
| `plancha-copenhague` — Plancha Copenhague | Propio | De lado con la pierna en el banco; la más delicada de cuadrar. |
| `l-sit` — L-sit en paralelas | Propio | Paralelas, piernas al frente. |
| `colgarse-barra` — Colgarse de la barra | Propio | Colgado, respiración leve. |
| `paseo-granjero` — Paseo del granjero | Propio | Andar en el sitio con dos mancuernas. |

## La tabla

```json
{"clips": [ … ],
 "exercises": {
   "curl-barra": {"clip": "curl-barra"},
   "curl-martillo": {"clip": "curl-mancuernas", "params": {"angles": {"forearm_R.pron": 80}}},
   "curl-polea": {"clip": "curl-barra", "equipment": [
     {"id": "barra", "kind": "BARBELL", "position": [0, -250, 800], "params": {"lengthMm": 1000, "plates": 0}},
     {"id": "cable", "kind": "CABLE", "position": [0, -900, 0], "attachTo": "barra.center", "params": {"heightMm": 150}}]}}}
```

(Los números del ejemplo son orientativos.)

- `equipment`: cada pieza **sustituye entera** a la del mismo `id` del clip o, si no hay ninguna, se añade.
- `params.angles`: el ángulo vale eso en **todo** el clip (se quita de los demás fotogramas). Con `mirror` basta el lado `_R`.
  Por eso `curl-mancuernas` tiene que mover los brazos **por ángulos**, con las mancuernas en las manos.
- La clave es el id del catálogo (`exercises.json`); `clip` es el id de un elemento de `clips`.
- TalkBack anuncia el nombre del ejercicio que se está viendo, aunque comparta clip o sea una variante.
- Todo clip de `clips` tiene que usarlo algún ejercicio.
- Una variante no puede **quitar** piezas: no hay `remove`. Se añadirá cuando una familia lo necesite.
- Al añadir un ejercicio, quítalo de `WITHOUT_CLIP` en `ClipCatalogTest.kt`.

## Comprobar y mirar

Desde `android/`: `./gradlew testDebugUnitTest --tests '*ClipCatalogTest'` repasa cada clip y cada variante:

- `Clip.check`: límites, manos y pies en su sitio, polos, suelo y saltos.
- Piel contra material y suelo (`skinInGear`): lo que se toca a propósito se declara en el clip,
  `"contacts": [{"piece": "banco", "body": ["hip_R", "hip_L"], "mm": 10}]` (`body` son articulaciones; `mm` 10 por
  omisión y 12 como mucho). La mano o el pie que agarra o lleva la pieza no hace falta. El cable no se mira.
- Estirado de la piel (`edgeStretch`) en 31 instantes. Con los pesos antiguos de `anatomy.bin` sale en rojo en los clips
  de muestra; no se ensancha el margen ni se recorta el recorrido para taparlo.

Desde `tools/anatomia/`: `python -I clips/hoja.py <id...>` deja un PNG por clip en `android/app/build/clip-sheets/png/`
(columnas: principio, mitad y final, o los cuatro cuartos en un `loop`; arriba de frente, abajo desde la derecha del cuerpo). **Mira todos:** la prueba no
sabe si la postura es la del ejercicio ni si la trayectoria de la barra es razonable. Lo que no quede bien vuelve a
`WITHOUT_CLIP` y se apunta en `sin-animacion.md` con el motivo.

## Lo que viene en el esqueleto (todavía no está)

- **Manos que se cierran en los agarres:** automático, sin tocar los clips. Hoy los dedos salen rectos sobre las barras.
- **Giro del pie (`ankle.rot`):** hoy, con el pie plano, la punta queda unos 18–24° más abierta que la rodilla, sea cual
  sea el polo. No lo compenses deformando la rodilla.

## Guía para escribir clips

**Archivo:** los clips van en la lista `clips` de `exercise_clips.json`. Campo desconocido, punto que no existe, ángulo fuera de límites o círculo = error que nombra el clip.
**Unidades:** mm, grados, segundos. **Mundo:** +x izquierda del cuerpo, +y espalda, +z arriba, suelo z = 0; el cuerpo mira a −y. La derecha está en x < 0.

```json
{"id":"press","nameEs":"Press de banca","loop":"pingpong","durationS":1.2,
 "equipment":[{"id":"banco","kind":"FLAT_BENCH"},{"id":"barra","kind":"BARBELL","position":[0,240,1030]}],
 "keys":[
  {"t":0,"root":{"position":[0,-240,545],"rotationDeg":[-90,0,0]},
   "angles":{"wrist_L.flex":-40,"wrist_R.flex":-40},
   "ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-0.8,-0.5,-0.8]},
         {"limb":"foot_R","target":"world:-230,-600,0"}]},
  {"t":1.2,"move":{"barra":{"position":[0,175,702]}}}]}
```

**Tiempo.** `pingpong`: `durationS` es solo la ida. `loop`: vuelve al primer fotograma interpolando; si hay uno en t = `durationS` tiene que ser igual al primero, también en `pole`, `dir` y `fingers`.

**Suavizado.** `ease` dice cómo pasa el tiempo **para todo el clip** entre este fotograma y el siguiente: `smooth` (arranca y frena; por defecto), `linear`, `in` (solo arranca despacio), `out` (solo frena). Un valor que no nombra el fotograma de en medio lo cruza al mismo paso que lo demás.
- `smooth` + `smooth` **se para** en el fotograma de en medio. Úsalo solo si quieres una pausa.
- Para pasar de largo: `in` y después `out` (con más fotogramas, `linear` en los de en medio).
- En un `loop` que no para nunca (bicicleta, andar), `linear` en todos.

**Simetría.** Con `"mirror": true` en el clip escribe solo el lado derecho:
```json
{"id":"press","nameEs":"Press","durationS":1.2,"mirror":true, …
 "angles":{"wrist_R.flex":-40},
 "ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-0.8,-0.5,-0.8]}]}
```
- Los ángulos pasan a `_L` con el mismo signo. En `world:`, `pole`, `dir` y `fingers` se cambia el signo de la x. `barra.grip_R` pasa a `barra.grip_L`, y `cajon_R.top` a `cajon_L.top` si existe esa pieza.
- Lo que escribas de la izquierda manda **en todo el clip**: un ángulo o un miembro `_L` que salga en cualquier fotograma ya no se copia en ninguno.
- El tronco y el material no se reflejan: pon tú las dos mancuernas.
- Da error: un `_L` sin pareja a la derecha, un punto sin pareja (`barra.center`: escribe tú `hand_L`), la raíz fuera de x = 0 o girada hacia un lado con miembros fijados, y una pieza en `hand_R` sin otra igual en `hand_L`.
- Si fijas tú la mano izquierda, el error «no pinta nada» puede venir de un ángulo copiado: escribe entonces los dos lados.

**Raíz.** `position` = punto medio de las caderas. De pie: z ≈ 881 (es el valor por defecto). Tumbado: z = superficie + 105. `rotationDeg` = x, luego y, luego z, ejes fijos: x = −90 boca arriba con la cabeza hacia +y; x = 90 boca abajo con la cabeza hacia −y; x = 30 inclinado hacia delante; z = 90 mira a su izquierda.

**Ángulos** (`"articulación.eje"`, 0 = de pie, brazos colgando, palmas al frente; el mismo signo en los dos lados):

| Articulación | Positivo | Límites |
|---|---|---|
| `lumbar` | flex adelante, abd a la derecha, rot a la izquierda | −15/50, ±20, ±10 |
| `thoracic` | igual | −15/30, ±20, ±35 |
| `neck` | igual | ±45, ±45, ±60 |
| `scapula_X` | elev, retr (juntar), uprot (arriba) | −15/30, −25/20, −10/60 |
| `shoulder_X` | flex, abd, rot externa | −60/180, −45/180, −70/90 |
| `elbow_X`, `knee_X` | flex | 0/150 |
| `forearm_X` | pron (0 = palma al frente) | 0/160 |
| `wrist_X` | flex (− = extensión), abd radial | −90/80, −30/20 |
| `hip_X` | flex, abd, rot externa | −30/125, −30/45, ±45 |
| `ankle_X` | flex = de puntillas, inv | −20/50, −15/35 |
| `toes_X` | flex (− = doblados al apoyar la bola) | −60/40 |

El omóplato no lo mueve la IK: ponle `uprot` ≈ un tercio de lo que sube el brazo (55–60 colgado de una barra).

**Fijar (`ik`)**, `limb` = `hand_L/R`, `foot_L/R`. No des los ángulos de hombro, codo, cadera ni rodilla de un miembro fijado.
- `target`: `world:x,y,z`, `pieza.punto` o `free` (suelta).
- `pole`: dirección **del mundo** hacia donde sale el codo o la rodilla. Sin él: codo abajo-atrás-fuera del tronco, rodilla adelante de la pelvis (giran con el cuerpo).
- `contact`: mano `grip` (centro de la barra), `palm`, `wrist`; pie `sole` (bajo el tobillo), `heel`, `ball`, `ankle`.
- `orient`: mano `over` (pulgar según el eje del punto), `under` (al revés), `flat` (palma contra la superficie), `none` (manda `forearm.pron` y `wrist`); pie `flat` o `none`. Por defecto según el punto; con `world:`, la mano es `none` y el pie `flat`.
- `dir`: hacia dónde apunta el pulgar, o la normal de la superficie, si el punto no lo da. Agarre neutro: `[0,-1,0]`. `fingers`: dedos de una mano `flat`.
- Con `over`/`under`, `wrist.flex` se sigue dando (−40 en un press).

**Material.** `position` y `rotationDeg` lo colocan; `move` lo anima. Barra a dos manos: anima la barra y fija las dos manos a ella. Mancuerna: `attachTo: "hand_R"` sin posición, y la mano a `world:` con `orient: over` y `dir`. Barra a la espalda: `attachTo: "thoracic"`, `position` ≈ `[0,130,255]`. Pegado a una mano, los ejes son los de la mano **con el brazo colgando y la palma al frente**: en pronación su x se da la vuelta. Una mano no puede agarrarse a algo que cuelga de ella.

| Tipo (origen) | Puntos | Parámetros |
|---|---|---|
| `BARBELL` (centro) | `center`, `grip_L/R`, `end_L/R` | `lengthMm` 2200, `gripMm` 400, `plateMm` 450, `plates` 1 (0 y menos de 1500 mm = barra lisa) |
| `EZ_BAR` (centro) | `center`, `grip_L/R` | `plateMm` 250, `plates` 1 |
| `DUMBBELL` (mango) | `grip`, `end_L/R` | `headMm` 130 |
| `KETTLEBELL` (asa) | `grip`, `horn_L/R`, `bottom` | `ballMm` 200 |
| `FLAT_BENCH` (suelo) | `top`, `head` (+y), `foot` (−y), `side_L/R`, `edge_L/R` | `heightMm` 440, `lengthMm` 1200 |
| `INCLINE_BENCH` (suelo, bajo la unión) | `seat`, `back_low/mid/high`, `top` | `heightMm` 440, `backDeg` 45 |
| `RACK` (suelo) | `hook`, `hook_L/R` | `hookMm` 1400, `heightMm` 2200 |
| `PULLUP_BAR` (suelo) | `center`, `grip_L/R` | `heightMm` 2300, `gripMm` 300 |
| `DIP_BARS` (suelo) | `grip_L/R` | `heightMm` 1250, `widthMm` 550 |
| `CABLE` (suelo, bajo la polea) | `pulley` | `heightMm` 2000, `handle` 1; `attachTo` = dónde acaba el cable: mano o `barra.center` |
| `MACHINE` (como el inclinable) | `seat`, `back_low/mid/high`, `top`, `lever`, `lever_L/R` | `heightMm` 450, `backDeg` 80, `pivotYMm` −420, `pivotZMm` 440, `leverMm` 350, `gripMm` 200, `pad` 1, `leverDeg` 0 (animable con `move`: + = adelante y arriba) |
| `FLOOR` (centro) | `center` | `widthMm`, `lengthMm` 2400 |

En los agarres `over`, los pulgares van hacia el centro (en paralelas, hacia −y).

**Consejos aprendidos con los clips de prueba**
- Pasa siempre `check(skeleton)`: dice el momento, el miembro y los milímetros o grados. Avisa de más de 2 mm sin llegar, mano a más de 20° o pie a más de 5° de lo pedido, codo o rodilla a más de 45° del polo, más de 6° de giro en 1/120 s, pie o material a más de 5 mm bajo el suelo y el resto del cuerpo a más de 25 mm. Mientras un miembro se suelta o se fija (`free` en uno de los dos fotogramas) no se le pide que llegue.
- **Hombro con la abducción cerca de 90° (84–96°):** ahí flexión y rotación hacen casi lo mismo y la IK puede quedarse corta alguna vez (3 de cada 6 000 posturas). Si `check` lo dice, mueve el objetivo o la raíz 10–20 mm o cambia un poco el polo.
- Piernas rectas (plancha, flexión): fija `ankle`, no `ball`; con la bola hay dos soluciones y suele salir la rodilla doblada.
- Sentadilla honda: el tobillo solo da 20°; añade un fotograma intermedio con la cadera ya atrás o los pies se hunden.
- Si el brazo casi no llega, acerca el objetivo 10–20 mm: del todo estirado, el codo se mueve muy deprisa.
- Si `check` avisa del polo o de un salto, cambia el polo antes que el objetivo; evita el brazo justo de lado a 90° sin `uprot`.

**Además**
- `"view": {"yawDeg": -125, "pitchDeg": 10}` es desde dónde se mira al empezar (0 de frente, −90 lado derecho, ±180 por
  detrás; por omisión −35 y 8). Elígela para que el material no tape lo que trabaja: con barra olímpica, tres cuartos.
- Si el nombre del clip es de un ejercicio, `nameEs` es el del catálogo.
- Los pasos de cada ejercicio (`exercise_info.json`) mandan en agarre, postura y ángulos. Los de sacar y dejar la barra
  quedan fuera del bucle.
- Hombro arriba: 180° en total contando la escápula; retracción de escápula 15 como mucho.
- Isométricos: una postura con respiración leve (`thoracic.flex` un par de grados).
