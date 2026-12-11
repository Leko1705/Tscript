#!/usr/bin/env bash
# Runs the test programs of the reference implementation (https://github.com/TGlas/tscript)
# against this implementation and writes a report. Requires git, node (22+), python3 and a JDK.
#
#   scripts/reference-tests/run.sh [work directory]
#
# Not all differences are errors: the reference implementation reports some errors while
# parsing that are runtime errors here (and vice versa), and some features differ on purpose
# (e.g. dictionary keys, truthiness, see "whats new.md").
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../.." && pwd)"
work="${1:-$repo/build/reference-tests}"
mkdir -p "$work"
if [ ! -d "$work/tscript" ]; then
  git clone --depth 1 https://github.com/TGlas/tscript.git "$work/tscript"
fi
tests="$work/tscript/src/lang/tests/tests.ts"
sed -e 's#^import { Version } from "../version";#const Version = {major: 1, minor: 0, patch: 0, type: null, day: 1, month: 1, year: 2025, full(){return "";}};#' \
    -e 's#^import { test_lattice_craft } from "./test_lattice_craft";#const test_lattice_craft = null;#' \
    "$tests" > "$work/tests.ts"
rm -rf "$work/cases"
node --experimental-strip-types "$here/extract.mjs" "$work/tests.ts" "$work/cases"
(cd "$repo" && ./gradlew -q installDist)
python3 "$here/run.py" "$work" "$repo/build/install/Tscript9-with-JIT/bin/Tscript9-with-JIT"
echo "report: $work/report.txt"
