# Sourced by ship.sh and parity.sh: what the parity check (parity.sh) compares, and the name of that content.
# A change under these makes a ship run the check: the kernel, the engine's half of the Bench's tasks and the grader.
parity_paths="research/rl/kernel server/src/main/platform/rl research/rl/rs_rl/confirm.py research/rl/rs_rl/grade.py"
# Files in there no fight of the Bench reads. A new file is checked until it is named here with its reason.
#   README.md    words
#   Seats.kt     a live world's bots through its seat server: the check's worlds have none (no rl_seats_url), so it seats nobody
#   People.kt    what a person does in a champion's duel, kept for training: no person plays in the check
#   Gallery.kt   the arena's row of champions, its names and tiles: the check stands no champion there
#   Playback.kt  draws a fight already graded: the check records none (confirm.run record=False)
parity_unread="README.md Seats.kt People.kt Gallery.kt Playback.kt"
# what does the checking: a pass was this check's
parity_checks="deploy/ship/parity.sh deploy/ship/parity-paths.sh deploy/ship/parity-jar.sh deploy/ship/parity-cases.sh research/rl/tests/test_bench_parity.py"

parity_read() { local f; for f in $parity_unread; do printf ' :(exclude)server/src/main/platform/rl/%s' "$f"; done; }
# parity_moved <from> <to>: the files the check reads that differ
parity_moved() { git diff --name-only "$1" "$2" -- $parity_paths $(parity_read); }
# parity_key <commit>: the name of what the check would compare there, the same for the same content in any commit
parity_key() {
  local skip read; skip=$(printf 'server/src/main/platform/rl/%s\n' $parity_unread)
  read=$(git ls-tree -r "$1" -- $parity_paths $parity_checks | grep -vF "$skip") || return 1   # nothing there is no content to pass
  printf '%s\n' "$read" | git hash-object --stdin
}
