#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java tools/CompileCore.java "$out"
java -Xmx512m -cp "$out" game.jinghua.core.PlaytestProbe "$@"
