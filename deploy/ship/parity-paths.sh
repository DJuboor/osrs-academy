# Sourced by ship.sh and parity.sh: what the parity check (parity.sh) compares, and the name of that content.
# A change under these makes a ship run the check: the kernel, the engine's half of the Bench's tasks and the grader.
parity_paths="research/rl/kernel server/src/main/platform/rl research/rl/rs_rl/confirm.py research/rl/rs_rl/grade.py
  research/rl/rs_rl/botview.py research/rl/rs_rl/byok.py research/rl/rs_rl/byok_items.json research/rl/rs_rl/client.py research/rl/rs_rl/kernel.py research/rl/rs_rl/tape.py research/rl/rs_rl/teams.json"
# and who plays: each task's panel (its baseline and the bots a case names) and practice seeds
parity_bots='^research/rl/league/bench/[^/]*/(tests/panel/[^/]*\.py|environment/practice/seeds\.json)$'
# Files in there no fight of the Bench reads. A new file is checked until it is named here with its reason.
#   README.md    words
#   Seats.kt     a live world's bots through its seat server: the check's worlds have none (no rl_seats_url), so it seats nobody
#   People.kt    what a person does in a champion's duel, kept for training: no person plays in the check
#   Gallery.kt   the arena's row of champions, its names and tiles: the check stands no champion there
#   Playback.kt  draws a fight already graded: the check records none (confirm.run record=False)
parity_unread="README.md Seats.kt People.kt Gallery.kt Playback.kt"
# what does the checking: a pass was this check's
parity_checks="deploy/ship/parity.sh deploy/ship/parity-paths.sh deploy/ship/parity-jar.sh deploy/ship/parity-cases.sh research/rl/tests/test_bench_parity.py"

# parity_read: of the paths on stdin, those the check reads
parity_read() {
  awk -v bench=research/rl/league/bench/ -v bots="$parity_bots" -v skip="$parity_unread" 'BEGIN { n = split(skip, s, " "); for (i = 1; i <= n; i++) no["server/src/main/platform/rl/" s[i]] = 1 }
    !($NF in no) && (index($NF, bench) != 1 || $NF ~ bots)'
}
# parity_moved <from> <to>: the files the check reads that differ; a line saying so where that cannot be told, which is a move too
parity_moved() { (set -o pipefail; git diff --name-only "$1" "$2" -- $parity_paths research/rl/league/bench | parity_read) || echo "(the files could not be compared)"; }
# parity_key <commit>: the name of what the check would compare there, the same for the same content in any commit
parity_key() {
  local read; read=$(set -o pipefail; git ls-tree -r "$1" -- $parity_paths research/rl/league/bench $parity_checks | parity_read) || return 1
  [ -n "$read" ] || return 1   # nothing there is no content to pass
  printf '%s\n' "$read" | git hash-object --stdin
}
