# Dos aspectos del cuerpo: «Animación» y «Anatomía» (diseño)

> **Nombres (petición del usuario, 2026-12-24).** Los dos aspectos se llaman **«Animación»** (el muñeco con piel) y **«Anatomía»** (los músculos), en ese orden. «Anatomía» es también el nombre de una pantalla: aquí «el aspecto Anatomía» es la forma de ver el cuerpo y «la pantalla Anatomía», la sección de la app. Los identificadores internos (`bodyLook`, `SKIN`, `MUSCLES`) no cambian.

## 1. Qué quiere el usuario (sus palabras, 2026-12-23)

- «con dos aspectos me refiero que que tenga piel y no se vea solo la parte muscular […] que se puedan alternar».
- «el color del muñeco propondria un F3712B o similares, por lo demas detalles no tengo peticiones mas alla de que se vea estetico».
- «craneo lo que quiero es que parezca cartoon, parecido al de la imagen pero que se diferencie, probablemente tendria que ser en los ojos». Eligió: «los ovalados estan bien, quiza un poco mas redondeados».
- Tras ver el prototipo: «lo veo bien pero el grosor de los brazos un poco desproporcionado» y «quiza el personaje tendria que tener un poco mas de brazo, aparte de la desproporcion que has dicho».

## 2. Qué se hace

1. **Piel:** una malla lisa de cuerpo entero, naranja `#F3712B`, pantalón corto oscuro, cabeza lisa con dos ojos ovalados blancos sin pupila. Se mueve con el mismo esqueleto y las mismas animaciones.
2. **Un botón «Animación / Anatomía»** en las animaciones de los ejercicios y en la pantalla Anatomía. La app recuerda la última elección.
3. **La misma cabeza en el aspecto Anatomía,** en tono hueso, en lugar del cráneo y la mandíbula realistas, en la pantalla Anatomía y en las animaciones de los ejercicios (la ficha de un músculo y «Qué hace» conservan el cráneo real).
4. **Las comprobaciones de las animaciones miran también la piel:** contacto con el material, brazos que se meten en el cuerpo y estiramiento.

**Fuera:** elegir color, otros cuerpos u otras proporciones, ropa, caras con gestos.

## 3. Decisiones de Claude (propuestas; el usuario puede cambiarlas)

| Decisión | Por qué | Si está mal |
|---|---|---|
| Archivo aparte, `skin.bin`, con el mismo envase que `anatomy.bin` y una sola pieza | No toca el orden de piezas, los colores ni los identificadores de los músculos, y solo se carga si se usa | Unirlos: una mañana |
| Al abrir por primera vez, el aspecto Anatomía | En la biblioteca se resaltan los músculos que trabajan, y con la piel no se ven | Una constante |
| En el aspecto Animación, tocar el cuerpo en la pantalla Anatomía elige el músculo que hay debajo y pasa al aspecto Anatomía | Sin esto el toque no haría nada | Un `if` |
| La ficha de un músculo y «Qué hace» se quedan siempre en el aspecto Anatomía, con el cráneo real | Tratan de un músculo concreto, y la cabeza de dibujo tapa dónde se agarra | Añadir el botón; quitar `head = null` |
| Sin resaltado de músculos sobre la piel | Pide otra malla de zonas; se puede añadir más adelante | Tarea aparte |
| La piel lleva la línea de contorno exterior, sin líneas interiores | Mismo estilo de dibujo que el aspecto Anatomía | Una constante |
| Colores por la posición en reposo (ojos y pantalón), sin textura | Bordes nítidos a cualquier distancia y sin archivos nuevos | Pasar a textura |

## 4. Límites

- `skin.bin` de 1 MB como mucho; APK, no más de 1,2 MB sobre la 2.6.
- Con la piel no se dibujan los músculos ni los huesos de debajo: menos triángulos que en el aspecto Anatomía.
- La piel no se mete en el material más de lo que ya se admite a los músculos (8 mm en las manos; en bancos y asientos, el tope de `skinInGear`). Si un ejercicio aprobado no lo cumple, se afina la piel antes que mover la animación.
- Nada nuevo sale del móvil; la preferencia se guarda con los demás ajustes.
