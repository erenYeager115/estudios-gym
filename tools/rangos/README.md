# Tabla de referencia de fuerza

`generar.py` crea `android/app/src/main/assets/rank_standards.json`, la tabla con la que la app
calcula percentiles de sentadilla, press banca y peso muerto por sexo, edad y peso corporal.

## De dónde salen los datos

`openipf-latest.zip` (federaciones IPF, unos 66 MB), del proyecto OpenPowerlifting:
https://openpowerlifting.gitlab.io/opl-csv/files/openipf-latest.zip (https://www.openpowerlifting.org).

Los datos son de **dominio público**; la app cita la fuente como atribución.
El zip y el CSV no se guardan en el repositorio.

## Cómo regenerarla

Desde la raíz del repositorio (Python 3, sin dependencias):

```bash
python -I tools/rangos/generar.py <ruta-al-zip> android/app/src/main/assets/rank_standards.json
```

El script lee el CSV desde dentro del zip, sin extraerlo. Después, ejecutar las pruebas:

```bash
cd android && ./gradlew testDebugUnitTest
```

## Qué marcas entran

- Sin equipamiento (`Raw`), con control antidopaje (`Tested`), sexo `M` o `F`, sin descalificación
  por dopaje (`Place` distinto de `DD`), con peso corporal y edad.
- Una por persona y levantamiento: la mejor, con el peso y la edad de ese día.
- Tramos de edad: menos de 24, 24-39, 40-49 y 50 o más.
- Anclas de peso corporal; las que tienen menos de 200 marcas se omiten.

## El supuesto del ajuste

Los datos son de competidores, no de la gente que entrena en un gimnasio. Para pasar de unos a
otros se **supone** que la fuerza de quien entrena sigue una distribución log-normal en la que:

- la **mediana de los competidores es el percentil 95**, y
- el **percentil 95 de los competidores es el percentil 99,7**.

Además, las medianas de **sentadilla se multiplican por 0,84** y las de **peso muerto por 0,85**
(`GYM_SCALE`): quien entrena los trabaja bastante menos que un competidor, y sin la rebaja casi
todo el mundo saldría flojo de piernas.

Nada de esto está medido: son suposiciones. Control de cordura: para un hombre de 24-39 años y 80 kg, la
mediana en press banca debe quedar entre 65 y 90 kg, la de sentadilla entre 100 y 115 kg y la de
peso muerto entre 125 y 140 kg (hay pruebas que lo comprueban). Si no se
cumple, no se toca el modelo sin revisarlo antes.
