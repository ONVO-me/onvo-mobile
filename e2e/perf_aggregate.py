"""Aggregate `PerfTelemetryProbe.swift` JSONL + `perf_windows.json` + `bundle_stats.json`
into a single authoritative `perf_summary.json` with zero estimation/extrapolation.
"""
import json
import math
import re
import sys
from pathlib import Path


def percentile(values: list[float], pct: float) -> float:
    if not values:
        return 0.0
    s = sorted(values)
    k = (len(s) - 1) * (pct / 100.0)
    f = math.floor(k)
    c = math.ceil(k)
    if f == c:
        return round(s[int(k)], 2)
    return round(s[f] * (c - k) + s[c] * (k - f), 2)


def load_samples(jsonl_path: Path | None, oslog_path: Path | None) -> list[dict]:
    samples: list[dict] = []
    if jsonl_path and jsonl_path.is_file():
        for line in jsonl_path.read_text(encoding="utf-8", errors="replace").splitlines():
            line = line.strip()
            if not line.startswith("{"):
                continue
            try:
                samples.append(json.loads(line))
            except ValueError:
                pass
    if samples:
        samples.sort(key=lambda r: r.get("ts_ms", 0))
        return samples

    # Secondary fallback from compact oslog lines
    if oslog_path and oslog_path.is_file():
        pat = re.compile(
            r"\[ONVO_PERF_TICK\]\s+ts=(\d+)\s+phys=([\d.]+)\s+rss=([\d.]+)\s+cpu=([\d.]+)\s+thr=(\d+)\s+f=(\d+)\s+sock=(\d+)\s+cache_kb=(\d+)"
        )
        for line in oslog_path.read_text(encoding="utf-8", errors="replace").splitlines():
            m = pat.search(line)
            if m:
                samples.append({
                    "ts_ms": int(m.group(1)),
                    "phys_mb": float(m.group(2)),
                    "rss_mb": float(m.group(3)),
                    "cpu_pct": float(m.group(4)),
                    "threads": int(m.group(5)),
                    "frames_count_only": int(m.group(6)),
                    "open_sockets": int(m.group(7)),
                    "cache_kb": int(m.group(8)),
                    "frames_ms": [],
                    "main_ms": [],
                })
        samples.sort(key=lambda r: r.get("ts_ms", 0))
    return samples


def summarize_window(samples: list[dict], start_ms: int, end_ms: int) -> dict:
    # Include samples whose 1s emission timestamp falls inside [start_ms, end_ms + 500]
    win = [s for s in samples if start_ms <= s.get("ts_ms", 0) <= end_ms + 500]
    dur_s = max(0.5, (end_ms - start_ms) / 1000.0)
    if not win:
        return {"sample_count": 0, "duration_s": round(dur_s, 2)}

    all_frames: list[float] = []
    all_main: list[float] = []
    for s in win:
        all_frames.extend(float(x) for x in (s.get("frames_ms") or []))
        all_main.extend(float(x) for x in (s.get("main_ms") or []))

    total_frames = len(all_frames) if all_frames else sum(int(s.get("frames_count_only", 0)) for s in win)
    # 60 Hz frame budget is 16.67 ms; probe rounds to 0.1 ms (16.7 ms = locked 60 Hz), so count >17.5 ms as janky.
    janky = sum(1 for x in all_frames if x > 17.5)
    gt50 = sum(1 for x in all_frames if x > 50.0)
    gt100 = sum(1 for x in all_frames if x > 100.0)
    gt700 = sum(1 for x in all_frames if x > 700.0)

    cpus = [float(s.get("cpu_pct", 0.0)) for s in win]
    threads = [int(s.get("threads", 0)) for s in win if s.get("threads", 0) > 0]
    phys = [float(s.get("phys_mb", 0.0)) for s in win]
    rss = [float(s.get("rss_mb", 0.0)) for s in win]
    internal = [float(s.get("internal_mb", 0.0)) for s in win]
    compressed = [float(s.get("compressed_mb", 0.0)) for s in win]
    cum_cpu_delta = 0.0
    if "cum_cpu_ms" in win[0] and "cum_cpu_ms" in win[-1]:
        cum_cpu_delta = max(0.0, float(win[-1]["cum_cpu_ms"]) - float(win[0]["cum_cpu_ms"]))

    last = win[-1]
    return {
        "sample_count": len(win),
        "duration_s": round(dur_s, 2),
        "frames": {
            "total_frames": total_frames,
            "rendered_fps": round(total_frames / dur_s, 1),
            "janky_gt16_67ms": janky,
            "janky_pct": round((janky / total_frames) * 100.0, 2) if total_frames else 0.0,
            "hitch_gt50ms": gt50,
            "hitch_gt100ms": gt100,
            "frozen_gt700ms": gt700,
            "p50_ms": percentile(all_frames, 50),
            "p90_ms": percentile(all_frames, 90),
            "p95_ms": percentile(all_frames, 95),
            "p99_ms": percentile(all_frames, 99),
            "main_work_p50_ms": percentile(all_main, 50),
            "main_work_p95_ms": percentile(all_main, 95),
            "main_work_p99_ms": percentile(all_main, 99),
            "main_work_samples": len(all_main),
        },
        "cpu": {
            "avg_pct": round(sum(cpus) / len(cpus), 2) if cpus else 0.0,
            "peak_pct": round(max(cpus), 2) if cpus else 0.0,
            "cum_cpu_ms": round(cum_cpu_delta, 1),
            "threads_avg": round(sum(threads) / len(threads), 1) if threads else 0.0,
            "threads_max": max(threads) if threads else 0,
        },
        "memory": {
            "phys_peak_mb": round(max(phys), 2) if phys else 0.0,
            "phys_settled_mb": round(phys[-1], 2) if phys else 0.0,
            "rss_peak_mb": round(max(rss), 2) if rss else 0.0,
            "rss_settled_mb": round(rss[-1], 2) if rss else 0.0,
            "internal_settled_mb": round(internal[-1], 2) if internal else 0.0,
            "compressed_settled_mb": round(compressed[-1], 2) if compressed else 0.0,
        },
        "io": {
            "open_fds": int(last.get("open_fds", 0)),
            "open_sockets": int(last.get("open_sockets", 0)),
            "cache_total_mb": round(float(last.get("cache_kb", 0)) / 1024.0, 2),
            "cache_dirs_kb": last.get("cache_dirs") or {},
        },
    }


def main() -> None:
    if len(sys.argv) < 2:
        raise SystemExit("usage: python3 -m e2e.perf_aggregate WORK_DIR [JSONL_PATH] [OSLOG_PATH]")
    work = Path(sys.argv[1])
    jsonl_path = Path(sys.argv[2]) if len(sys.argv) > 2 and sys.argv[2] else None
    oslog_path = Path(sys.argv[3]) if len(sys.argv) > 3 and sys.argv[3] else None

    windows_file = work / "perf_windows.json"
    bundle_file = work / "bundle_stats.json"
    windows = json.loads(windows_file.read_text(encoding="utf-8")) if windows_file.is_file() else {"scenarios": {}}
    bundle = json.loads(bundle_file.read_text(encoding="utf-8")) if bundle_file.is_file() else {}
    samples = load_samples(jsonl_path, oslog_path)

    summary: dict = {
        "runner_role": windows.get("runner_role", "unknown"),
        "total_telemetry_samples": len(samples),
        "bundle": bundle,
        "scenarios": {},
    }

    for name, win in (windows.get("scenarios") or {}).items():
        stats = summarize_window(samples, int(win["start_ts_ms"]), int(win["end_ts_ms"]))
        if "ttid_ms" in win:
            stats["ttid_ms"] = win["ttid_ms"]
        summary["scenarios"][name] = stats

    s1_phys = (summary["scenarios"].get("S1_cold_idle") or {}).get("memory", {}).get("phys_settled_mb")
    s5_phys = (summary["scenarios"].get("S5_settled_leak_check") or {}).get("memory", {}).get("phys_settled_mb")
    s1_rss = (summary["scenarios"].get("S1_cold_idle") or {}).get("memory", {}).get("rss_settled_mb")
    s5_rss = (summary["scenarios"].get("S5_settled_leak_check") or {}).get("memory", {}).get("rss_settled_mb")
    if s1_phys is not None and s5_phys is not None:
        summary["leak_check"] = {
            "s1_phys_mb": s1_phys,
            "s5_phys_mb": s5_phys,
            "delta_phys_mb": round(s5_phys - s1_phys, 2),
            "s1_rss_mb": s1_rss,
            "s5_rss_mb": s5_rss,
            "delta_rss_mb": round((s5_rss or 0.0) - (s1_rss or 0.0), 2),
        }

    out = work / "perf_summary.json"
    out.write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    main()
