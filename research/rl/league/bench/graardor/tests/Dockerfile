# The verifier's image: the grader, the panel and the private seeds (tests/private, copied in from the host before a run,
# never in the agent's image)
FROM academy-league:bench
COPY . /tests
RUN chmod -R go-rwx /tests && mkdir -p /logs/verifier
