"""Report actual compiler reuse separately from archive restoration."""
import os
import pathlib
import re
import sys
import time


def measure(stats, log):
    counters = {k: int(v) for k, v in re.findall(r"(?m)^(\w+)\s+(\d+)$", stats)}
    hits = counters.get("direct_cache_hit", 0) + counters.get("preprocessed_cache_hit", 0)
    total = hits + counters.get("cache_miss", 0)
    native = f"{hits}/{total} ({hits / total:.1%})" if total else "no cacheable calls"
    tasks = re.findall(r"(?m)^\d+ actionable tasks?: [^\n]+", log)
    elapsed = re.findall(r"(?m)^BUILD (?:SUCCESSFUL|FAILED) in [^\n]+", log)
    return native, (tasks or ["no task summary"])[-1], (elapsed or ["no build summary"])[-1]


if __name__ == "__main__":
    root = pathlib.Path(os.environ["RUNNER_TEMP"])

    def read(name):
        path = root / name
        return path.read_text(errors="replace") if path.is_file() else ""

    native, tasks, elapsed = measure(read("maku-ccache.tsv"), read("maku-gradle.log"))
    archives = ", ".join(f"{key}={value or 'none'}" for key, value in
                         zip(("source", "native", "tasks", "dependencies"), sys.argv[2:]))
    now = int(time.time())
    report = (f"### Android cache report ({sys.argv[1]})\n\n"
              f"- Exact archive matches: {archives}\n"
              f"- Source preparation: {os.getenv('MAKU_PREPARE', 'unknown')} s\n"
              f"- C++ cache hits: {native}\n- Gradle: {tasks}\n- {elapsed}\n"
              f"- Time through compilation: {now - int(os.getenv('MAKU_START', now))} s\n")
    print(report)
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
        summary.write(report)
    if native.startswith("0/") and sys.argv[3] == "true":
        print("::warning::Restored native archive yielded zero compiler hits")
