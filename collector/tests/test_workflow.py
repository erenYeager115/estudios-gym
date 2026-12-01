"""Prueba scripts/state.sh con un `gh` falso: nunca toca GitHub."""

import gzip
import os
import shutil
import sqlite3
import subprocess
import sys
from pathlib import Path

import pytest

SCRIPT = Path(__file__).parent.parent / "scripts" / "state.sh"


def _find_bash() -> str | None:
    if os.name == "nt":  # el `bash` de System32 es WSL; se usa el de Git
        git = shutil.which("git")
        candidates = [p / "bin" / "bash.exe" for p in Path(git).parents] if git else []
        return next((str(c) for c in candidates if c.exists()), None)
    return shutil.which("bash")


BASH = _find_bash()
pytestmark = pytest.mark.skipif(BASH is None, reason="no hay bash")

FAKE_GH = r"""#!/usr/bin/env bash
echo "$*" >> "$FAKE_LOG"
case "$1 $2" in
  "api "*)
    case "$FAKE_MODE" in
      none) echo "gh: Not Found (HTTP 404)" >&2; exit 1 ;;
      api_error) echo "gh: Bad Gateway (HTTP 502)" >&2; exit 1 ;;
      no_assets) exit 0 ;;
      *) printf '%s\n' $FAKE_ASSETS ;;
    esac ;;
  "release download")
    [ "$FAKE_MODE" = download_fail ] && exit 1
    while [ $# -gt 0 ]; do [ "$1" = --output ] && out=$2; shift; done
    cp "$FAKE_FILE" "$out" ;;
  "release create"|"release upload")
    [ "$FAKE_MODE" = upload_fail ] && exit 1 ;;
esac
exit 0
"""


@pytest.fixture
def env(tmp_path):
    bin_dir = tmp_path / "bin"
    bin_dir.mkdir()
    (bin_dir / "gh").write_text(FAKE_GH, encoding="utf-8", newline="\n")
    (bin_dir / "gh").chmod(0o755)
    work = tmp_path / "work"
    work.mkdir()
    asset = tmp_path / "asset.gz"
    asset.write_bytes(gzip.compress(b"estado"))
    values = dict(os.environ)
    values.update(
        PATH=f"{bin_dir}{os.pathsep}{values['PATH']}", GITHUB_REPOSITORY="u/r",
        FAKE_LOG=(tmp_path / "gh.log").as_posix(), FAKE_FILE=asset.as_posix(),
        PYTHON=Path(sys.executable).as_posix(),
        FAKE_ASSETS="state-20261130T040000Z.db.gz state-20261201T040000Z.db.gz", FAKE_MODE="ok")
    return values, work, tmp_path / "gh.log"


def run(env, command, mode="ok", **extra):
    values, work, _ = env
    return subprocess.run([BASH, SCRIPT.as_posix(), command], cwd=work,
                          env={**values, "FAKE_MODE": mode, **extra},
                          capture_output=True, text=True, encoding="utf-8", timeout=60)


def make_state(env):
    db = sqlite3.connect(env[1] / "state.db")
    db.execute("CREATE TABLE studies (id TEXT)")
    db.commit()
    db.close()


def log(env):
    return env[2].read_text(encoding="utf-8").splitlines()


def test_restore_without_release_starts_empty(env):
    assert run(env, "restore", "none").returncode == 0
    assert not (env[1] / "state.db").exists()


def test_restore_downloads_the_newest_state(env):
    result = run(env, "restore")
    assert result.returncode == 0, result.stderr
    assert (env[1] / "state.db").read_bytes() == b"estado"
    assert any("state-20261201T040000Z.db.gz" in line for line in log(env) if "download" in line)


@pytest.mark.parametrize("mode", ["download_fail", "api_error", "no_assets"])
def test_restore_failure_exits_nonzero(env, mode):
    assert run(env, "restore", mode).returncode != 0
    assert not (env[1] / "state.db").exists()


def test_restore_corrupt_file_exits_nonzero(env, tmp_path):
    bad = tmp_path / "bad.gz"
    bad.write_bytes(b"basura")
    assert run(env, "restore", FAKE_FILE=bad.as_posix()).returncode != 0
    assert not (env[1] / "state.db").exists()


def test_save_creates_release_the_first_time(env):
    make_state(env)
    result = run(env, "save", "none")
    assert result.returncode == 0, result.stderr
    assert any(line.startswith("release create state state-") for line in log(env))


def test_save_adds_a_new_file_and_keeps_three(env):
    make_state(env)
    old = " ".join(f"state-202611{d}T040000Z.db.gz" for d in (27, 28, 29, 30))
    assert run(env, "save", FAKE_ASSETS=old).returncode == 0
    calls = log(env)
    assert any(line.startswith("release upload state state-") for line in calls)
    # El anterior nunca se sobrescribe antes de tener el nuevo.
    assert not any("--clobber" in line for line in calls)
    deleted = [line.split()[3] for line in calls if line.startswith("release delete-asset")]
    assert deleted and all(name < "state-20261130" for name in deleted)


def test_save_upload_failure_deletes_nothing(env):
    make_state(env)
    assert run(env, "save", "upload_fail").returncode != 0
    assert not any("delete-asset" in line for line in log(env))


def test_save_api_error_exits_nonzero(env):
    make_state(env)
    assert run(env, "save", "api_error").returncode != 0


def test_save_without_state_fails(env):
    assert run(env, "save").returncode != 0


@pytest.mark.parametrize("content", [b"basura" * 200, b""])
def test_save_refuses_a_damaged_state(env, content):
    (env[1] / "state.db").write_bytes(content)
    assert run(env, "save").returncode != 0
    assert not env[2].exists()  # no llega a tocar GitHub
