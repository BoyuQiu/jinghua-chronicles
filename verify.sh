#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java tools/CompileCore.java "$out"
java -cp "$out:core/src/test/resources" game.jinghua.core.WorldTest
