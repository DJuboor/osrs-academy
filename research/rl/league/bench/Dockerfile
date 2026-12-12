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
COPY league/bench/pyproject.toml league/bench/LICENSE ./
COPY rs_rl ./rs_rl
COPY contract.json ./rs_rl/
COPY --from=kernel /librs_kernel.so ./rs_rl/
RUN python -m build --wheel --no-isolation --outdir /dist . \
    && python -m wheel tags --remove --platform-tag "$(python -c 'import sysconfig; print(sysconfig.get_platform().replace("-", "_").replace(".", "_"))')" /dist/*.whl

FROM python:3.12-slim-bookworm
COPY --from=wheel /dist/ /opt/academy-league/
RUN --mount=type=cache,target=/root/.cache/pip pip install -q /opt/academy-league/*.whl
COPY kernel/Cargo.toml kernel/Cargo.lock kernel/rust-toolchain.toml /opt/academy-league/kernel/
COPY kernel/src /opt/academy-league/kernel/src
COPY kernel/tests/golden /opt/academy-league/kernel/tests/golden
COPY league/bench/guide.md /opt/academy-league/guide.md
ENV PYTHONUNBUFFERED=1
