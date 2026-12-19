# The academy-league image every Bench task builds on (FROM academy-league:bench): the kernel built for this machine,
# the academy-league wheel (rs_rl with the kernel and the contract; `academy-league` on the path) installed, the
# kernel's Rust source beside it for reading, and the bot writer's guide. Built with research/rl as the context
# (Dockerfile.dockerignore):
#   docker build -f league/bench/Dockerfile -t academy-league:bench research/rl
FROM rust:slim-bookworm AS kernel
WORKDIR /rl/kernel
COPY kernel/Cargo.toml kernel/Cargo.lock kernel/rust-toolchain.toml ./
COPY kernel/src ./src
COPY kernel/tests/golden ./tests/golden
RUN cargo build --release --quiet && cp target/release/librs_kernel.so /librs_kernel.so

FROM python:3.12-slim-bookworm AS wheel
RUN --mount=type=cache,target=/root/.cache/pip pip install -q hatchling==1.27.0 wheel==0.45.1 build==1.2.2
WORKDIR /stage
COPY league/bench/pyproject.toml league/bench/LICENSE league/bench/package.txt ./
COPY rs_rl ./rs_rl
# only what a bot writer needs (package.txt): the bots we train with, the trainers and their scripted play stay out
RUN cd rs_rl && ls *.py | grep -vxF -f ../package.txt | xargs rm
COPY contract.json ./rs_rl/
COPY --from=kernel /librs_kernel.so ./rs_rl/
RUN python -m build --wheel --no-isolation --outdir /dist . \
    && python -m wheel tags --remove --platform-tag "$(python -c 'import sysconfig; print(sysconfig.get_platform().replace("-", "_").replace(".", "_"))')" /dist/*.whl

FROM python:3.12-slim-bookworm
COPY --from=wheel /dist/ /opt/academy-league/
RUN --mount=type=cache,target=/root/.cache/pip pip install -q /opt/academy-league/*.whl
COPY kernel/Cargo.toml kernel/Cargo.lock kernel/rust-toolchain.toml /opt/academy-league/kernel/
COPY kernel/src /opt/academy-league/kernel/src
# the scripted sides' own play is not for reading: they spar, in the built library
RUN rm /opt/academy-league/kernel/src/scripted.rs /opt/academy-league/kernel/src/duel/stealingcreation/scripted.rs
COPY kernel/tests/golden /opt/academy-league/kernel/tests/golden
COPY league/bench/guide.md /opt/academy-league/guide.md
# Claude Code for the claude-code agent's sessions: a session reaches only the model's API, so it cannot download it
RUN apt-get update -qq && apt-get install -y -qq --no-install-recommends curl ca-certificates procps \
    && rm -rf /var/lib/apt/lists/* \
    && curl -fsSL https://downloads.claude.ai/claude-code-releases/bootstrap.sh | bash \
    && install -m 0755 "$(readlink -f /root/.local/bin/claude)" /usr/local/bin/claude \
    && rm -rf /root/.local/bin/claude /root/.local/share/claude \
    && claude --version
# Claude Code kept at work for the whole session: its Stop hook sends it back while the session has time left and
# records every stop, and its SessionStart hook's watchdog ends it at the deadline every agent shares (rs_rl.benchkeep;
# the other agents' loops are in their Harbor agents)
RUN mkdir -p /etc/claude-code && printf '%s\n' \
    '{"hooks": {"Stop": [{"hooks": [{"type": "command", "command": "python3 -m rs_rl.benchkeep hook"}]}], "SessionStart": [{"hooks": [{"type": "command", "command": "python3 -m rs_rl.benchkeep watchdog"}]}]}}' \
    > /etc/claude-code/managed-settings.json
ENV PYTHONUNBUFFERED=1 DISABLE_AUTOUPDATER=1
