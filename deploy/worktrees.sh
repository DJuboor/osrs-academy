#!/usr/bin/env bash
# Remove the worker worktrees whose work is in main, with their branches and their copies on the worlds' host.
# usage: deploy/worktrees.sh [name ...]   from the checkout root, sandbox off.
#   no names: every worktree under .claude/worktrees or .worktrees that is merged, clean and idle for 12 hours
#   names:    those worktrees now, once merged and clean (the owner names a worker in the step that merges it)
# A worktree goes only when its branch has no commit main lacks, no tracked file is changed and no untracked file is
# left (git-ignored build output does not count): anything else is kept and named. The harness locks a worker's
# worktree for the life of the session and removes only an untouched one, so merged ones pile up: 76 once,
# with 214 GB of copies on the host. A ship runs this.
set -uo pipefail
cd "$(dirname "$0")/.."
root=$PWD; named=" $* "; live="$(basename "$root")"; gone=""
while IFS=$'\t' read -r wt br; do
  [ "$wt" = "$root" ] && continue
  case "$wt" in "$root"/.claude/worktrees/*|"$root"/.worktrees/*) ;; *) live="$live $(basename "$wt")"; continue ;; esac
  name=$(basename "$wt"); b=${br#refs/heads/}; why=""
  if [ "$(git rev-list --count "main..$b" 2>/dev/null)" != 0 ]; then why="commits main lacks"
  elif [ -n "$(git -C "$wt" status --porcelain --untracked-files=no 2>/dev/null)" ]; then why="uncommitted changes"
  elif [ -n "$(git -C "$wt" status --porcelain --untracked-files=all 2>/dev/null)" ]; then why="untracked files"
  elif [ "$named" = "  " ] && [ -n "$(find "$(git -C "$wt" rev-parse --absolute-git-dir)" -maxdepth 1 -mmin -720 2>/dev/null | head -1)" ]; then why="touched in the last 12 hours (name it to remove it now)"
  elif [ "$named" != "  " ] && [ "${named#* $name }" = "$named" ]; then why="not named"
  fi
  if [ -n "$why" ]; then [ "$why" = "not named" ] || echo "kept $name: $why"; live="$live $name"; continue; fi
  git worktree unlock "$wt" 2>/dev/null
  if git worktree remove --force "$wt" 2>/dev/null; then git branch -q -d "$b" 2>/dev/null; echo "removed $name"; gone="$gone $name"; else echo "kept $name: git could not remove it"; live="$live $name"; fi
done < <(git worktree list --porcelain | awk '/^worktree /{p=substr($0,10)} /^branch /{print p"\t"substr($0,8)}')
git worktree prune
# the copies of worktrees that are gone, on the worlds' host and the tests' (deploy/ship/remote-tidy.sh keeps what a
# container or a process uses)
data=$(uv run -q --script deploy/config.py get data_dir)
for host in $( (uv run -q --script deploy/config.py get host; uv run -q --script deploy/config.py get test_host) 2>/dev/null | sort -u); do
  [ "$host" != local ] || continue
  rsync -a deploy/ship/remote-tidy.sh "$host:${data#\~/}/compile/tidy.sh" && ssh "$host" "GONE='$gone' bash $data/compile/tidy.sh $data $live"
done
