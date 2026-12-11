#!/bin/bash
# Xvfb at $TC_SIZE (TC_JAVA_OPTS: more JVM options, as -Dacademy.phone=67 for the phone's layout), then the client with its driver on 5300 (loopback only, as AcademyDriver binds it); socat offers it on
# 5301 for docker to publish. /work is the instance's directory on the host: client/, home/ (the cache), shots/.
set -u
size="${TC_SIZE:-1024x768}"
export DISPLAY=:99 HOME=/work/home XDG_CACHE_HOME=/work/home/.cache
mkdir -p /work/home /work/shots
Xvfb :99 -screen 0 "${size}x24" -nolisten tcp >/work/xvfb.log 2>&1 &
for _ in $(seq 50); do [ -S /tmp/.X11-unix/X99 ] && break; sleep 0.1; done
socat TCP-LISTEN:${TC_PORT:-5301},bind=${TC_BIND:-0.0.0.0},fork,reuseaddr TCP:127.0.0.1:5300 &   # tc's TC_NET=host: the slot's port on the host's loopback
java -Xmx768m -Duser.home=/work/home -Dacademy.driver=5300 ${TC_JAVA_OPTS:-} -jar client.jar --config config.json &
# a client that updates itself ends and starts again as another process (AcademyRelaunch): the container lives while a java does
sleep 2
while grep -qx java /proc/[0-9]*/comm 2>/dev/null; do sleep 1; done
