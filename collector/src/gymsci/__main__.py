"""Línea de comandos: python -m gymsci run --state state.db --out site"""

import argparse
import logging
import os
import sys
from datetime import datetime, timezone
from pathlib import Path

import requests

from gymsci import pipeline
from gymsci.db import Store
from gymsci.gemini import DEFAULT_MODELS, GeminiClient


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="gymsci")
    commands = parser.add_subparsers(dest="command", required=True)
    run = commands.add_parser("run", help="recopila, resume y publica")
    run.add_argument("--state", required=True, type=Path)
    run.add_argument("--out", required=True, type=Path)
    args = parser.parse_args(argv)

    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(message)s", stream=sys.stdout)
    session = requests.Session()
    store = None
    try:
        key = os.environ.get("GEMINI_API_KEY")
        gemini = None
        if key:
            gemini = GeminiClient(
                session, key,
                model=os.environ.get("GEMINI_MODEL") or DEFAULT_MODELS,
                max_calls=int(os.environ.get("GEMINI_MAX_CALLS") or 500))
        store = Store(args.state)
        report = pipeline.run(store, session, args.out, datetime.now(timezone.utc),
                              os.environ.get("OPENALEX_API_KEY") or None, gemini)
    except Exception as error:  # se informa sin volcar peticiones, que llevan claves
        print(f"ERROR: {type(error).__name__}: {error}", file=sys.stderr)
        return 1
    finally:
        if store:
            store.close()
    print(f"nuevos={report.new} enriquecidos={report.enriched} resumidos={report.summarized} "
          f"comparados={report.compared} versión={report.version}")
    for warning in report.warnings:
        print(f"::warning::{warning}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
