#!/usr/bin/env bash
# `just research publish <rl|agents|orb>`: one of the research half's images, built from its folder at this commit and
# put where the server half's deploy (deploy/stack.sh) takes it: with config.yaml's registry, built on build_host and
# pushed as <registry>/academy-<name>:<commit>; without one, built on each host of the config as academy-<name>:<commit>. The
# registry's tags are immutable (deploy/aws/aws-setup.sh), so an image is named by its commit only, never a moving tag; the
# commit, with the digest the registry gave its push, is pinned in deploy/published.json, which `just up` and `just ship`
# resolve (config.py published, by the digest): commit it, and the next up or ship runs it. `--help`: the plan, nothing built.
#   rl      the seat, fight and wall servers on the CPU (research/rl/Dockerfile; config.yaml rl_image)
#   agents  the LLM residents and the co-pilot (research/agents/Dockerfile; config.yaml agents)
#   orb     the spectator page and its renderer, served at /live by the server image built with it (research/orb/Dockerfile)
set -euo pipefail
cd "$(dirname "$0")/.."   # the repository: deploy/config.py
plan=""; [ "${1:-}" != --help ] || { plan=1; shift; }
name=${1:-}; case "$name" in rl|agents|orb) ;; *)
  echo "usage: just research publish rl|agents|orb   (just research publish orb; --help orb: the plan, nothing built)"; exit 2 ;; esac
[ -n "$plan" ] || [ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ] || { echo "no config.yaml in this checkout: just setup makes one (from a worktree: just dev research publish $name)"; exit 1; }
cfg() { uv run -q --script deploy/config.py "$@"; }
data=$(cfg get data_dir); registry=$(cfg get registry)
tag=$(git rev-parse --short HEAD)
ref=${registry:+$registry/}academy-$name:$tag
if [ -n "$registry" ]; then hosts=$(cfg get build_host); else hosts=$(cfg get hosts); fi
if [ -n "$plan" ]; then
  echo "publish: research/$name at $tag as $ref, built on $hosts${registry:+ and pushed}; deploy/published.json pins $name to $tag${registry:+@<its digest>}"
  exit 0
fi
# an immutable tag names one commit's image: never one of a folder with changes no commit holds
[ -z "$(git status --porcelain -- "research/$name")" ] || { echo "publish: research/$name has uncommitted changes: commit them first"; exit 1; }
signin="export PATH=\$PATH:/snap/bin; k() { grep \"^ECR_\$1=\" $data/secrets.env 2>/dev/null | cut -d= -f2-; }; \
  AWS_ACCESS_KEY_ID=\$(k AWS_ACCESS_KEY_ID) AWS_SECRET_ACCESS_KEY=\$(k AWS_SECRET_ACCESS_KEY) aws ecr get-login-password --region $(echo "$registry" | cut -d. -f4) \
  | docker login --username AWS --password-stdin $registry >/dev/null 2>&1"
# the image runs on the config's hosts: a build host of another architecture (an arm64 one for an x86 public host)
# builds for theirs, or the hosts get an image they cannot start ("exec format error": every RL server down)
arch() { if [ "$1" = local ]; then uname -m; else ssh "$1" uname -m; fi; }
run=$(arch "$(cfg get hosts | awk '{print $1}')")
for host in $hosts; do
  plat=""; [ "$(arch "$host")" = "$run" ] || plat=linux/$(echo "$run" | sed 's/x86_64/amd64/; s/aarch64/arm64/')
  on() { if [ "$host" = local ]; then bash -c "$1"; else ssh "$host" "$1"; fi; }
  # this commit's image already there (built, or pushed by an earlier publish): nothing to make again
  if on "docker image inspect $ref >/dev/null 2>&1" || { [ -n "$registry" ] && on "$signin && docker pull -q $ref >/dev/null 2>&1"; }; then
    echo "publish: $ref is already on $host${registry:+ and in the registry}"; continue
  fi
  echo "publish: $ref on $host"
  src=research/$name
  if [ "$host" != local ]; then   # the folder alone, as the image's context
    src=$data/research/$name
    on "mkdir -p $src"
    rsync -a --delete --exclude .venv --exclude __pycache__ --exclude /kernel/target --exclude /models --exclude /runs \
      --exclude /renderer/node_modules --exclude /renderer/build --exclude /renderer/caches "research/$name/" "$host:${src#\~/}/"
  fi
  # a host without BuildKit builds without the Dockerfile's cache mounts (as deploy/stack.sh does)
  on "set -o pipefail; cd $src && if docker buildx version >/dev/null 2>&1; then f=Dockerfile; else f=-; fi; \
      sed -E 's/--mount=type=cache,target=[^ ]+ //' Dockerfile | docker build -q ${plat:+--platform $plat }-f \$f -t $ref . >/dev/null"
  if [ -n "$registry" ]; then
    on "$signin && docker push -q $ref >/dev/null" \
      || { echo "publish: $host could not push $ref (deploy/aws/aws-setup.sh --registry makes the academy-$name repository and the key)"; exit 1; }
  fi
done
pin=$tag
if [ -n "$registry" ]; then
  # the digest the registry holds for this push: the deploy pulls by it (deploy/config.py published), never by the tag
  # alone, which a lifecycle rule can expire and the push key then push again with other contents
  digest=$(on "docker image inspect --format '{{range .RepoDigests}}{{println .}}{{end}}' $ref" | sed -n "s|^$registry/academy-$name@||p" | head -1)
  [[ "$digest" =~ ^sha256:[0-9a-f]{64}$ ]] || { echo "publish: $hosts holds no registry digest for $ref: was it pushed?"; exit 1; }
  pin=$tag@$digest
fi
python3 - "$name" "$pin" <<'EOF'
import json, sys
from pathlib import Path
p = Path("deploy/published.json"); pins = json.loads(p.read_text()) if p.is_file() else {}
pins[sys.argv[1]] = sys.argv[2]
p.write_text(json.dumps(dict(sorted(pins.items())), indent=2) + "\n")
EOF
echo "publish: deploy/published.json pins $name to $pin: commit it, and the next just up or just ship runs it"
