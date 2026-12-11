"""Convierte los dibujos de react-native-body-highlighter (MIT) en los assets de la app.

Uso:  python -I convertir.py <carpeta-con-los-.ts> <carpeta-assets>

Los .ts solo se leen como texto. La carpeta de entrada debe traer bodyFront.ts, bodyBack.ts,
bodyFemaleFront.ts, bodyFemaleBack.ts y LICENSE. Escribe body_male.json, body_female.json
y la copia de la licencia en licenses/.
"""

import json
import re
import sys
from pathlib import Path

FIGURES = {
    "body_male.json": {"front": "bodyFront.ts", "back": "bodyBack.ts"},
    "body_female.json": {"front": "bodyFemaleFront.ts", "back": "bodyFemaleBack.ts"},
}

# Cuántos números lleva cada orden de una ruta SVG.
ARGS = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "T": 2, "A": 7, "Z": 0}
NUMBER = re.compile(r"[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?")
SEPARATORS = re.compile(r"[\s,]*")


def normalize(path):
    """La misma ruta con todo separado por espacios, incluidas las banderas pegadas de los arcos."""
    tokens = []
    command = None
    count = 0
    pos = SEPARATORS.match(path).end()
    while pos < len(path):
        if path[pos].upper() in ARGS:
            if command and count_is_wrong(command, count):
                raise ValueError(f"faltan números antes de la posición {pos}: {path}")
            command, count = path[pos], 0
            tokens.append(command)
            pos += 1
        else:
            if command is None or command.upper() == "Z":
                raise ValueError(f"número suelto en la posición {pos}: {path}")
            if command.upper() == "A" and count % 7 in (3, 4):
                # Las banderas son una sola cifra y pueden ir pegadas a lo que sigue.
                if path[pos] not in "01":
                    raise ValueError(f"bandera de arco rara en la posición {pos}: {path}")
                token = path[pos]
            else:
                match = NUMBER.match(path, pos)
                if not match:
                    raise ValueError(f"no se entiende la posición {pos}: {path}")
                token = match.group()
            tokens.append(token)
            count += 1
            pos += len(token)
        pos = SEPARATORS.match(path, pos).end()
    if not command or count_is_wrong(command, count):
        raise ValueError(f"ruta incompleta: {path}")
    return " ".join(tokens)


def count_is_wrong(command, count):
    needed = ARGS[command.upper()]
    if needed == 0:
        return count != 0
    return count == 0 or count % needed != 0


def parts(source):
    """Cada parte del cuerpo: su slug y las rutas de left, right y common."""
    chunks = re.split(r'\bslug:\s*"([a-z-]+)"', source)
    result = []
    for slug, body in zip(chunks[1::2], chunks[2::2]):
        paths = [
            normalize(d)
            for block in re.findall(r"\b(?:left|right|common):\s*\[(.*?)\]", body, re.S)
            for d in re.findall(r'"([^"]*)"', block)
        ]
        if not paths:
            raise ValueError(f"la parte {slug} no tiene rutas")
        result.append({"slug": slug, "paths": paths})
    if not result:
        raise ValueError("no se ha encontrado ninguna parte")
    return result


def main(source_dir, assets_dir):
    source, assets = Path(source_dir), Path(assets_dir)
    for name, sides in FIGURES.items():
        figure = {side: parts((source / file).read_text(encoding="utf-8")) for side, file in sides.items()}
        text = json.dumps(figure, separators=(",", ":"))
        (assets / name).write_text(text + "\n", encoding="utf-8", newline="\n")
        print(name, {side: len(items) for side, items in figure.items()})
    licenses = assets / "licenses"
    licenses.mkdir(exist_ok=True)
    (licenses / "react-native-body-highlighter.txt").write_bytes((source / "LICENSE").read_bytes())


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
