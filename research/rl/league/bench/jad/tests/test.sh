#!/bin/sh
# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
# The verifier: the handed-in /app/bot.py against the hidden panel on the private seeds, run as nobody with no network;
# its rating is the reward (reward.json). The panel and the seeds stay root's.
set -eu
chmod 700 /tests
academy-league grade "$(cat /tests/task)" /app/bot.py --panel /tests/panel --seeds /tests/private/seeds.json \
  --published "$(cat /tests/seeds.sha256)" --out /logs/verifier --threads "${GRADE_THREADS:-2}"
