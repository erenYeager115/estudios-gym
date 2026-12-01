#!/usr/bin/env bash
# Guarda y recupera el estado (state.db) como adjunto de la release "state".
# Uso: state.sh restore|save     (requiere gh, GH_TOKEN y GITHUB_REPOSITORY)
#
# Cada guardado añade un fichero con fecha y solo después borra los antiguos,
# de modo que un fallo nunca deja sin copia anterior.
set -euo pipefail

TAG=state
KEEP=3
: "${GITHUB_REPOSITORY:?falta GITHUB_REPOSITORY}"

# Deja en ASSETS los ficheros de estado, del más antiguo al más reciente.
# Devuelve 3 si la release no existe; cualquier otro error termina el script.
list_assets() {
  local errors out
  errors=$(mktemp)
  if out=$(gh api "repos/$GITHUB_REPOSITORY/releases/tags/$TAG" --jq '.assets[].name' 2>"$errors"); then
    ASSETS=$(printf '%s\n' "$out" | tr -d '\r' | grep -E '^state-.*\.db\.gz$' | sort || true)
    rm -f "$errors"
    return 0
  fi
  if grep -q 'HTTP 404' "$errors"; then
    rm -f "$errors"
    return 3
  fi
  echo "no se pudo consultar la release de estado:" >&2
  cat "$errors" >&2
  exit 1
}

restore() {
  local found=0 latest
  list_assets || found=$?
  if [ "$found" -eq 3 ]; then
    echo "no existe la release de estado: se empieza vacío"
    return 0
  fi
  latest=$(printf '%s\n' "$ASSETS" | tail -n 1)
  if [ -z "$latest" ]; then
    echo "la release de estado existe pero no tiene ningún fichero; revísala a mano" >&2
    exit 1
  fi
  rm -f state.db.gz state.db.tmp
  gh release download "$TAG" --pattern "$latest" --output state.db.gz --clobber
  gunzip -c state.db.gz > state.db.tmp || { rm -f state.db.tmp; echo "estado dañado" >&2; exit 1; }
  mv state.db.tmp state.db
  rm -f state.db.gz
  echo "estado recuperado de $latest"
}

save() {
  [ -f state.db ] || { echo "no hay state.db que guardar" >&2; exit 1; }
  local file found=0
  "${PYTHON:-python}" "$(dirname "$0")/check_state.py" state.db ||
    { echo "state.db está dañado: no se guarda; se conserva la copia anterior" >&2; exit 1; }
  file="state-$(date -u +%Y%m%dT%H%M%SZ).db.gz"
  gzip -c state.db > "$file"
  list_assets || found=$?
  if [ "$found" -eq 3 ]; then
    gh release create "$TAG" "$file" --title "Estado del recopilador" \
      --notes "Fichero interno. No borrar." --latest=false
  else
    gh release upload "$TAG" "$file"
    # Con el nuevo ya subido, se conservan los KEEP-1 anteriores más recientes.
    printf '%s\n' "$ASSETS" | grep -v -x "$file" | head -n "-$((KEEP - 1))" | while read -r old; do
      [ -n "$old" ] && gh release delete-asset "$TAG" "$old" --yes
    done
  fi
  rm -f "$file"
  echo "estado guardado en $file"
}

case "${1:-}" in
  restore) restore ;;
  save) save ;;
  *) echo "uso: state.sh restore|save" >&2; exit 2 ;;
esac
