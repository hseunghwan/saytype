"""Measure the latency of one dictation polish through the claude CLI.

Run from server/: .venv\\Scripts\\python -m scripts.bench_llm [rounds]

Variants, interleaved each round so drift favors none:
  plain   claude -p with only --model and --system-prompt-file (no lockdown flags)
  cold    the gateway's locked-down process, spawned when the request arrives
  warm    the gateway's locked-down process, spawned 5+ s before the request (prewarm)
"""

import asyncio
import statistics
import sys
import tempfile
import time
from pathlib import Path

from gateway.config import LlmConfig
from gateway.llm import ClaudeProcess

SYSTEM = (
    "You clean up dictated text. Fix punctuation and capitalization, remove filler words "
    "such as um and uh, and keep the speaker's wording. Reply with the cleaned text only."
)
USER = (
    "um so i was thinking that we should uh move the meeting with the design team to "
    "thursday afternoon because uh half of them are out on wednesday and honestly we need "
    "everyone there to sign off on the new onboarding flow"
)
CFG = LlmConfig()


def polished(text: str) -> bool:
    """The work happened and did its job: content kept, fillers gone."""
    lower = f" {text.lower()} "
    return "thursday" in lower and " um " not in lower and " uh " not in lower


async def plain() -> dict:
    with tempfile.TemporaryDirectory() as tmp:
        sp = Path(tmp) / "system.txt"
        sp.write_text(SYSTEM, encoding="utf-8")
        start = time.perf_counter()
        proc = await asyncio.create_subprocess_exec(
            CFG.command, "-p", "--model", CFG.model, "--system-prompt-file", str(sp),
            cwd=tmp, stdin=asyncio.subprocess.PIPE, stdout=asyncio.subprocess.PIPE,
        )
        out, _ = await proc.communicate(USER.encode())
        wall = time.perf_counter() - start
    return {"wall": wall, "first": None, "api": None, "ok": polished(out.decode())}


async def timed_run(process: ClaudeProcess, start: float) -> dict:
    first = None
    parts = []
    async for delta in process.run(USER, 60):
        first = first or time.perf_counter() - start
        parts.append(delta)
    wall = time.perf_counter() - start
    await process.close()
    return {"wall": wall, "first": first, "api": process.result["duration_api_ms"] / 1000, "ok": polished("".join(parts))}


async def cold() -> dict:
    start = time.perf_counter()
    return await timed_run(await ClaudeProcess.spawn(CFG, SYSTEM), start)


async def main(rounds: int) -> None:
    results: dict[str, list[dict]] = {"plain": [], "cold": [], "warm": []}
    for i in range(rounds):
        spare = await ClaudeProcess.spawn(CFG, SYSTEM)  # idles while the other variants run
        idle_from = time.perf_counter()
        results["plain"].append(await plain())
        results["cold"].append(await cold())
        await asyncio.sleep(max(0, 5 - (time.perf_counter() - idle_from)))
        results["warm"].append(await timed_run(spare, time.perf_counter()))
        print(f"round {i + 1}: " + "  ".join(f"{k} {v[-1]['wall']:.2f}s" for k, v in results.items()))

    print(f"\n{rounds} rounds, seconds, median [min-max]")
    for name, runs in results.items():
        cols = []
        for key in ("wall", "first", "api"):
            values = [r[key] for r in runs if r[key] is not None]
            if values:
                cols.append(f"{key} {statistics.median(values):.2f} [{min(values):.2f}-{max(values):.2f}]")
        bad = sum(not r["ok"] for r in runs)
        print(f"  {name:6} " + "   ".join(cols) + f"   bad outputs {bad}/{len(runs)}")


if __name__ == "__main__":
    asyncio.run(main(int(sys.argv[1]) if len(sys.argv) > 1 else 7))
