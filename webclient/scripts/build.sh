#!/usr/bin/env bash
# The browser client, built into target/site: the client's classes and an AWT written small (awt), ported (tools/Port) and
# compiled by TeaVM. build.sh [SIMPLE|ADVANCED|FULL] [debug]; FAST=1 keeps the client's own jar and the AWT's classes as they are.
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME="${ACADEMY_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
export PATH="$JAVA_HOME/bin:$PATH"
unset JAVA_TOOL_OPTIONS
mkdir -p target/site && rm -f target/site/build.txt # place.sh's word for what is here
[ -f target/teavm.txt ] || mvn -q -B dependency:build-classpath -Dmdep.outputFile="$PWD/target/teavm.txt"
teavm="$(cat target/teavm.txt)" lib="$(tr ':' '\n' < target/teavm.txt | grep teavm-classlib)"
# the Java 8 class library the client is compiled against here: MobiVM's, small and Android's in what it has
rt=~/.m2/repository/com/mobidevelop/robovm/robovm-rt/3.0.1/robovm-rt-3.0.1.jar
[ -f "$rt" ] || mvn -q -B dependency:get -Dartifact=com.mobidevelop.robovm:robovm-rt:3.0.1 -Dtransitive=false
rm -rf target/tools target/jre target/web && mkdir -p target/tools target/jre target/web
javac -nowarn -cp "$teavm" -d target/tools tools/*.java
if [ -z "${FAST:-}" ]; then
  [ -n "${CLIENT_BUILT:-}" ] || (cd ../client && mvn -q -B -o -f client.xml -DskipTests package || mvn -q -B -f client.xml -DskipTests package)
  client=../client/target/client-1.0.0-classes.jar
  (cd ../client && mvn -q -B -f client.xml dependency:build-classpath -Dmdep.includeScope=runtime -Dmdep.outputFile="$OLDPWD/target/libs.txt" >/dev/null)
  # the client's libraries without the desktop's own (OpenGL, the Swing look, compile-time and test jars)
  libs=$(tr ':' '\n' < target/libs.txt | grep -v -E '/(flatlaf|lombok|gluegen|jogl|junit|hamcrest)[^/]*$' | paste -sd: -)
  rm -rf target/awt target/awt-stubs target/gen-src target/stubs-src && mkdir -p target/awt target/awt-stubs target/tmp
  # the RuneScape fonts as the desktop draws them, for the AWT to draw text with (no window: headless)
  java -Djava.awt.headless=true -Djava.io.tmpdir="$PWD/target/tmp" -cp target/tools FontAtlas "$client" target/gen-src/academy/awt/FontData.java
  javac -source 8 -target 8 -Xlint:-options -nowarn -bootclasspath "$rt" -d target/awt $(find awt target/gen-src -name '*.java')
  # the desktop classes the client names and the AWT has not (Swing): written out to do nothing
  java -Djava.awt.headless=true -cp "target/tools:$teavm" Stubs "$client" "target/awt:$rt:$libs" target/stubs-src
  javac -source 8 -target 8 -Xlint:-options -nowarn -bootclasspath "target/awt:$rt" -d target/awt-stubs $(find target/stubs-src -name '*.java')
  # the client's calls to JDK methods that library lacks, pointed at academy.awt.Compat
  java -cp "target/tools:$teavm" Backport "$client" target/client.jar "target/awt:target/awt-stubs:$rt:$libs"
fi
mkdir -p target/tools/META-INF/services && echo Reflect > target/tools/META-INF/services/org.teavm.extension.spi.reflection.ReflectionPolicy
javac -source 8 -target 8 -Xlint:-options -nowarn -encoding UTF-8 -bootclasspath "target/awt:target/awt-stubs:$rt" \
  -cp "target/patched:$teavm:target/client.jar:$(cat target/libs.txt)" -sourcepath jre:swing -d target/web $(find jre swing src -name '*.java')
for d in java javax; do mv "target/web/$d" target/jre/; done
all=$(tr ':' '\n' < target/libs.txt | grep -v -E '/(lombok|junit|hamcrest|error_prone|checker-qual|jsr305|j2objc|listenablefuture)[^/]*$')
libs=$(echo "$all" | grep -v -E '/(flatlaf|gluegen|jogl)[^/]*$')
java -Xmx2g -cp "target/tools:$teavm" Port "$lib" target/ported.jar "$(echo "$all" | paste -sd: -)" \
  target/jre,target/awt,target/awt-stubs target/client.jar target/web $libs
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
rm -rf target/res && mkdir -p target/res && unzip -q -o target/client.jar -x '*.class' 'META-INF/*' 'bundled/sprites/*' -d target/res
# what `just client build` stamps in the jar: the build, and the public half of the worlds' login key
echo "${ACADEMY_BUILD:-$(git rev-parse --short HEAD)$(git diff --quiet HEAD -- .. || echo -dirty)}" > target/res/academy-build.txt
echo "${ACADEMY_LOGIN_MODULUS:-$(uv run -q --script ../deploy/config.py get login_modulus)}" > target/res/academy-login-key.txt
unzip -q -o target/ported.jar academy/tokens.txt -d target/res
python3 tools/pack.py target/site/files.pack ../client/sprites=sprites/ target/res=res/
[ -n "${NO_CACHE:-}" ] || python3 tools/cachepack.py ../server/data/cache target/site # build-on.sh packs it here
