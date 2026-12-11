#!/usr/bin/env bash
# The gate (`just test`): the server's tests, the knowledge store, then the Python suites. Each step prints its time
# and the first red one stops the gate. The server's tests run on config.yaml's host when it has one (every test class
# in a JVM of its own, six at once: server/pom.xml), else in a local Maven container. A full rebuild there only when
# files under server/ were deleted since this checkout's last green gate.
set -uo pipefail
cd "$(dirname "$0")/.."
step() { local name=$1; shift; local t=$(date +%s); "$@" || { echo "gate: $name failed"; exit 1; }; echo "gate: $name $(( $(date +%s) - t )) s"; }
# The tree the gate reads must not change under it (Maven and the knowledge step read it live): its HEAD, diff and
# untracked files are summed at the start and again at the end, and a gate whose tree changed is void. .git/gate.pid
# says a gate holds this tree (the editor hook refuses edits here while it does).
tree_sum() { { git rev-parse HEAD; git diff HEAD; git status --porcelain --untracked-files=all; } | shasum | cut -c1-16; }
pidfile="$(git rev-parse --git-dir)/gate.pid"
echo $$ > "$pidfile"; trap 'rm -f "$pidfile"' EXIT
at_start=$(tree_sum)
host=$(uv run -q --script deploy/config.py get test_host)
mark="$(git rev-parse --git-dir)/gate-last"
last=$(cat "$mark" 2>/dev/null || true)
clean=0
if [ -z "$last" ] || ! git cat-file -e "$last" 2>/dev/null || [ -n "$(git diff --name-only --diff-filter=D "$last" HEAD -- server)" ]; then clean=1; fi
if [ "$host" = local ]; then
  step cache server/tools/cache/build.sh   # host-test.sh builds it for the host's run
  step "server tests" deploy/ship/local-mvn.sh test -Dtest='!KnowledgeDumpTest' -Dsurefire.failIfNoSpecifiedTests=false
else
  step "server tests (clean=$clean)" env CLEAN=$clean deploy/ship/host-test.sh '!KnowledgeDumpTest'
fi
step knowledge just wiki knowledge
# the image's own checks on every guide (a guide naming a knowledge page that is gone), rendering one page only
step "wiki site" sh -c 'cd wiki && out=$(uv run -q site/build.py --facts knowledge/out/knowledge.json --out "$(mktemp -d)/wiki.db" --only "Main Page" 2>&1) || { echo "$out" | tail -1; exit 1; }'
step wiki sh -c 'cd wiki && uv run -q pytest -q tests'
step config uv run -q --with pyyaml --with pytest pytest -q deploy/test_config.py deploy/test_present.py deploy/issues/test_bugs.py deploy/issues/test_tests.py
# what ships says what is true now: no dates of changes, plan ids, private issue numbers or names (deploy/present.py)
step present python3 deploy/present.py
# the research half (research/justfile test: rl's, the harness's and the agents' suites, and the fast combat kernel's own
# tests replaying the golden files the engine's KernelGoldenTest held it to just now): where config.yaml's research is
# on, the default with a test host, so a clone with the example config installs no torch or Rust for its gate
if [ -n "$(uv run -q --script deploy/config.py get research)" ]; then step research just research test
else echo "gate: research skipped (config.yaml research: false)"; fi
[ "$(tree_sum)" = "$at_start" ] || { echo "gate: the tree changed while gating: this result is void, run it again"; exit 1; }
git rev-parse HEAD > "$mark"
echo "gate: green"
