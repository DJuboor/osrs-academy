"""osagent-show [run_dir]: print an episode's trajectory as one line per model call and tool call."""

from __future__ import annotations

import json
import sys
from pathlib import Path

from agent.cfg import cfg_get


def latest_run() -> Path:
    runs = sorted(Path(cfg_get("episode", "runs_dir")).glob("*/"), key=lambda p: p.stat().st_mtime)
    if not runs:
        raise SystemExit("no runs yet")
    return runs[-1]


def render(run_dir: Path) -> str:
    lines = [str(run_dir)]
    for raw in (run_dir / "trajectory.jsonl").read_text().splitlines():
        e = json.loads(raw)
        kind = e["kind"]
        if kind == "llm":
            out = e["usage"]["completion_tokens"] if e.get("usage") else "?"
            calls = [(c["name"], c["arguments"][:80]) for c in e["tool_calls"]]
            lines.append(
                f"LLM {e['elapsed_s']:5.1f}s out={out} calls={calls} text={str(e.get('content'))[:100]!r}"
            )
        elif kind == "tool":
            lines.append(f"  TOOL {e['name']} {e['elapsed_s']:5.1f}s -> {e['result'][:200]!r}")
        elif kind == "observe" and "step" in e:
            lines.append(f"  step {e['step']} score={e['score']}")
        elif kind in ("login", "finish", "summary"):
            lines.append(
                f"{kind.upper()} {json.dumps({k: v for k, v in e.items() if k not in ('t', 'kind')})[:400]}"
            )
    return "\n".join(lines)


def main() -> None:
    run_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else latest_run()
    if not (run_dir / "trajectory.jsonl").is_file():
        raise SystemExit(
            f"show: no episode in {run_dir}: usage: just research agents show [<an episode's directory under runs/>]"
        )
    print(render(run_dir))


if __name__ == "__main__":
    main()
