#!/usr/bin/env bash
# The worlds' own database user, `game`: a world's server and its agent layer reach the account
# group's database as it, never as root. It may read and write rows of `global`, make the tables the server makes at
# start (CREATE TABLE IF NOT EXISTS, CREATE INDEX IF NOT EXISTS) and widen one (questing_runs' ALTER); nothing else: no DROP, no GRANT, no other
# schema. `db-user.sh <db container> <secrets.env>` makes it, or sets its password again, as root inside the container;
# stack.sh runs it on the world's host on every `up`, before the server starts, so a host that ran the worlds as root
# moves to it at its next ship. Its password is the host's DB_APP_PASSWORD (secrets.env), passed on stdin, never argv.
set -euo pipefail
c=${1:?the database container}; secrets=${2:?the secrets.env of the host}
pw=$(grep '^DB_APP_PASSWORD=' "$secrets" | cut -d= -f2-)
[[ $pw =~ ^[A-Za-z0-9]{16,}$ ]] || { echo "db-user: no DB_APP_PASSWORD of letters and digits in $secrets"; exit 1; }
sql="CREATE USER IF NOT EXISTS 'game'@'%' IDENTIFIED BY '$pw';
ALTER USER 'game'@'%' IDENTIFIED BY '$pw';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, INDEX, ALTER ON \`global\`.* TO 'game'@'%';"
# a database just started takes a while to take connections: tried for two minutes
for _ in $(seq 1 60); do
  printf '%s\n' "$sql" | docker exec -i "$c" sh -c 'MYSQL_PWD=$MARIADB_ROOT_PASSWORD exec mariadb -uroot' 2>/dev/null && exit 0
  sleep 2
done
echo "db-user: $c did not take the user 'game' (docker logs $c)"; exit 1
