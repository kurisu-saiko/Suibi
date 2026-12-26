#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/test
javac --release 8 -encoding UTF-8 -classpath "${BC_JAR:?Set BC_JAR to bcprov-jdk18on-1.87.jar}" -d build/test $(find domain/src vault/src -name '*.java') tests/BookTest.java tests/DiagramTest.java tests/SchemaTest.java
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.tests.BookTest
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.tests.DiagramTest
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.vault.SchemaTest
