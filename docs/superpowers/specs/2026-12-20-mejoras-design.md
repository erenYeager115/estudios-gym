# Diseño · Mejoras nocturnas: arreglos pendientes, ajustes de entreno y herramientas

Fecha: 2026-12-20. Estado: **hecho por delegación del usuario** («si has terminado busca errores, busca mejoras o incrementa cosas como las opciones de personalización de la app o cosas que creas que falten»), sin aprobación previa porque estaba dormido. Todo va en la rama **`feat/mejoras`** (sale de `feat/entreno2`, tras su revisión final) para que el usuario elija qué se queda. Versión prevista: 2.5.

Lo marcado **(propuesta)** lo decide Claude; el usuario puede quitarlo entero o por partes (cada bloque va en commits separados).

## 1. Por qué

El usuario quiere que la app siga mejorando mientras duerme: corregir errores, completar lo que falte y dar más opciones de personalización. Restricciones de siempre: nada de estética (colores, tipografías, iconos: ronda final), gratis y sin red, solo kg y coma decimal, no tocar sus datos, no animar a cargar más.

## 2. Qué entra **(propuesta)**

### A. Arreglos pendientes (de los historiales de las fases 1–4 y del bloque 1)
- Guardar un entreno no se puede cancelar a medias al pulsar «atrás» (el guardado va en `NonCancellable`).
- Si falla el cálculo del rango, la tarjeta no dice «sin clasificar» como si fuera un dato: dice que no se pudo calcular.
- Ejercicios retirados del catálogo no salen en «Por ejercicio» sin gráfica.
- La edad del perfil avanza sola (se guarda la fecha de la respuesta y se suman los años).
- «Faltan N entrenos» cuenta el historial anterior al periodo.
- Textos de percentil: «unas 1 de cada 10» y Élite.
- Quien eligió tabla de comparación puede cambiarla después.
- Los menores del bloque 1 que la revisión final deje para después, si son baratos.

### B. Ajustes de entreno (personalización)
Nueva sección **Ajustes › Entreno**:
- **Descanso por defecto** para ejercicios nuevos (60–300 s) y **empezar el descanso solo** al marcar una serie (sí/no).
- **Aviso al acabar el descanso**: vibración (sí/no) y sonido (sí/no).
- **Mantener la pantalla encendida** durante el entreno (sí/no).
- **Mostrar sugerencias** de peso y repeticiones (sí/no; si no, la serie sale vacía o con el peso previsto).
- **Disco más pequeño** disponible (0,5 / 1 / 1,25 / 2,5 kg): las sugerencias de barra se redondean a lo que se puede cargar.
- **Aviso de entreno olvidado** a partir de 2 / 3 / 4 / 6 horas.
- **Primer día de la semana** para las estadísticas (lunes / domingo).
Se guardan en el móvil (DataStore o SharedPreferences ya presentes; sin librería nueva si no está) y entran en la exportación.

### C. Notas
- Una **nota de texto** por entreno y por ejercicio dentro del entreno («me molestó el hombro», «agarre cerrado»), visible en el historial y en el resumen. (El texto libre solo estaba prohibido en el cuestionario.) Requiere Room 4 → 5 (columnas `note` nulas), migración probada.

### D. Herramientas del gimnasio
- **Calculadora de discos**: peso objetivo → discos por lado (barra de 20 kg por defecto, configurable 10/15/20 kg; discos disponibles configurables).
- **Calculadora de porcentajes**: a partir del 1RM estimado de un ejercicio (o uno escrito), tabla de 50 %–95 %; con el texto de siempre de que es una estimación y que no hace falta probar el máximo.
- **Mis récords**: lista de mejores marcas por ejercicio (1RM estimado, más repeticiones, mejor tiempo) con su fecha.

## 3. Qué no entra
Tema oscuro y cualquier cambio visual (ronda estética); notificaciones de recordatorio; superseries; nube.

## 4. Datos
Room 4 → 5 solo para las notas (columnas nulas). Ajustes en preferencias locales. Copia de seguridad formato 4 con notas y ajustes; las anteriores se siguen importando.

## 5. Pruebas
Unitarias para cada cálculo (discos, porcentajes, redondeo, edad, «faltan N»), migración 4 → 5 con datos y la ruta 1 → 5, y comprobación en el emulador. Nunca en el móvil real.
