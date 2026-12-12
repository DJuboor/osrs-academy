# syntax=docker/dockerfile:1
# The orb, published as academy-orb (`just research publish orb`): the spectator page (web/) and the renderer's static
# build (renderer/), at /app/orb in an image of nothing else. The server half's image copies them in where the host has
# this image (deploy/docker/Dockerfile's ORB_IMAGE) and serves them at /live; without it, no /live. Built with this folder as
# the context.
# the renderer is static files, so it builds on the builder's own platform (npm under amd64 emulation on an ARM builder
# segfaults)
FROM --platform=$BUILDPLATFORM node:20-bookworm-slim@sha256:2cf067cfed83d5ea958367df9f966191a942351a2df77d6f0193e162b5febfc0 AS renderer
WORKDIR /orb/renderer
COPY renderer/package.json renderer/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm HUSKY=0 npm ci --legacy-peer-deps --no-audit --no-fund
COPY renderer ./
RUN CI=false GENERATE_SOURCEMAP=false PUBLIC_URL=/live/renderer npm run build

FROM scratch
COPY web /app/orb/web
COPY --from=renderer /orb/renderer/build /app/orb/renderer/build
