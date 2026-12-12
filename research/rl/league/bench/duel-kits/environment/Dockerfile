# The agent's image: the kernel and the academy-league command (the base image), the starter bot, the practice
# opponents, the guide, and the offline lookup and wiki (snapshot/, copied in from the host before a run).
FROM academy-league:bench
COPY snapshot /opt/academy-league/snapshot
RUN useradd -m -u 1000 agent && mkdir -p /app/practice && chown agent:agent /app
COPY --chown=agent:agent starter.py /app/starter.py
COPY --chown=agent:agent practice /app/practice
ENV ACADEMY_SNAPSHOT=/opt/academy-league/snapshot
WORKDIR /app
