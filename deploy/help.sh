#!/usr/bin/env bash
# Bare `just`: where to start, the rest by group, and where this checkout stands (its config, its worlds). README.md's
# Quick Start says the same in the same words.
set -uo pipefail
cd "$(dirname "$0")/.."
cat <<'EOF'
osrs-academy: RuneScape as it was in 2009, as a world you run yourself, with AI players.

Start here
  Play on the public worlds   download the client: https://osrs-academy.org/download
  Let an AI play              just agent "<goal>"   an AI plays a character of yours, any model
                              just copilot          this machine is your co-pilot in the game
  Run your own world          just up               setup on first run, then the worlds and services
  Contribute                  just test             the gate: the server's tests, the wiki, the Python suites

The rest
  Run a world        just up, down, status, logs, play, world, owner
  Operate a host     just ship, aws, dev, prune, mod, residents
  Content and wiki   just verify, bugs, tests; just wiki, just viewer
  Research           just research: rl, agents, publish, enable
  League             just bench <model>, just league <bot.py>: the Academy League's Bench and practice
  Folders            just <folder> lists its recipes: server, client, ios, webclient, wiki, web, viewer, research

EOF
missing=""; for c in uv docker; do command -v "$c" >/dev/null || missing="$missing $c"; done
cfg() { uv run -q --script deploy/config.py "$@" 2>/dev/null; }
if [ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ]; then
  echo "Here: ${RA_CONFIG:-config.yaml}, host $(cfg get host), worlds $(cfg get worlds | sed 's/ /, /g')."
  [ -n "${RA_CONFIG:-}" ] || [ ! -f config.aws.yaml ] || echo "      config.aws.yaml: the public host's, which just ship targets."
elif dev=$(cfg which dev); then
  echo "Here: no config.yaml in this tree; the main checkout's ($dev) through just dev <recipe>."
else
  echo "Here: no config.yaml yet: just up runs just setup first (it checks the tools, asks for the owner, builds the game"
  echo "      cache and makes config.yaml from config.ai-on.example.yaml), then starts the worlds."
fi
[ -z "$missing" ] || echo "      Missing on this machine:$missing (README.md, Quick Start)."
echo
echo "A recipe run bare says how to use it; just --list lists every one, with a line each."
