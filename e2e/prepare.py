"""Prepare per-job E2E workdir, masked session token, and app installation."""
import hashlib
import json
import os
import secrets
import tempfile
from pathlib import Path

from e2e.config import app_id, row


def _export(env_key: str, key: str, value: str) -> None:
    target = os.environ.get(env_key)
    if target:
        with open(target, "a", encoding="utf-8") as handle:
            print(f"{key}={value}", file=handle)


def _generate_token(path: Path) -> str:
    token = secrets.token_hex(32)
    with os.fdopen(os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600), "w") as out:
        out.write(token)
    print(f"::add-mask::{token}", flush=True)
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def main() -> None:
    runner_temp = Path(os.environ.get("RUNNER_TEMP", tempfile.gettempdir()))
    work = Path(tempfile.mkdtemp(dir=runner_temp, prefix="onvo-e2e-"))
    os.chmod(work, 0o700)
    (work / "screenshots").mkdir(mode=0o700, exist_ok=True)

    old_sessions = sorted(str(p.parent) for p in runner_temp.glob("ui-session-*/connection.json"))
    digest = _generate_token(work / "token")

    _export("GITHUB_ENV", "ONVO_WORK", str(work))
    _export("GITHUB_ENV", "ONVO_APP", app_id())
    _export("GITHUB_ENV", "ONVO_OLD_SESSIONS", json.dumps(old_sessions))
    _export("GITHUB_OUTPUT", "digest", digest)
    _export("GITHUB_OUTPUT", "work", str(work))

    bundle = os.environ.get("ONVO_APP_BUNDLE", "").strip()
    if not bundle:
        raise SystemExit("ONVO_APP_BUNDLE must point to the built .app or .apk")
    if not Path(bundle).exists():
        raise SystemExit(f"ONVO_APP_BUNDLE does not exist: {bundle}")

    target_row = row()
    if target_row == "ios":
        from e2e import x86sim
        x86sim.install(bundle)
    elif target_row == "android":
        from e2e import android
        android.install(bundle)
    else:
        raise SystemExit(f"Unsupported ONVO_ROW: {target_row}")
    print(f"prepared e2e row={target_row} app={app_id()} work={work}", flush=True)


if __name__ == "__main__":
    main()
