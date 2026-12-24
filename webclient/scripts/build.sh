#!/usr/bin/env bash
# The browser client, built into target/site: the client's classes and the phone's AWT stand-in (../ios), ported
# (tools/Port) and compiled by TeaVM. build.sh [SIMPLE|ADVANCED|FULL] [debug]; FAST=1 keeps the client's own jar and
# the phone's classes as they are.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${ACADEMY_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
export PATH="$JAVA_HOME/bin:$PATH"
unset JAVA_TOOL_OPTIONS
mkdir -p target/site && rm -f target/site/build.txt # place.sh's word for what is here
[ -f target/teavm.txt ] || mvn -q -B dependency:build-classpath -Dmdep.outputFile="$PWD/target/teavm.txt"
teavm="$(cat target/teavm.txt)" lib="$(tr ':' '\n' < target/teavm.txt | grep teavm-classlib)"
if [ -z "${FAST:-}" ]; then
  [ -n "${CLIENT_BUILT:-}" ] || (cd ../client && mvn -q -B -o -f client.xml -DskipTests package || mvn -q -B -f client.xml -DskipTests package)
  (cd ../ios && mkdir -p target && . scripts/classes.sh)
fi
rt="$(ls ../ios/target/robovm-*/lib/robovm-rt.jar)"
rm -rf target/tools target/jre target/web && mkdir -p target/tools target/jre target/web
javac -nowarn -cp "$teavm" -d target/tools tools/*.java
mkdir -p target/tools/META-INF/services && echo Reflect > target/tools/META-INF/services/org.teavm.extension.spi.reflection.ReflectionPolicy
javac -source 8 -target 8 -Xlint:-options -nowarn -encoding UTF-8 -bootclasspath "../ios/target/awt:../ios/target/awt-stubs:$rt" \
  -cp "target/patched:$teavm:../ios/target/client-ios.jar:$(cat ../ios/target/libs.txt)" -sourcepath jre:swing -d target/web $(find jre swing src -name '*.java')
for d in java javax; do mv "target/web/$d" target/jre/; done
all=$(tr ':' '\n' < ../ios/target/libs.txt | grep -v -E '/(lombok|junit|hamcrest|error_prone|checker-qual|jsr305|j2objc|listenablefuture)[^/]*$')
libs=$(echo "$all" | grep -v -E '/(flatlaf|gluegen|jogl)[^/]*$')
java -Xmx2g -cp "target/tools:$teavm" Port "$lib" target/ported.jar "$(echo "$all" | paste -sd: -)" \
  target/jre,../ios/target/awt,../ios/target/awt-stubs ../ios/target/client-ios.jar target/web $libs
if [ ! -d target/patched ]; then
  v="$(sed -n 's:.*<teavm>\(.*\)</teavm>.*:\1:p' pom.xml)"
  sources=()
  for a in core classlib; do
    mvn -q -B dependency:get -Dartifact="org.teavm:teavm-$a:$v:jar:sources" -Dtransitive=false
    sources+=(~/.m2/repository/org/teavm/teavm-$a/$v/teavm-$a-$v-sources.jar)
  done
  python3 tools/patch.py "${sources[@]}" target/patched-src
  javac -nowarn -proc:none -cp "$teavm" -d target/patched $(find target/patched-src -name '*.java')
fi
nice java -Xmx6g -Xss16m -cp "target/patched:target/tools:$teavm" Compile target/ported.jar target/site "${1:-SIMPLE}" WEBASSEMBLY_GC ${2:-}
unzip -q -o -j "$(tr ':' '\n' < target/teavm.txt | grep teavm-core)" org/teavm/backend/wasm/wasm-gc-runtime.min.js -d target
cp target/wasm-gc-runtime.min.js target/site/client.wasm-runtime.js
cp page/* target/site/
rm -rf target/res && mkdir -p target/res && unzip -q -o ../ios/target/client-ios.jar -x '*.class' 'META-INF/*' 'bundled/sprites/*' -d target/res
# what `just client build` stamps in the jar: the build, and the public half of the worlds' login key
echo "$(git rev-parse --short HEAD)$(git diff --quiet HEAD -- .. || echo -dirty)" > target/res/academy-build.txt
echo "${ACADEMY_LOGIN_MODULUS:-$(uv run -q --script ../deploy/config.py get login_modulus)}" > target/res/academy-login-key.txt
unzip -q -o target/ported.jar academy/tokens.txt -d target/res
python3 tools/pack.py target/site/files.pack ../client/sprites=sprites/ target/res=res/
python3 tools/cachepack.py ../server/data/cache target/site
