# The resident daemon on the worlds' host: python 3.12 + uv, the agent package, config.yaml. characters/, runs/ and
# skills/ are volumes (compose.yml).
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016
COPY --from=ghcr.io/astral-sh/uv:0.10.7@sha256:edd1fd89f3e5b005814cc8f777610445d7b7e3ed05361f9ddfae67bebfe8456a /uv /usr/local/bin/uv
WORKDIR /app
ENV UV_COMPILE_BYTECODE=1 UV_LINK_MODE=copy UV_PROJECT_ENVIRONMENT=/app/.venv OSRS_SKILLS_DIR=/app/skills
COPY pyproject.toml uv.lock README.md LICENSE ./
COPY agent ./agent
COPY config.yaml ./
COPY examples ./examples
RUN uv sync --frozen --no-dev
CMD ["/app/.venv/bin/python", "-m", "agent.resident", "run"]
