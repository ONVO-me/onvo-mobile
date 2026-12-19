"""Background E2E client starter for ui-test-actions local transport."""
import json
import os
import subprocess
import sys
import tempfile
import time
import traceback
from pathlib import Path

from e2e.config import row


def drive() -> None:
    sys.path.insert(0, str(Path(".ui-driver").resolve()))
    from agent import Client
    from e2e.check_result import Evidence, write_junit
    from e2e.scenarios import exercise

    work = Path(os.environ["ONVO_WORK"])
    ignored = set(json.loads(os.environ.get("ONVO_OLD_SESSIONS", "[]")))
    screenshots = work / "screenshots"
    screenshots.mkdir(exist_ok=True)
    runner_temp = Path(os.environ.get("RUNNER_TEMP", tempfile.gettempdir()))

    evidence = Evidence(row())
    client = None
    status = 1
    diag: list[str] = []

    try:
        deadline = time.monotonic() + 480
        while time.monotonic() < deadline:
            for path in runner_temp.glob("ui-session-*/connection.json"):
                if str(path.parent) in ignored:
                    continue
                try:
                    connection = json.loads(path.read_bytes())
                except (OSError, ValueError):
                    continue
                if connection.get("transport") == "local":
                    client = Client(connection, work / "token")
                    client.identify()
                    break
            if client:
                break
            time.sleep(1.0)
        if client is None:
            raise TimeoutError("Timed out waiting for local ui-test-actions connection.json")

        if row() == "ios":
            reply = client.command("device.info", {})
            driver = ((reply.get("result") or {}).get("driver") or {}).get("name") if reply.get("ok") else None
            if driver != "ios_x86sim":
                raise RuntimeError(f"Expected ios_x86sim driver, got {driver!r}")

        exercise(client, evidence, screenshots, diag)
        status = 0
    except Exception as exc:
        if evidence.active is not None:
            evidence.finish("fail", f"{type(exc).__name__}: {exc}")
        diag.append(f"error={type(exc).__name__}: {exc}")
        diag.append(traceback.format_exc())
    finally:
        evidence.skip_remaining("stopped before reaching case")
        try:
            if client:
                client.close_session()
        except Exception:
            pass
        commit = os.environ.get("GITHUB_SHA", "local")
        (work / "evidence.json").write_text(
            json.dumps(evidence.manifest(commit), indent=2), encoding="utf-8"
        )
        write_junit(work / "junit.xml", evidence.results, row())
        (work / "diagnostic.txt").write_text("\n".join(diag) + "\n", encoding="utf-8")
        (work / "exit_code").write_text(f"{status}\n", encoding="utf-8")
    raise SystemExit(status)


def main() -> None:
    if "--drive" in sys.argv:
        drive()
        return
    work = Path(os.environ["ONVO_WORK"])
    with open(work / "client.log", "w", encoding="utf-8") as log:
        proc = subprocess.Popen(
            [sys.executable, "-m", "e2e.start_client", "--drive"],
            stdout=log,
            stderr=subprocess.STDOUT,
            start_new_session=True,
        )
    print(f"started background e2e client pid={proc.pid}", flush=True)


if __name__ == "__main__":
    main()
