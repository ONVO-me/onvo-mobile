"""Sanitized E2E evidence tracker, JUnit XML generator, and outcome verifier."""
import json
import os
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from e2e.config import e2e_mode

SMOKE_CASES = (
    "launch-auth",
    "demo-or-session-entry",
    "tabs-navigation",
    "open-thread",
    "ios-secondary-flows",
    "arabic-rtl",
)
SMOKE_OPTIONAL_CASES = {
    "demo-or-session-entry",
    "tabs-navigation",
    "open-thread",
    "ios-secondary-flows",
    "arabic-rtl",
}

LIVE_CASES = (
    "live-auth-session",
    "live-timeline-composer-thread",
    "live-stories-share-cards",
    "live-discover-catalog",
    "live-inbox-dms",
    "live-notifications",
    "live-profile-social",
    "live-settings-themes-rtl-plus-deeplinks",
)

PERF_CASES = (
    "perf-prebench-signin",
    "S1-cold-start-idle",
    "S2-feed-stories-stress",
    "S3-store-glass-tabs",
    "S5-theme-rtl-leak-check",
    "S4-gameplay-overlay",
)

# Default alias for backward-compatible unit tests
CASES = SMOKE_CASES
OPTIONAL_CASES = SMOKE_OPTIONAL_CASES
STATUSES = {"pass", "fail", "skipped", "unreached"}


class Evidence:
    def __init__(self, platform_row: str, mode: str | None = None):
        self.platform = platform_row
        self.mode = mode or e2e_mode()
        is_perf = os.environ.get("ONVO_PERF_BENCH") == "1"
        self.cases = PERF_CASES if is_perf else (LIVE_CASES if self.mode == "live" else SMOKE_CASES)
        self.optional_cases = set() if (is_perf or self.mode == "live") else SMOKE_OPTIONAL_CASES
        self.results: dict[str, tuple[str, int, str]] = {
            case: ("unreached", 0, "") for case in self.cases
        }
        self.active: tuple[str, float] | None = None
        self.screens: set[str] = set()
        self.rtl_verified: bool | None = None

    def begin(self, case_id: str) -> None:
        assert self.active is None, f"Case {self.active[0]} still active"
        assert case_id in self.results, f"Unknown case {case_id}"
        self.active = (case_id, time.monotonic())

    def finish(self, status: str = "pass", note: str = "") -> None:
        assert self.active is not None
        assert status in {"pass", "fail", "skipped"}
        case_id, started = self.active
        elapsed_ms = round((time.monotonic() - started) * 1000)
        self.results[case_id] = (status, elapsed_ms, note)
        self.active = None

    def skip_remaining(self, reason: str) -> None:
        for case_id, (status, _, _) in list(self.results.items()):
            if status == "unreached" and case_id in self.optional_cases:
                self.results[case_id] = ("skipped", 0, reason)

    def manifest(self, revision: str) -> dict:
        return {
            "schema": 2,
            "mode": self.mode,
            "runner_role": os.environ.get("ONVO_RUNNER_ROLE", self.platform),
            "commit": revision,
            "platform": self.platform,
            "rtl_verified": self.rtl_verified,
            "cases": [
                {"id": cid, "status": st, "elapsed_ms": ms, "note": note}
                for cid, (st, ms, note) in self.results.items()
            ],
            "screenshots": [f"{name}.png" for name in sorted(self.screens)],
        }


def write_junit(path: Path, results: dict[str, tuple[str, int, str]], platform_row: str) -> None:
    failures = sum(1 for st, _, _ in results.values() if st == "fail")
    skipped = sum(1 for st, _, _ in results.values() if st == "skipped")
    suite = ET.Element(
        "testsuite",
        name=f"ONVO-E2E-{platform_row}",
        tests=str(len(results)),
        failures=str(failures),
        skipped=str(skipped),
        errors="0",
    )
    for case_id, (status, elapsed_ms, note) in results.items():
        tc = ET.SubElement(
            suite,
            "testcase",
            classname=f"e2e.{platform_row}",
            name=case_id,
            time=f"{elapsed_ms / 1000:.3f}",
        )
        if status == "fail":
            fail_el = ET.SubElement(tc, "failure", message=note or f"{case_id} failed")
            fail_el.text = note or f"{case_id} failed"
        elif status == "skipped":
            ET.SubElement(tc, "skipped", message=note or "skipped")
        elif status == "unreached":
            fail_el = ET.SubElement(tc, "failure", message=f"{case_id} was never reached")
            fail_el.text = f"{case_id} unreached"
    ET.ElementTree(suite).write(path, encoding="utf-8", xml_declaration=True)


def main() -> None:
    work = Path(os.environ["ONVO_WORK"])
    diag_file = work / "diagnostic.txt"
    if diag_file.is_file():
        print("=== E2E diagnostic ===", flush=True)
        print(diag_file.read_text(encoding="utf-8", errors="replace"), flush=True)

    exit_file = work / "exit_code"
    if not exit_file.is_file():
        raise SystemExit("E2E client did not write exit_code (timed out or crashed)")
    code = int(exit_file.read_text(encoding="utf-8").strip())

    evidence_file = work / "evidence.json"
    if not evidence_file.is_file():
        raise SystemExit("E2E client did not write evidence.json")
    data = json.loads(evidence_file.read_text(encoding="utf-8"))
    print(json.dumps(data, indent=2), flush=True)

    failed = [c["id"] for c in data.get("cases", []) if c.get("status") in ("fail", "unreached")]
    skipped = [c["id"] for c in data.get("cases", []) if c.get("status") == "skipped"]
    if data.get("mode") == "live" and skipped:
        raise SystemExit(f"Live E2E forbids skipped cases: {skipped}")
    if code != 0 or failed:
        raise SystemExit(f"E2E failed (exit={code}, failed_cases={failed})")


if __name__ == "__main__":
    main()
