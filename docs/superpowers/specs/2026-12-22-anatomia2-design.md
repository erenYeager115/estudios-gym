# Resto del bloque 3 (Anatomía): diseño

**Estado: aprobado por el usuario el 2026-12-22.** Escrito por Claude la noche del 2026-12-22 con su permiso de seguir con los bloques siguientes. Petición original en `docs/revision-1-peticion.md`.

## 1. Qué falta de lo que pidió

| Petición | Dónde se hace |
|---|---|
| Cuerpo más bonito, oblicuos, esqueleto, quitar «ocultar esqueleto» | Hecho en la base común (2.6), a falta de que lo vea |
| **Zoom localizado** («directamente al bíceps») | Aquí |
| **Origen e inserción más estructurados** | Aquí |
| **Meterse dentro de la animación** y girarla | Aquí |
| Buscador en la pestaña Ejercicios y ficha sin pesos | Biblioteca (bloque 2) |

## 2. Aproximaciones para el zoom

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Pellizco hacia donde están los dedos + botón «Acercar» (propuesta)** | El pellizco acerca al punto que hay entre los dedos; al elegir un músculo aparece «Acercar» | Rápido y exacto; funciona sin precisión al pellizcar | Un botón más en la tarjeta de abajo |
| B. Acercar solo al tocar | Tocar un músculo acerca siempre | Cero botones | Marea al explorar; hay que alejarse cada vez |
| C. Solo desplazar con dos dedos | Se añade arrastre con dos dedos | Simple | Hay que encontrar el músculo a mano |

## 3. Diseño

### 3.1 Zoom localizado
- El pellizco mantiene bajo los dedos el punto que se está mirando. Arrastrar con dos dedos desplaza.
- Con un músculo elegido, botón **«Acercar»**: la cámara va con suavidad (≈ 400 ms) hasta encuadrarlo desde su lado visible. Pasa a **«Ver entero»** para volver. Doble toque: vista inicial, como hoy.
- El centro no puede salirse del cuerpo. La distancia mínima baja lo justo para que un músculo pequeño llene la vista, sin meterse dentro de la malla. Girar sigue dando vueltas alrededor del músculo acercado.
- Con las animaciones del sistema desactivadas, el cambio es inmediato. Un toque durante el movimiento lo para donde está.
- Los músculos con dos lados se encuadran por el lado que se tocó.

### 3.2 Origen e inserción
- En la pestaña Músculo, dos bloques con título, color y una línea que explica la palabra: **Origen** «El extremo que suele quedarse quieto» e **Inserción** «El extremo que suele moverse».
- Dentro, una fila por zona: **hueso** en negrita y **parte del hueso** debajo. Si el músculo tiene varias porciones, agrupadas por porción.
- **Tocar una fila** acerca el 3D a esa zona y la hace destacar; volver a tocarla deshace. También se puede tocar la zona teñida en el 3D y se marca su fila.
- Los datos salen de `anatomy_zones.json`: `labelEs` se separa en `boneEs`, `partEs` y, si hay, `headEs`, sin cambiar el contenido anatómico. Una prueba vigila que no se pierda ninguna de las 73 zonas.

### 3.3 Dentro de la animación
- Cada tarjeta de «Qué hace» se abre a **pantalla completa** al tocarla (con un icono que lo indica): giro con un dedo, acercar con dos, pausa, velocidad normal y lenta, y deslizador para llevar el movimiento a mano.
- Conserva el ángulo y el instante al girar el móvil y al volver. El resto de tarjetas se detiene mientras tanto: un solo 3D vivo.
- Reutiliza la pantalla de animaciones de la base común.

## 4. Fuera de alcance
Fibras dibujadas, cortes, etiquetas flotantes sobre el 3D, cambio de textos anatómicos.

## 5. Criterios de éxito
1. Desde el cuerpo entero, el bíceps llena la vista con dos toques.
2. Pellizcar sobre un músculo lo deja bajo los dedos (prueba de la cámara, error < 2 % de la vista).
3. Las 73 zonas aparecen con hueso y parte, y cada fila acerca a su zona.
4. Cada movimiento se puede abrir, girar, parar y mover a mano.
5. Pruebas en verde, sin fugas de memoria al abrir y cerrar.

## 6. Decisiones de Claude, a revisar por el usuario
- Zoom con pellizco dirigido y botón «Acercar», sin acercamiento automático al tocar.
- Separar cada zona en hueso y parte; el contenido no cambia.
- Pantalla completa para girar las animaciones, en vez de girarlas dentro de la tarjeta (chocaría con el desplazamiento de la lista).
- Versión 2.8 en `feat/anatomia2`, que sale de `feat/biblioteca`.
