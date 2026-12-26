#!/usr/bin/env bash
# Source from the project root. Keep the command-line build aligned with :text.
MD_DIR=build/deps/commonmark-0.24.0
mkdir -p "$MD_DIR"
fetch_commonmark_jar() {
  local file="$MD_DIR/$1.jar" hash="$2"
  if [[ ! -f "$file" ]] || ! echo "$hash  $file" | sha256sum --check --status; then
    curl --retry 2 -fsSL "https://repo.maven.apache.org/maven2/org/commonmark/$1/0.24.0/$1-0.24.0.jar" -o "$file"
    echo "$hash  $file" | sha256sum --check --status
  fi
}
fetch_commonmark_jar commonmark 679338e0b7fc15c02d275d598654b01a149893bc28a87992e90123c8d06af25b
fetch_commonmark_jar commonmark-ext-gfm-tables b54dc332f931e6d07c2766144c087b08f3693677e368151a67020b4e95bb4b99
fetch_commonmark_jar commonmark-ext-gfm-strikethrough 7385cb637f04dc4cbda4ddca9c2fcd2af7ac536a50e4c8d2c77f4748bb14bf41
MD_JARS=("$MD_DIR/commonmark.jar" "$MD_DIR/commonmark-ext-gfm-tables.jar" "$MD_DIR/commonmark-ext-gfm-strikethrough.jar")
MD_CP=$(IFS=:; echo "${MD_JARS[*]}")
