#!/bin/bash
# The gate: ReShader's regression checks, to be run before a new build goes out.
# usage: tools/check.sh
# Run from the project folder with JAVA_HOME set to a JDK 25. What it runs:
#   1. the unit tests (./gradlew test), with the packs in CHECK_PACKS also put through the translator;
#   2. the look check of Pumice (tools/lookcheck.sh pumice), against tools/looks/pumice.json;
#   3. the look check of every pack in CHECK_PACKS, a list of <name>=<folder or zip> separated by spaces.
# How distant terrain looks beside the game's own under a pack is checked by Scoria's tools/check.sh, with the
# jar built here as RESHADER_JAR; so is what needs the owner's PC (holes and speed), which comes last there.
# It goes on after a failure and ends with a list; what was not run is listed as such.
# docs/VISUAL-TESTS.md, "Checked against numbers", says what the look check guards and how to add to it.
here=$(cd "$(dirname "$0")" && pwd)
summary=; failed=
run() {
	local what=$1; shift
	echo "=== $what"
	if "$@"; then summary="$summary\nPASS     $what"; else summary="$summary\nFAIL     $what"; failed=1; fi
}
paths=; for entry in ${CHECK_PACKS:-}; do paths="$paths:$(realpath "${entry#*=}")"; done
if [ -n "$paths" ]; then run "unit tests" ./gradlew --console=plain test "-PreshaderTestPacks=${paths#:}"; else run "unit tests" ./gradlew --console=plain test; fi
run "look of pumice" "$here/lookcheck.sh" pumice
if [ -n "${CHECK_PACKS:-}" ]; then
	for entry in $CHECK_PACKS; do run "look of ${entry%%=*}" "$here/lookcheck.sh" "${entry%%=*}" "${entry#*=}"; done
else
	summary="$summary\nNOT RUN  look of other packs (CHECK_PACKS is not set)"
fi
echo "=== regression checks of $(git rev-parse --short HEAD)$(git diff --quiet || echo ' with changes not committed')"
printf "$summary\n" | sed 1d
[ -z "$failed" ]
