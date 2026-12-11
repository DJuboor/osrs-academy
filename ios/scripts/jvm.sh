#!/usr/bin/env bash
# The phone's Java on this Mac's JVM, with no window (src/academy/jvm/Main.java): the quick way to look at the phone's
# screens and RuneLite's layer. jvm.sh up [WIDTHxHEIGHT [inset]] builds the classes (classes.sh) and starts it in the
# background on target/config.json, its test driver on [::1]:5310; jvm.sh shot file.png writes its frame; jvm.sh down
# stops it; jvm.sh log shows its output; jvm.sh run is up in the foreground. FAST=1 skips the build (the classes as
# they are).
set -euo pipefail
cd "$(dirname "$0")/.."
run="${JVM_RUN_DIR:-${TMPDIR:-/tmp}/rsios-jvm}"
case "${1:-up}" in
  up|run)
    [ -f "$run/pid" ] && kill "$(cat "$run/pid")" 2>/dev/null || true
    if [ -z "${FAST:-}" ]; then . scripts/classes.sh; else
      export JAVA_HOME="${ACADEMY_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"; R=target/robovm-3.0.1 client=target/client-ios.jar
      libs=$(tr ':' '\n' < target/libs.txt | grep -v -E '/(flatlaf|lombok|gluegen|jogl|junit|hamcrest)[^/]*$' | paste -sd: -)
    fi
    rm -rf target/jvm && mkdir -p target/jvm "$run/home/title" "$run/shots"
    "$JAVA_HOME/bin/javac" -source 8 -target 8 -Xlint:-options -nowarn -bootclasspath "target/awt:$R/lib/robovm-rt.jar" -cp "$client" -d target/jvm src/academy/jvm/Main.java
    here="$PWD"
    ln -sfn "$here/../client/sprites" "$run/home/sprites"
    for f in target/title-art/*; do [ -f "$f" ] && cp "$f" "$run/home/title/"; done
    cp target/config.json "$run/config.json"
    # the JVM checks a class's code against the classes it names before running it (the phone's compiler does not):
    # the desktop's OpenGL jars are here for that check only
    gl=$(tr ':' '\n' < target/libs.txt | grep -E '/(gluegen|jogl)[^/]*$' | paste -sd: -)
    # java.beans is in the JVM's desktop module, left out here; the phone's runtime has its own: those classes
    rm -rf target/jvm-beans && mkdir -p target/jvm-beans && unzip -q -o "$R/lib/robovm-rt.jar" 'java/beans/*' -d target/jvm-beans
    abs() { echo "$1" | tr ':' '\n' | while read -r p; do case "$p" in /*) echo "$p";; *) echo "$here/$p";; esac; done | paste -sd: -; }
    # the JVM's own desktop classes left out (java.desktop, java.datatransfer), the stand-in in their place
    java_args=(-Xmx1g
      --limit-modules java.base,java.logging,java.xml,java.sql,java.net.http,java.management,java.naming,java.prefs,java.scripting,jdk.unsupported,jdk.crypto.ec,jdk.zipfs
      -Xbootclasspath/a:"$here/target/awt:$here/target/awt-stubs:$here/target/jvm-beans" -Dacademy.driver="${JVM_DRIVER:-5310}" ${JVM_OPTS:-}
      -cp "$(abs "target/jvm:$client:$libs"):$gl" academy.jvm.Main "$run/home" "$run/config.json" "${2:-1094x503}" "${3:-78}" "$run/shots")
    cd "$run/home"
    if [ "$1" = run ]; then # in the foreground, for a caller that keeps it itself
      echo $$ > "$run/pid"
      exec nice -n 10 "$JAVA_HOME/bin/java" "${java_args[@]}" > "$run/log" 2>&1
    fi
    nohup nice -n 10 "$JAVA_HOME/bin/java" "${java_args[@]}" > "$run/log" 2>&1 &
    echo $! > "$run/pid"
    echo "jvm: started, pid $(cat "$run/pid"), log $run/log"
    ;;
  shot)
    [ -f "$run/pid" ] || { echo "jvm: not running: just ios jvm starts it"; exit 1; }
    rm -f "$run/shots/screen.png"; touch "$run/shots/want"
    for _ in $(seq 50); do [ -f "$run/shots/screen.png" ] && break; perl -e 'select(undef,undef,undef,0.1)'; done
    cp "$run/shots/screen.png" "$2"
    ;;
  log) tail -n "${2:-40}" "$run/log" ;;
  down) if [ -f "$run/pid" ]; then kill "$(cat "$run/pid")" 2>/dev/null || true; rm -f "$run/pid"; echo "jvm: stopped"
        else echo "jvm: nothing runs (just ios jvm starts it)"; fi ;;
esac
