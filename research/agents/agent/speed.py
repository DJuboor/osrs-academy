"""osagent-speed [model] [base_url]: single-stream decode speed of a served model, on a tool-call-shaped prompt and a prose one."""

from __future__ import annotations

import json
import sys
import time

import httpx

from agent.cfg import cfg_get

PROMPTS = {
    "prose": "Write 300 words about oak trees.",
    "json": 'Return a JSON array of 40 objects, each {"action": "walk_to", "x": <int>, "y": <int>, "run": true}, '
    "with x from 3200 to 3239 and y 3218. No prose.",
}


def measure(base_url: str, model: str, prompt: str, max_tokens: int = 400) -> tuple[float, int]:
    body = {
        "model": model,
        "messages": [{"role": "user", "content": prompt}],
        "max_tokens": max_tokens,
        "temperature": 0,
        "chat_template_kwargs": {"enable_thinking": False},
    }
    t0 = time.time()
    r = httpx.post(
        f"{base_url}/chat/completions",
        content=json.dumps(body),
        headers={"Content-Type": "application/json"},
        timeout=300,
    )
    r.raise_for_status()
    tokens = r.json()["usage"]["completion_tokens"]
    return tokens / (time.time() - t0), tokens


def main() -> None:
    model = sys.argv[1] if len(sys.argv) > 1 else cfg_get("llm", "model")
    base_url = sys.argv[2] if len(sys.argv) > 2 else cfg_get("llm", "base_url")
    measure(base_url, model, "warm up", 16)
    for name, prompt in PROMPTS.items():
        rate, tokens = measure(base_url, model, prompt)
        print(f"{model} {name}: {rate:.0f} tok/s ({tokens} tokens)")


if __name__ == "__main__":
    main()
