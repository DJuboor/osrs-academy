# syntax=docker/dockerfile:1
# Every base image is pinned by digest (the multi-platform index's), so a build pulls what was checked, not
# whatever the tag names that day. To bump one: `docker buildx imagetools inspect <image:tag>` and take its Digest line,
# then build and test as for any change.
# The server half's images, built with the repository root as the context (`docker build -f deploy/docker/Dockerfile .`).
# `just build` makes the server (`--target server`, on the worlds' host); `docker compose build` (just up) makes the
# server and the wiki. Of research/ only the released models' list goes in (the website's): the RL servers and the
# residents are images that `just research publish <rl|agents>` makes (research/README.md), which the deploy pulls by name.
#   build      the 2009scape server compiled with Maven (a JDK)
#   server     the world: that jar on a JRE as the host's user
#   dump       the engine's facts, dumped by one of the server's tests
#   knowledge  the knowledge store: those facts with prose from the 2009 wiki snapshot
#   wiki       the wiki, its database built from the snapshot, the academy's pages and the knowledge store
#   viewer     the 3D viewer's committed sets, exported from the cache (server/tools/viewer)
#   mapbuild   the map renderer (web/map/renderer) built for the website's live map, at /map/renderer
#   web        the public website (web/): its pages and server, with the item and map sprites and the fonts they are drawn
#              with, and the live map: its renderer, the panels' layout and the game's cache it reads archive by archive (the
#              interface sprites are made from it too)
#   camera     the Discord player's camera (deploy/camera.py): what the game client runs on, the client itself mounted
# Built for another platform (`--platform linux/amd64` on an arm64 build host, deploy/stack.sh), the build, mapbuild,
# dump, knowledge, wikidb and viewersite still run on the build machine's own ($BUILDPLATFORM: what they make is the same
# on every architecture); only the images' own stages run the target's binaries, under QEMU (the build host's binfmt,
# deploy/README.md): the viewer's export took over 12 minutes there.

FROM --platform=$BUILDPLATFORM maven:3-openjdk-11-slim@sha256:2cb7c73ba2fd0f7ae64cfabd99180030ec85841a1197b4ae821d21836cb0aa3b AS build
# the Kotlin compile runs inside Maven's JVM and needs more than a JVM's default heap (a quarter of the machine's
# memory) gives on a 16 GB machine: it ran out there at 3.9 GB
ENV MAVEN_OPTS=-Xmx6g
WORKDIR /app/server
# Maven builds the jar from these inputs. World data is mounted at runtime and the tests run elsewhere: both stay
# out of this layer, so editing a shop, an NPC or a test skips compilation.
COPY server/.mvn .mvn
COPY server/libs libs
COPY server/pom.xml .
COPY server/src/main src/main
# compile at image build, not at container start; the Maven repository is a build cache mount
RUN --mount=type=cache,target=/root/.m2 unset MAVEN_CONFIG && mvn -q -B -Dmaven.test.skip=true package \
    && mkdir -p builddir && cp target/server-1.0.0-jar-with-dependencies.jar builddir/server.jar

# the world: a JRE, the jar and what the server reads beside its mounted data (the bot scripts' sources, for the
# residents' script search). It runs as UID:GID, the host's user (deploy/stack.sh passes
# its `id -u` and `id -g`), so the world's bind-mounted data stays the host user's and writable by the world.
FROM eclipse-temurin:11-jre-jammy@sha256:48414c3b3b3476fd38078ebb2e4b21a1e62d6ff6ccf8981d4d9e226e7cca3c34 AS server
ARG UID=1000
ARG GID=1000
# (a uid the image already has, root's on a cloud VM, is used as it is)
RUN (getent group $GID || groupadd -g $GID rs) && (getent passwd $UID || useradd -u $UID -g $GID -m rs)
WORKDIR /app/server
COPY --from=build /app/server/builddir/server.jar builddir/server.jar
COPY server/src/main/content/bots src/main/content/bots
RUN chown $UID:$GID /app/server
USER $UID:$GID
CMD ["java", "-Dnashorn.args=--no-deprecation-warning", "-jar", "builddir/server.jar"]

FROM build AS dump
# The dump is one of the server's tests: it is compiled alone, with what it uses of the others.
COPY server/src/test/resources/test.conf src/test/resources/
COPY server/src/test/kotlin/TestUtils.kt server/src/test/kotlin/ClientView.kt src/test/kotlin/
COPY server/src/test/kotlin/tests/MapSquares.kt src/test/kotlin/tests/
COPY server/src/test/kotlin/tests/knowledge/KnowledgeDumpTest.kt src/test/kotlin/tests/knowledge/
RUN --mount=type=cache,target=/root/.m2 unset MAVEN_CONFIG && mvn -q -B resources:testResources kotlin:test-compile@test-compile
# It starts the game. Supply its data and world properties here, after compilation.
COPY server/data data
COPY server/worldprops worldprops
RUN --mount=type=cache,target=/root/.m2 unset MAVEN_CONFIG && mkdir -p target/knowledge \
    && (mvn -q -B surefire:test -Dtest=KnowledgeDumpTest -Dknowledge.out=/app/server/target/knowledge/dump.json > target/knowledge/dump.log 2>&1 \
        || (tail -40 target/knowledge/dump.log; exit 1))

# the builder reads the dump, the data tables and the content sources (wiki/knowledge/build.py); plain Python
FROM --platform=$BUILDPLATFORM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS knowledge
WORKDIR /app
COPY server/data/configs server/data/configs
COPY server/data/dungeoneering server/data/dungeoneering
COPY server/src/main/content server/src/main/content
COPY wiki/knowledge wiki/knowledge
COPY wiki/data/snapshot-2009-02-01.jsonl.gz wiki/data/
COPY --from=dump /app/server/target/knowledge/dump.json /dump.json
RUN python3 wiki/knowledge/build.py /dump.json wiki/knowledge/out --wiki wiki/data/snapshot-2009-02-01.jsonl.gz \
    && python3 wiki/knowledge/check.py wiki/knowledge/out/knowledge.json

FROM --platform=$BUILDPLATFORM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS wikidb
RUN pip install --no-cache-dir mwparserfromhell==0.6.6
WORKDIR /app
COPY wiki/site ./site
COPY wiki/data ./data
COPY wiki/verified-guides.txt ./
COPY wiki/static ./static
COPY wiki/pages ./pages
COPY server/data/academy/sprites/item /sprites/item
COPY server/data/academy/presets.json wiki/progress.jsonl /data/
COPY --from=knowledge /app/wiki/knowledge/out/knowledge.json /data/knowledge.json
# the Connect your AI, download and live map links are written into the pages when the database is built
ARG AGENT_URL=http://localhost:7796
ARG DOWNLOADS_URL=
ARG MAP_URL=
ARG AI_PLAY=
ARG HOLIDAY_SEASONS=
ARG SITE_NAME=
ARG ONE_WORLD=
RUN AGENT_URL=$AGENT_URL DOWNLOADS_URL=$DOWNLOADS_URL MAP_URL=$MAP_URL AI_PLAY=$AI_PLAY HOLIDAY_SEASONS=$HOLIDAY_SEASONS SITE_NAME="$SITE_NAME" ONE_WORLD=$ONE_WORLD python site/build.py --facts /data/knowledge.json --presets /data/presets.json --out /data/wiki.db

# the wiki: that database and the files it serves, on the target's Python (mwparserfromhell has a C extension)
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS wiki
RUN pip install --no-cache-dir mwparserfromhell==0.6.6
# a server without AI play (AI_PLAY=0): the pages' frame names no agents either (site/serve.py)
ARG AI_PLAY=
ENV AI_PLAY=$AI_PLAY
COPY --from=wikidb /app /app
COPY --from=wikidb /data /data
COPY --from=wikidb /sprites /sprites
WORKDIR /app
EXPOSE 7810
USER nobody
CMD ["python", "site/serve.py", "--db", "/data/wiki.db", "--sprites", "/sprites", "--progress", "/data/progress.jsonl", "--worlds", "/worlds.json", "--port", "7810"]

# The viewer (server/tools/viewer): every committed set exported from this tree's cache, served with the review marks
# and the report button's endpoint; the commit comes as --build-arg BUILD (deploy/stack.sh)
FROM --platform=$BUILDPLATFORM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS viewersite
RUN pip install --no-cache-dir pillow==12.1.1
WORKDIR /app
COPY server/data/cache server/data/cache
COPY server/data/configs/item_configs.json server/data/configs/
COPY server/tools/viewer server/tools/viewer
ARG BUILD=unknown
RUN python server/tools/viewer/build.py server/tools/viewer/sets /site "$BUILD"

# its server: the standard library only
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS viewer
WORKDIR /app
COPY server/tools/viewer server/tools/viewer
COPY --from=viewersite /site /site
EXPOSE 7820
CMD ["python", "server/tools/viewer/serve.py", "/site", "/data", "7820"]

# the live map's renderer, built here from the tree (files only, so the build machine's own)
FROM --platform=$BUILDPLATFORM node:20-bookworm-slim@sha256:2cf067cfed83d5ea958367df9f966191a942351a2df77d6f0193e162b5febfc0 AS mapbuild
WORKDIR /map/renderer
COPY web/map/renderer/package.json web/map/renderer/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --legacy-peer-deps --no-audit --no-fund
COPY web/map/renderer ./
RUN CI=false GENERATE_SOURCEMAP=false PUBLIC_URL=/map/renderer BUILD_PATH=build-map npm run build

# the public website (web/): Python's standard library only, so a change to a page never rebuilds the wiki; the worlds,
# links and reels are mounted at /web.json (deploy/config.py web-config). The live map's cache is the tree's built one
# (served archive by archive, never whole) with the region keys beside it, as the server's data folder lays them out.
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS web
WORKDIR /app
COPY server/data/academy/sprites/ui /sprites/ui
COPY server/data/academy/sprites/item /sprites/item
COPY server/data/academy/sprites/map /sprites/map
COPY server/data/academy/sprites/task /sprites/task
COPY server/data/academy/fonts /fonts
COPY server/data/cache /data/cache
COPY server/data/configs/xteas.json /data/configs/xteas.json
COPY web/map/ifaces.js /map/ifaces.js
COPY --from=mapbuild /map/renderer/build-map /map/renderer/build-map
COPY web/serve.py web/apidocs.py web/qr.py web/icons.py web/uisprites.py web/mailstyle.py web/mailcaps.py web/maphide.py ./
COPY web/pages ./pages
COPY web/static ./static
COPY web/credits.json web/league.json web/api-examples.json ./
COPY web/baselines ./baselines
COPY web/trades ./trades
COPY web/traces ./traces
COPY research/rl/league/releases.json ./releases.json
COPY research/rl/league/bench/models.json ./models.json
EXPOSE 7850
USER nobody
CMD ["python", "serve.py", "--config", "/web.json", "--sprites", "/sprites", "--fonts", "/fonts", "--research", "/research", "--status", "/status/status.json", "--cache", "/data/cache", "--map", "/map", "--hostagent", "/hostagent/hostagent.sock", "--port", "7850"]

# the Discord player's camera (deploy/camera.py): a JRE, a virtual display and the libraries AWT draws with, for the game
# client the host serves its players (mounted at /client); its OSRS sprites stand beside the jar in an install, so here too.
# Its Debian packages are chosen, checked and fetched by the build machine's own apt, for the image's architecture and
# from what the image has installed: under QEMU no archive signature checks out, and none is to go unchecked
FROM eclipse-temurin:11-jre-jammy@sha256:48414c3b3b3476fd38078ebb2e4b21a1e62d6ff6ccf8981d4d9e226e7cca3c34 AS jre
FROM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS camerabase
FROM --platform=$BUILDPLATFORM python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016 AS cameradebs
ARG TARGETARCH
COPY --from=camerabase /var/lib/dpkg/status /status
RUN a=${TARGETARCH:-$(dpkg --print-architecture)} \
 && printf 'APT::Architecture "%s";\nAPT::Architectures { "%s"; };\nDir::State::status "/status";\n' $a $a > /etc/apt/apt.conf.d/target \
 && apt-get update \
 && apt-get install -y --download-only --no-install-recommends \
      xvfb libxext6 libxrender1 libxtst6 libxi6 libfreetype6 fontconfig fonts-dejavu-core \
 && mkdir /debs && mv /var/cache/apt/archives/*.deb /debs/

FROM camerabase AS camera
COPY --from=cameradebs /debs /debs
RUN dpkg -i /debs/*.deb && install -d -o 65534 -g 65534 /work
COPY --from=jre /opt/java/openjdk /opt/java/openjdk
ENV PATH=/opt/java/openjdk/bin:$PATH
COPY client/sprites /sprites
COPY deploy/camera.py /camera.py
USER 65534:65534
CMD ["python3", "-u", "/camera.py"]
