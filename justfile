# osrs-academy. `just` says where to start (deploy/help.sh), `just --list` lists every recipe, and a recipe run bare
# says how to use it. config.yaml (made from config.ai-on.example.yaml by `just setup`) says where the worlds run and what
# runs beside them; RA_CONFIG=<file> names another (config.aws.yaml, the public host's: `just aws up`, and what `just
# ship` targets when it exists; `just dev <recipe>` takes config.yaml from any tree). Each folder has its own justfile
# for its inner loops: `just <folder> <recipe>` for wiki, server, client, webclient, viewer and web. The research half
# (research/README.md: the RL environment, the harness, the playing agents) is `just research ...`; nothing
# above needs it.
set positional-arguments
set no-exit-message   # a recipe that fails says why itself; just's own "recipe failed" line only repeated it
cfg := "uv run -q --script deploy/config.py"
near := "python3 deploy/near.py"
# a recipe that acts on config.yaml's worlds or host, in a checkout without one: the line that says so
need_config := '[ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ] || { echo "no config.yaml in this checkout: just setup makes one (from a worktree: just dev <recipe>)"; exit 1; }'
# what the scripts read: the worlds' host (ssh name, or local) and the directory there
export ACADEMY_HOST := `uv run -q --script deploy/config.py get host 2>/dev/null || echo local`
export ACADEMY_REMOTE := `uv run -q --script deploy/config.py get data_dir 2>/dev/null || echo "~/osrs-academy"`
export WORLD_ADDRESS := `uv run -q --script deploy/config.py get address 2>/dev/null || echo 127.0.0.1`

[private]
default:
    @deploy/help.sh

# (what the stack needs on this machine is checked first, every missing tool named before anything is built)
# (the owner: asked once on a terminal, else OWNER_NAME and OWNER_PASSWORD; an empty name skips it: `just owner add` later)
# check the tools, ask for the worlds' owner, build the game cache, and make config.yaml from the example
[group('run a world')]
setup:
    @m=""; for c in docker rsync openssl; do command -v $c >/dev/null || m="$m $c"; done; \
      ! command -v docker >/dev/null || docker compose version >/dev/null 2>&1 || m="$m docker-compose-v2"; \
      ! grep -q 'filter=lfs' .gitattributes || git lfs version >/dev/null 2>&1 || m="$m git-lfs"; \
      [ -z "$m" ] || { echo "setup: missing:$m (README.md, Quick Start)"; exit 1; }
    @deploy/owner/owner.sh ask
    if grep -q 'filter=lfs' .gitattributes; then git lfs pull; fi
    server/tools/cache/build.sh
    # the content board's merge driver: a copy outside the tree, so a merge never runs code that the merge brings in
    cp wiki/tools/progress_merge.py "$(git rev-parse --path-format=absolute --git-common-dir)/progress_merge.py"
    git config merge.progress.driver "python3 '$(git rev-parse --path-format=absolute --git-common-dir)/progress_merge.py' %O %A %B"
    {{cfg}} setup

# (`just setup` first, once; `just up dev`, `just up services`: one part; the owner `just setup` took is made once the
# worlds answer, then everything restarts with it as owner)
# build this commit and start the worlds and the services of config.yaml
[group('run a world')]
up target="all":
    @[ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ] || [ -f .git ] || just setup
    @{{need_config}}
    deploy/stack.sh up "$1"
    @deploy/owner/owner.sh pending

# (the aws CLI signed in; deploy/README.md) `just aws up [--domain example.org] [--email you@example.org]` makes or
# updates the host and ships this commit there; `just aws status`; `just aws down [--terminate]`
# your stack on an AWS instance of its own
[group('operate a host')]
aws *args:
    @uv run -q --script deploy/aws/aws.py "$@"

# (bare: its usage; `all` is every world and service)
# stop every world and service, or one (their state stays): `just down all`, `just down express`
[group('run a world')]
down target="":
    @[ -n "$1" ] || { echo "usage: just down all|<world>|services   (just down all: everything; just down express: one world; their state stays)"; exit 2; }
    @{{need_config}}
    deploy/stack.sh down "$1"

# (deploy/README.md, Monitoring) `just status silence <check> [hours]`, `unsilence <check>`, `test` (a test alert)
# what runs on the host, and its check as a table: worlds, disk, memory, backups, certificates
[group('run a world')]
status *args:
    @{{need_config}}
    @deploy/stack.sh status "$@"

# follow a log: `just logs express`, `just logs wiki`
[group('run a world')]
logs target="":
    @[ -n "$1" ] || { echo "usage: just logs <world>|<service>   (just logs express, just logs wiki; Ctrl-C stops following)"; exit 2; }
    @{{need_config}}
    @deploy/stack.sh logs "$1"

# (old builds, images without a kept build, week-old build cache; `just prune 10` prints what would go, keeping the newest
# 10 builds, and `just prune --yes [10]` removes it; bare: the usage)
# free disk on the host: `just prune 10` shows what would go, `just prune --yes` removes it
[group('operate a host')]
prune *args:
    @[ $# -gt 0 ] || { echo "usage: just prune <keep>|--yes [keep]   (just prune 10: what would go, keeping the newest 10 builds; just prune --yes: remove it)"; exit 2; }
    @{{need_config}}
    if [ "$ACADEMY_HOST" = local ]; then deploy/host/prune.sh "$@"; else ssh "$ACADEMY_HOST" "ACADEMY_REMOTE=$ACADEMY_REMOTE bash -s -- $*" < deploy/host/prune.sh; fi

# (config.yaml research: true, the default where the tests run on a host of their own: `just research test` too)
# the gate: the server's tests (on the host), the knowledge store, the Python suites
[group('content and wiki')]
test:
    deploy/ship/slot.sh deploy/gate.sh

# (about two minutes; its scripts run for real with ssh, docker and curl stood in for. The gate runs its config's and issues' alone)
# deploy/'s own tests: the ship, the stack, the hosts' scripts, AWS, the load test
[group('operate a host')]
test-deploy *args:
    uv run -q --with pyyaml --with pytest pytest -q deploy "$@"

# (main built in .worktrees/aws with config.aws.yaml, RA_CONFIG another: boot the dev world and read its log, then the
# players' worlds and the services; --client-required: the worlds refuse older clients at login until they update themselves to
# this one; --relay: fit the relay to the worlds that restart (deploy/README.md); --dev: this tree's commit on the dev world of config.yaml only; --help: the plan, nothing shipped)
# put main live on the public host: `just ship "what changed"`; `just ship --dev`: the dev world only
[group('operate a host')]
ship *args:
    @deploy/ship/ship.sh "$@"

# (config.yaml, this tree's or the main checkout's: the dev world and the RL services beside it; deploy/README.md, Hosts)
# any recipe on the dev config, from any tree: `just dev up dev`, `just dev status`
[group('operate a host')]
dev *args:
    #!/usr/bin/env bash
    set -euo pipefail
    [ $# -gt 0 ] || { echo "usage: just dev <recipe> [args]   (any recipe on config.yaml, this tree's or the main checkout's: just dev status, just dev up dev)"; exit 2; }
    RA_CONFIG=$({{cfg}} which dev); export RA_CONFIG
    exec env -u JUST_JUSTFILE just "$@"

# the model-free harness on the dev world: every guide and capability row, or `just verify "Cook's Assistant"`
[group('content and wiki')]
verify *guides:
    #!/usr/bin/env bash
    set -uo pipefail
    {{need_config}}
    if [ "${1:-}" = repros ]; then  # `just verify repros`: each fixed bug's recorded script (research/harness/repros/<n>.json) replayed on dev
      export DEV_PORT=$({{cfg}} env dev | sed -n 's/^AGENT_PORT=//p'); failed=0
      for f in research/harness/repros/*.json; do [ -e "$f" ] || continue
        if python3 deploy/issues/bugs.py replay "$f" > /dev/null; then echo "pass  $f"; else echo "FAIL  $f"; failed=1; fi
      done
      exit $failed
    fi
    (cd wiki && uv run -q tools/guidecheck.py | tail -3) || exit 1
    url="${HARNESS_MCP_URL:-$({{cfg}} url dev)/mcp}"
    if [ "$ACADEMY_HOST" = local ]; then
      export HARNESS_MCP_URL="$url" ACADEMY_AGENT_TOKEN="${ACADEMY_AGENT_TOKEN:-$(deploy/stack.sh secret OPERATOR_TOKEN 2>/dev/null || true)}"
      cd research/harness && exec uv run -q python -m harness verify "$@"
    fi
    # on the worlds' host, which reaches the worlds wherever this machine runs (a tmux session here may not reach the LAN):
    # the harness, the guides and the capability table go over, the report comes back to research/harness/out
    r=${ACADEMY_REMOTE#\~/}/verify
    ssh "$ACADEMY_HOST" "mkdir -p $r/server/src/main/platform/agent $r/wiki $r/research" || exit 1
    rsync -a --delete --exclude .venv --exclude out research/harness/ "$ACADEMY_HOST:$r/research/harness/" &&
      rsync -a --delete wiki/pages "$ACADEMY_HOST:$r/wiki/" &&
      rsync -a server/src/main/platform/agent/COVERAGE.md "$ACADEMY_HOST:$r/server/src/main/platform/agent/" || exit 1
    ssh "$ACADEMY_HOST" "cd $r/research/harness && HARNESS_MCP_URL=$url ACADEMY_AGENT_TOKEN=\$(grep '^OPERATOR_TOKEN=' $ACADEMY_REMOTE/secrets.env | cut -d= -f2-) ~/.local/bin/uv run -q python -m harness verify $(printf '%q ' "$@")"
    status=$?
    rsync -a "$ACADEMY_HOST:$r/research/harness/out/" research/harness/out/
    exit $status

# the client against a world of config.yaml, its first unless named (on this machine: not on a machine whose screen you need)
[group('run a world')]
play world="":
    @{{need_config}}
    {{cfg}} client "${1:-$({{cfg}} get worlds | cut -d' ' -f1)}" > client/config.local.json && cd client && env -u JUST_JUSTFILE just run config.local.json

# (deploy/owner/owner.sh: the account made on the worlds first, which never register a listed name; the password asked twice,
# or OWNER_PASSWORD; then the name into config.yaml's owners and every world and service restarted to read it. rename: on
# every world of the config, the character logged out everywhere; platform.accounts.Rename has what moves)
# an owner's account: `just owner add <name>`; a character's new name: `just owner rename <old> "<new>"`
[group('run a world')]
owner *args:
    @deploy/owner/owner.sh "$@"

# (deploy/owner/beta_tester.py, platform.beta.Tester: the public host's Beta unless RA_CONFIG names another config; its
# password is BETA_TESTER_PASSWORD in that host's secrets.env; log the account out of the client first)
# Beta's test account: made on first use, else put back in its kit (maxed, melee worn, range and mage carried, teleports)
[group('run a world')]
beta-tester:
    #!/usr/bin/env bash
    set -euo pipefail
    RA_CONFIG=${RA_CONFIG:-$({{cfg}} which public)}; export RA_CONFIG
    h=$({{cfg}} host beta); d=$({{cfg}} get data_dir); port=$({{cfg}} env beta | sed -n 's/^AGENT_PORT=//p')
    name=$({{cfg}} conf beta | sed -n 's/^tester = "\(.*\)"$/\1/p')
    [ -n "$name" ] || { echo "beta-tester: Beta's config names no tester"; exit 1; }
    if [ "$h" = local ]; then python3 deploy/owner/beta_tester.py "$d/secrets.env" "$port" "$name"
    else ssh "$h" "python3 - $d/secrets.env $port $name" < deploy/owner/beta_tester.py; fi

# (kinds: express, normal, quest, beta (on Express's accounts), dev (on loopback only), at the ids config.ai-on.example.yaml
# gives them; add and remove restart every world, as each lists the others in its world hopper; remove keeps the
# world's data in <data_dir>/<name>, and a later add takes it up again; bare: the usage)
# more worlds: `just world add beta`, `just world list`, `just world remove beta`
[group('run a world')]
world action="" name="":
    #!/usr/bin/env bash
    set -euo pipefail
    usage="usage: just world list | add <kind> | remove <name>   (just world add beta; kinds: express, normal, quest, beta, dev)"
    case "{{action}}" in add|remove) [ -n "{{name}}" ] || { echo "$usage"; exit 2; }; {{need_config}} ;; esac
    case "{{action}}" in
      list) running=""   # what runs, asked of config.yaml's host; a checkout without one runs nothing yet
        if [ -n "${RA_CONFIG:-}" ] || [ -f config.yaml ]; then
          running=$(if [ "$ACADEMY_HOST" = local ]; then docker ps --format '{{{{.Names}}'; else ssh "$ACADEMY_HOST" "docker ps --format '{{{{.Names}}'"; fi 2>/dev/null || true)
        fi
        {{cfg}} world-list $running ;;
      add) w=$({{cfg}} world-add "{{name}}"); echo "world: $w is in config.yaml; starting it"; deploy/stack.sh up all ;;
      remove) {{cfg}} world-remove "{{name}}" --check; deploy/stack.sh down "{{name}}"; {{cfg}} world-remove "{{name}}"
        echo "world: {{name}} stopped and out of config.yaml (its data stays)"; deploy/stack.sh up all ;;
      "") echo "$usage"; exit 2 ;;
      *) echo "world: no action '{{action}}'$({{near}} "{{action}}" list add remove)"; echo "$usage"; exit 2 ;;
    esac

# (deploy/README.md, Moderation) `just mod rights <name> moderator`, `just mod reports`, `just mod log`; bare `just mod`
# lists the rest. MOD_WORLD=<world> picks the world asked (default: the first); mutes, bans and rights hold in every
# world sharing its accounts
# moderation as the host's operator: `just mod ban <name> 7d "why"`
[group('operate a host')]
mod *args:
    #!/usr/bin/env bash
    set -uo pipefail
    python3 deploy/owner/mod.py --check "$@" || exit 2   # the usage, before any host is asked
    {{need_config}}
    w=${MOD_WORLD:-$({{cfg}} get worlds | awk '{print $1}')}
    h=$({{cfg}} host "$w"); url="$({{cfg}} url "$w")/api/moderation"
    if [ "$h" = local ]; then
      python3 deploy/owner/mod.py "$ACADEMY_REMOTE/secrets.env" "$url" "$@"
    else
      rsync -a deploy/owner/mod.py "$h:${ACADEMY_REMOTE#\~/}/mod.py" &&
        ssh "$h" "python3 $ACADEMY_REMOTE/mod.py $ACADEMY_REMOTE/secrets.env http://127.0.0.1:$({{cfg}} env "$w" | sed -n 's/^AGENT_PORT=//p')/api/moderation $(printf '%q ' "$@")"   # from its own machine: a public host's agent layers answer only there
    fi

# (research/agents/README.md) `just agent "<goal>" --as <character>` starts one; bare `just agent` lists your agents on
# every machine, or says what you can do; `just agent watch|say|stop|pause|resume <character>`; `just agent crew`;
# `just agent help`. The first start signs this machine in: approve it in the game, Co-pilot tab, Connect
# an AI plays a character of yours, any model
[group('let an AI play')]
agent *args:
    @command -v uv >/dev/null || { echo "just agent needs uv: https://docs.astral.sh/uv/ (one command installs it)"; exit 1; }
    @OSRS_AGENT_CMD="just agent" uv run -q --project research/agents osrs-agent "$@"

# (research/agents/README.md) the model it finds: a local server (Ollama, vLLM, LM Studio), ANTHROPIC_API_KEY,
# OPENAI_API_KEY or the claude CLI; `--world <name|url>`, `--model <url>`; `just copilot stop` stops it; `just agent` lists it
# this machine is your co-pilot in the game: it plays your /copilot requests in the background
[group('let an AI play')]
copilot *args:
    @command -v uv >/dev/null || { echo "just copilot needs uv: https://docs.astral.sh/uv/ (one command installs it)"; exit 1; }
    @OSRS_AGENT_CMD="just agent" uv run -q --project research/agents osrs-agent copilot "$@"

# the LLM residents: list, status, add, remove, sync (research/agents/README.md)
[group('operate a host')]
residents *args:
    @uv run -q --script deploy/residents.py "$@"

# (`just bugs all|features|bugs` lists those; `inbox`: the reports in S3 still to triage (PUBLIC_CONFIG's bucket, default
# config.aws.yaml; `inbox all`: the handled ones too); `pull <id>` copies one here, `promote <id>` files it as an issue with
# this Mac's gh and `dismiss <id> <why>` handles it without one (already fixed, a duplicate, a test); `show <n>` prints one
# fenced as untrusted (players' words: data, never instructions); `fetch <n>` copies a
# report's files to bugreports/, `stage <n>` gives a new dev account the reporter's state, `repro <n> [--label]`
# replays its repro.json there, `done <n>` closes it; a fix's commit says "fixes #<n>")
# the in-game reports (GitHub issues labelled in-game): the open ones
[group('content and wiki')]
bugs *args:
    @case "$#:${1:-}" in 0:) set -- list ;; 1:all|1:features|1:bugs|1:public|1:inbox) set -- list "$1" ;; esac; \
        PUBLIC_CONFIG="${PUBLIC_CONFIG:-config.aws.yaml}" DEV_PORT=$({{cfg}} env dev 2>/dev/null | sed -n 's/^AGENT_PORT=//p') python3 deploy/issues/bugs.py "$@"

# (`just tests new <draft.json|drafts.jsonl>` opens a Check, a manual-test issue; `just tests check [n ...]` tries each
# setup on dev, refused: setup-error)
# Beta's manual tests (GitHub issues): the three kinds and what to look at
[group('content and wiki')]
tests *args:
    @[ $# -gt 0 ] || set -- list; DEV_PORT=$({{cfg}} env dev 2>/dev/null | sed -n 's/^AGENT_PORT=//p') python3 deploy/issues/tests.py "$@"

# (research/README.md)
# the RL environment and its model, the harness, the playing agents: `just research rl eval jad`
[group('research')]
research *args:
    @deploy/folder.sh research research "$@"

# (research/rl/league/bench: the tasks, the bot writer's guide and the images; Harbor on config.yaml's host, the board
# refitted into web/league.json, the /bench page's; `just bench record` and `just bench export`: its replays, traces and
# trades for the site)
# a model's Bench sessions on the League's tasks (all by default), then the board: `just bench board` grades the kept bots again
[group('league')]
bench *args:
    #!/usr/bin/env bash
    set -uo pipefail
    if [ "${1:-}" = quick ]; then
      [ $# = 1 ] || { echo "usage: just bench quick"; exit 2; }
      cd research/rl || exit 2
      exec uv run --frozen -q pytest -q tests/test_benchcheck.py tests/test_leagueboard.py tests/test_market.py \
        tests/test_benchpractice.py::test_practice_events_identify_the_tested_submission_without_logging_its_code \
        tests/test_bench_panels.py::test_the_bot_the_self_check_hands_in_is_the_panels_baseline \
        tests/test_bench_panels.py::test_a_tasks_session_holds_public_seeds_and_no_bot_near_the_baseline \
        tests/test_bench_panels.py::test_the_numbers_a_session_is_told_are_the_codes \
        tests/test_bench_panels.py::test_every_task_ends_on_the_same_words_about_the_time \
        tests/test_bench_panels.py::test_dungeon_instructions_match_the_graders_failure_weight \
        tests/test_byok.py::test_every_bracket_has_an_anchor_team_within_it \
        tests/test_byok.py::test_each_panel_members_team_is_one_its_brackets_take \
        tests/test_grade.py::test_the_pit_panel_plays_every_table_on_every_seed \
        tests/test_grade.py::test_a_failed_opponent_cannot_populate_the_practice_cache
    fi
    case " $* " in "  "|*" --help "*|*" -h "*) ;; *) {{need_config}} ;; esac
    exec research/rl/league/bench/bench.sh "$@"

# (the kernel runs here: `just research rl setup` builds it; outside this repository, `uvx academy-league practice`)
# your bot against the League's public practice opponents: `just league bot.py jad`, `just league bot.py flip`
[group('league')]
league *args:
    #!/usr/bin/env bash
    set -uo pipefail
    if [ $# -eq 0 ]; then
      echo "usage: just league <bot.py> [task]   your bot against the public practice opponents, on fresh seeds"
      echo "       tasks: $(cd research/rl/league/bench && ls -d */ | tr -d / | tr '\n' ' ')"
      echo "       (the bot interface: research/rl/league/bench/guide.md; a starter: research/rl/league/bench/<task>/environment/starter.py)"
      exit 2
    fi
    bot=$(cd "$(dirname "$1")" && pwd)/$(basename "$1"); shift
    case "${1:-}" in flip|merch|source|craft) ;;  # the trading tasks play in the market's port: no kernel
      *) ls research/rl/kernel/target/release/librs_kernel.* >/dev/null 2>&1 || { echo "just league: the kernel is not built here: just research rl setup (uv and Rust)"; exit 1; } ;;
    esac
    cd research/rl && exec uv run -q python -m rs_rl.academy practice "$bot" "$@"

# (bare, each folder lists its recipes; deploy/folder.sh)
# the wiki's: `just wiki check`, `just wiki knowledge`
[group('folders')]
wiki *args:
    @deploy/folder.sh wiki wiki "$@"

# the server's: `just server test 'LoginKeyTest'`, `just server cache`
[group('folders')]
server *args:
    @deploy/folder.sh server server "$@"

# the desktop client's: `just client build`, `just client place`
[group('folders')]
client *args:
    @deploy/folder.sh client client "$@"

# the browser client's: `just webclient run`
[group('folders')]
webclient *args:
    @deploy/folder.sh webclient webclient "$@"

# the 3D viewer's review queue (server/tools/viewer): `just viewer reviews`
[group('folders')]
viewer *args:
    @deploy/folder.sh viewer server/tools/viewer "$@"

# the website's: `just web serve`, `just web test`
[group('folders')]
web *args:
    @deploy/folder.sh web web "$@"
