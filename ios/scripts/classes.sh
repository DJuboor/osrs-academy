#!/usr/bin/env bash
# The phone's Java, compiled: sourced by build.sh (the app) and jvm.sh (the same classes on this Mac's JVM, to look at
# without a simulator). Leaves target/awt (the AWT stand-in written by hand, with the RuneScape fonts' pictures),
# target/awt-stubs (the Swing the client names, generated to do nothing) and target/client-ios.jar (the client's own
# classes, its calls to missing JDK methods pointed at academy.awt.Compat), and the variables the two scripts use.
export JAVA_HOME="${ACADEMY_JAVA_HOME:-$(/usr/libexec/java_home -v 21)}"
export PATH="$JAVA_HOME/bin:$PATH"
V=3.0.1 R=target/robovm-3.0.1
if [ ! -d "$R" ]; then # MobiVM's distribution (the compiler, its runtime and the iOS bindings), from Maven Central
  mvn -q -B dependency:get -Dartifact=com.mobidevelop.robovm:robovm-dist:$V:tar.gz -Dtransitive=false
  mkdir -p target && tar xzf ~/.m2/repository/com/mobidevelop/robovm/robovm-dist/$V/robovm-dist-$V.tar.gz -C target
fi
export ROBOVM_HOME="$PWD/$R"
compiler="$R/lib/robovm-dist-compiler.jar" rt="$R/lib/robovm-rt.jar" ios="$R/lib/robovm-cocoatouch.jar:$R/lib/robovm-objc.jar"
client=../client/target/client-1.0.0-classes.jar
# the client's runtime libraries, without the desktop-only ones (OpenGL, the Swing look, compile-time and test jars)
(cd ../client && mvn -q -B -f client.xml dependency:build-classpath -Dmdep.includeScope=runtime -Dmdep.outputFile="$OLDPWD/target/libs.txt" >/dev/null)
libs=$(tr ':' '\n' < target/libs.txt | grep -v -E '/(flatlaf|lombok|gluegen|jogl|junit|hamcrest)[^/]*$' | paste -sd: -)
rm -rf target/awt target/awt-stubs target/gen-src target/stubs-src target/tools
mkdir -p target/awt target/awt-stubs target/tools target/tmp
javac -nowarn -cp "$compiler" -d target/tools tools/Backport.java tools/Stubs.java tools/FontAtlas.java
# the RuneScape fonts as the desktop draws them, for the stand-in to draw text with (no window: headless)
java -Djava.awt.headless=true -Djava.io.tmpdir="$PWD/target/tmp" -cp target/tools FontAtlas "$client" target/gen-src/academy/awt/FontData.java
javac -source 8 -target 8 -Xlint:-options -nowarn -bootclasspath "$rt" -d target/awt $(find awt target/gen-src -name '*.java')
# the desktop classes the client names and the stand-in has not (Swing): written out to do nothing
java -Djava.awt.headless=true -cp "target/tools:$compiler" Stubs "$client" "target/awt:$rt:$libs" target/stubs-src
javac -source 8 -target 8 -Xlint:-options -nowarn -bootclasspath "target/awt:$rt" -d target/awt-stubs $(find target/stubs-src -name '*.java')
# the client's calls to JDK methods this runtime lacks, pointed at academy.awt.Compat
java -cp "target/tools:$compiler" Backport "$client" target/client-ios.jar "target/awt:target/awt-stubs:$rt:$libs"
client=target/client-ios.jar
