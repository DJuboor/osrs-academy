# research

The research half of the repository: what studies and plays the game rather than hosts it. The server half (the
repository root: server, client, iPhone, wiki, website, deploy) runs and hosts the game without anything here; it runs
what it uses of this half as images published from it.

| Folder | What | Needs |
|---|---|---|
| [rl/](rl/README.md) | The RL environment: `rs_rl` (envs, trainers, the seat, fight and wall servers), `kernel/` (the Rust combat simulator held tick for tick to the engine), `league/` (eval sets), `experiments.jsonl` (every result), the released model | uv, torch, Rust |
| [harness/](harness/README.md) | The model-free guide verifier: every quest guide and capability row through the MCP tools (`just verify` at the root) | uv |
| [agents/](agents/README.md) | The playing agents: yours on your characters (`just agent "<goal>"` at the root), the LLM residents, the co-pilot, their skill libraries | uv, a model |
| [orb/](orb/README.md) | The spectator site: the `/live` page and its WebGL map renderer | node |

`just` 1.40 or newer reads these justfiles (`uv tool install rust-just`; Ubuntu 24.04's own package, 1.21, does
not), and the kernel wants rustup's current Rust (Ubuntu 24.04's `cargo` package, 1.75, stops at the lock file's version).

## Commands

From the repository root:

```bash
just research test                  # rl's, the harness's and the agents' tests; the kernel's on config.yaml's test_host
just research rl setup              # the RL environment and the kernel (rl/README.md: eval, train, push)
just research rl eval jad           # the released model at TzTok-Jad
just research agents play woodcutting-10
just research orb build             # the renderer's static build
just research publish rl            # an image the server half runs (below); --help rl: the plan only
```

`just test` runs `just research test` too where `config.yaml`'s `research` is on (by default when the tests run on a
test host of their own), so a clone with the example config never installs torch or Rust for its gate.

## What the server half takes from here

| Image | Built from | Runs as | Turned on by (config.yaml) |
|---|---|---|---|
| `academy-rl` | `rl/Dockerfile` (the package, the league's tables, the contract; torch's CPU build) | the seat server, the fight server (the Group Finder's RL members), the champions' wall | `rl: true` or `rl_image` |
| `academy-agents` | `agents/Dockerfile` | the residents and the co-pilot | `agents: {residents, copilot}` |
| `academy-orb` | `orb/Dockerfile` (`web/` and the renderer's build) | `/live` on every world, in the server image built where the host has it | publishing it |

`just research publish <name>` (`deploy/publish.sh`) builds one at this commit (its folder committed) on config.yaml's host,
or with a `registry` on its `build_host` and pushes it as `:<commit>`, and pins that commit in `deploy/published.json`.
The registry's tags are immutable, so an image is only ever named by its commit, never a moving `:latest`. Commit the
pin; the next `just up` or `just ship` runs that image, restarting what changed. `images: {<name>: <ref>}` in
config.yaml names another. Without a registry and without the pinned commit's image (a clone of the public repository), `just up`
builds `academy-rl` and `academy-agents` from this tree's folder on the host instead; `just research enable rl` turns the RL
services on that way.

The kernel's golden files, the engine's side of the kernel-vs-server combat check, live with the server's tests
(`server/src/test/kernel-golden`, which `KernelGoldenTest` and its siblings hold the engine to); `rl/kernel/tests/golden`
links there, and `just research rl push` copies the files themselves to an RL host.
