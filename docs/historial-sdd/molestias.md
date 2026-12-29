# Entrenamiento adaptado a molestias (versión 2.9): decisiones

Resumen del registro vivo `.superpowers/sdd/2026-12-29-molestias/progress.md` (en la copia `wt-biblioteca`, no versionado: ahí están los informes, revisiones y capturas; no lo borres). Diseño aprobado por el usuario en `specs/2026-12-29-molestias-design.md`.

**Decidido por el usuario:** solo rutinas nuevas; con «un poco», variantes suaves; el peso se sube solo si no molesta; un revisor por tarea.

Lo demás lo decidió Claude por su cuenta, con lo que cuesta deshacerlo si estaba mal.

## Lo que ve el usuario

| Decisión | Coste si estaba mal |
|---|---|
| La ficha añade «Si te molesta un poco el hombro: …» a los 16 ejercicios con versión suave: alguna indicación normal decía lo contrario | quitar unas líneas |
| La lista dice «Suave para hombro si usas poco peso», y «si no fuerzas» en los de peso corporal: añadido a mano entra con peso normal | una frase |
| «Más volumen» no sube los ejercicios adaptados; a mano sí se puede | quitar una condición |
| Cambiar uno adaptado a mitad de entreno por otro suave mantiene lo adaptado; por uno normal, vuelve al rango normal; deshacerlo recupera la versión suave | unas líneas |
| «Menos a propósito por tu molestia» sale cuando sin molestias habría más series, también con «bastante» | unas líneas |
| Con la zona lumbar: «Hemos suavizado los ejercicios que cargan…» | una frase |
| Si la rutina no lleva suaves de esa zona: «Hemos cambiado los ejercicios… por otros» | una frase |
| Al completar un ejercicio sin peso ni lastre no se propone una variante más difícil | unos minutos |
| Ejercicio a medias y adaptado: «intenta…, mientras no moleste» | una frase |
| Letra al 200 %: «Siguiente» baja de línea y la hora del cronómetro flotante se encoge (no se había pedido) | revertir un commit |

## Por dentro

| Decisión | Coste si estaba mal |
|---|---|
| A igual puntuación se elige el ejercicio normal antes que el suave | unos minutos; cambiarían algunas rutinas |
| Lo adaptado no se guarda en el entreno: se deduce de la rutina de origen. Si se borra la rutina a medias, se pierde la etiqueta y el trato suave | tocar la base de datos |
| El entreno en curso también se actualiza al cambiar la rutina | una línea |
| Segunda corrección tras la revisión final (deshacer un cambio), hecha por el controlador y repasada por el mismo revisor | revertir un commit |

## Añadido después del cierre (2026-12-30)

**Decidido por el usuario:** sin peso muerto con molestia de rodilla, y los textos de `pendientes.md` §5.

| Decisión de Claude | Coste si estaba mal |
|---|---|
| Con «un poco» de rodilla el peso muerto también sale fuera: no tiene versión suave, como la sentadilla con barra | darle una versión suave |
| El tope de series suaves de rodilla cuenta ahora las del peso muerto: puede subir algo en las rutinas que lo llevarían sin molestias | una condición |
| El remo al mentón tampoco se sugiere como sustituto; sí está en el catálogo entero | una línea |
| El remo invertido no habla de cierres: usa la barra vacía y fija | una frase |

## Fallo al cerrar

El primer APK final se cerraba al abrir: le faltaba la base de datos generada, por la memoria de compilación de esa carpeta. Lo descubrió la prueba de actualizar desde la 2.8. Se regeneró y se repitió la prueba; el cuidado que hay que tener está en `docs/ESTADO.md` §4i.

## Límites aceptados

- Un sustituto suave que además carga otra zona molesta no se etiqueta por esa segunda zona.
- Si a mano se dejan en la misma rutina el mismo ejercicio en normal y adaptado con idéntico rango, puede salir sin etiqueta.
- El desempate normal/suave no tiene prueba propia.
