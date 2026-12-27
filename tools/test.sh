#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
source tools/markdown.sh
mkdir -p build/test
javac --release 8 -encoding UTF-8 -classpath "$MD_CP:${BC_JAR:?Set BC_JAR to bcprov-jdk18on-1.87.jar}" -d build/test $(find domain/src index/src vault/src text/src -name '*.java') tests/BookTest.java tests/DiagramTest.java tests/SchemaTest.java tests/ReadingTest.java tests/RotationTest.java tests/IndexTest.java tests/RecoveryTest.java
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.tests.BookTest
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.tests.DiagramTest
java -Xmx256m -classpath "build/test:$BC_JAR" ink.suibi.vault.SchemaTest
java -Xmx256m -classpath "build/test:$BC_JAR:$MD_CP" ink.suibi.tests.ReadingTest
java -Xmx256m -classpath "build/test:$BC_JAR:$MD_CP" ink.suibi.tests.RotationTest
java -Xmx256m -classpath "build/test:$BC_JAR:$MD_CP" ink.suibi.tests.IndexTest
java -Xmx256m -classpath "build/test:$BC_JAR:$MD_CP" ink.suibi.tests.RecoveryTest
