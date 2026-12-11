#!/usr/bin/env bash
# `just <folder> [recipe] [args]`: a folder's own justfile, run there. `folder.sh "<what you typed>" <dir> [recipe args...]`:
# bare, the folder's recipes (its default); a recipe it lacks, that said with the nearest and the list.
set -uo pipefail
here=$(cd "$(dirname "$0")" && pwd)
said=$1 dir=$2; shift 2
cd "$dir" || exit 1
if [ $# -gt 0 ] && [[ $1 != -* ]]; then
  recipes=$(env -u JUST_JUSTFILE just --summary 2>/dev/null)
  if ! tr ' ' '\n' <<<"$recipes" | grep -qxF -- "$1"; then
    echo "just $said: no recipe '$1'$(python3 "$here/near.py" "$1" $recipes)"
    echo
    env -u JUST_JUSTFILE just
    exit 2
  fi
fi
exec env -u JUST_JUSTFILE just "$@"
