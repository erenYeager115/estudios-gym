"""Comprueba que state.db está entero antes de guardarlo (abrirlo recupera un corte a medias)."""

import sqlite3
import sys

database = sqlite3.connect(sys.argv[1])
try:
    healthy = database.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
    database.execute("SELECT count(*) FROM studies")
finally:
    database.close()
sys.exit(0 if healthy else 1)
