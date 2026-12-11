# The RL policy's servers for a host without the RL pool, published as academy-rl (`just research publish rl`; the server
# half's deploy runs it by that name: config.yaml rl_image, deploy/docker/services.yml rlseats, rlfight, rlarena): rs_rl.seats,
# rs_rl.fight and rs_rl.arena on the CPU, torch's CPU build (no CUDA libraries: a few hundred MB, not gigabytes), the
# versions uv.lock has for Python 3.12; the checkpoints are mounted at /runs (deploy/stack.sh copies the one model's
# files there). Built with this folder as the context (.dockerignore keeps the kernel, the tests and the logs out).
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016
RUN --mount=type=cache,target=/root/.cache/pip pip install -q --index-url https://download.pytorch.org/whl/cpu torch==2.15.0 \
    && pip install -q numpy==2.5.5 gymnasium==1.4.0
WORKDIR /rl
COPY contract.json ./
COPY league ./league
COPY rs_rl ./rs_rl
ENV PYTHONUNBUFFERED=1
USER nobody
