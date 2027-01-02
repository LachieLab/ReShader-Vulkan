#!/bin/bash
# The look check: runs the scenes in tools/looks with a pack and holds their screenshots against the numbers
# in tools/looks/<name>.json (tools/lookcheck.py says what is measured and how far it may be off).
# usage: tools/lookcheck.sh <name> [shader pack, a folder or a zip] [--record]
#   <name> is what the numbers are filed under; "pumice" with no pack given runs the pack in shaderpack/Pumice.
#   --record writes the numbers down anew instead of comparing: for a change that is meant to alter the look.
# Run from the project folder with JAVA_HOME set to a JDK 25. Shots and logs go to build/lookcheck/<name>/.
# On a machine with gamescope the game runs in a hidden session on its graphics card; without it, or with
# LOOKCHECK_SOFTWARE=1, under xvfb-run on lavapipe (VK_ICD_FILENAMES, by default /opt/lavapipe/lvp_icd.json).
# LOOKCHECK_SCENES="cave lake" runs those scenes only (not with --record).
# Numbers of one driver are not held against another's: those of a graphics card are filed as <name>-card.json.
# Every scene starts from a fresh copy of one flat world (made by the development server when it is not there),
# so that clouds and the age of the world are the same each time. The player is a spectator: no arm, no falling.
set -u
here=$(cd "$(dirname "$0")" && pwd)
name=${1:?usage: tools/lookcheck.sh <name> [shader pack] [--record]}; shift
pack=; record=
for arg; do [ "$arg" = --record ] && record=1 || pack=$arg; done
[ -z "$pack" ] && pack=shaderpack/Pumice
run=$PWD/run-lookcheck
size=${LOOKCHECK_SIZE:-854 480}; width=${size% *}; height=${size#* }
out=build/lookcheck/$name
seconds=${LOOKCHECK_SECONDS:-1500}
card=
if command -v gamescope > /dev/null && [ -z "${LOOKCHECK_SOFTWARE:-}" ]; then card=-card; fi
numbers=$here/looks/$name$card.json

mkdir -p "$run" build
# Made anew when a scene's building commands (the fourth line) have changed.
stamp=$(sed -s -n 4p "$here"/looks/*.scene | sha256sum | cut -c1-16)
if [ ! -f "$run/world-template/level.dat" ] || [ "$(cat "$run/world-stamp" 2> /dev/null)" != "$stamp" ]; then
	echo "lookcheck: making the world"
	# In the development server's folder, run, as a world of its own; the folder's own settings are put back after.
	mkdir -p run && rm -rf run/lookcheck-world
	log=build/lookcheck-server.log; : > "$log"
	echo eula=true > run/eula.txt
	[ -f run/server.properties ] && mv run/server.properties run/server.properties.lookcheck
	# Flat, its grass at y 119, where the scenes stand: nothing of the land changes when the game's world generation does.
	printf 'level-type=minecraft:flat\ngenerator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:stone","height":182},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}\ngenerate-structures=false\ndifficulty=peaceful\nlevel-seed=1\nlevel-name=lookcheck-world\nonline-mode=false\nview-distance=4\ngamemode=creative\nserver-port=25598\n' > run/server.properties
	# The scenes are built here, once, from the server's console; then it is told to stop.
	{
		for wait in $(seq 300); do grep -q 'Done (' "$log" && break; sleep 1; done
		echo "forceload add 160 144 399 287"; sleep 10
		printf 'gamerule spawn_mobs false\ngamerule advance_time false\ngamerule advance_weather false\nweather clear\n'
		sed -s -n 4p "$here"/looks/*.scene | tr ';' '\n' | grep .
		sleep 5; echo "forceload remove all"; echo stop; sleep 15
	} | timeout 900 ./gradlew --no-daemon --console=plain runServer --args=nogui > "$log" 2>&1
	if grep "not loaded\|Unknown or incomplete\|Incorrect argument\|Too many blocks" "$log"; then echo "lookcheck: a scene could not be built, see $log"; exit 1; fi
	rm -f run/server.properties
	[ -f run/server.properties.lookcheck ] && mv run/server.properties.lookcheck run/server.properties
	[ -f run/lookcheck-world/level.dat ] || { echo "lookcheck: the world was not made, see $log"; exit 1; }
	rm -rf "$run/world-template"
	mv run/lookcheck-world "$run/world-template" && rm -f "$run/world-template/session.lock" "$run/world-template/level.dat_old"
	python3 "$here/lookcheck.py" commands "$run/world-template/level.dat" || exit 1
	echo "$stamp" > "$run/world-stamp"
fi

rm -rf "$out" && mkdir -p "$out/shots"
# scene <label>: runs one scene in a game folder of its own, and puts its shots with the others.
scene() {
	local label=$1 file=$here/looks/$1.scene folder=$run/$name-$1
	local ticks commands views
	ticks=$(sed -n 2p "$file"); commands="gamemode spectator;weather clear;time set 6000;$(sed -n 3p "$file")"; views=$(sed -n 5p "$file")
	rm -rf "$folder" && mkdir -p "$folder/saves" && cp -r "$run/world-template" "$folder/saves/lookcheck"
	printf 'renderDistance:6\nsimulationDistance:5\nenableVsync:false\ninactivityFpsLimit:"minimized"\ntutorialStep:none\nonboardAccessibility:false\n' > "$folder/options.txt"
	# A sixth line sets options of the pack, for what is off by default: in a copy, since they are kept beside the pack.
	local options=$(sed -n 6p "$file") with=$pack
	if [ -n "$options" ]; then
		mkdir -p "$folder/pack" && cp -r "$pack" "$folder/pack/" && with=$folder/pack/$(basename "$pack")
		tr ';' '\n' <<< "$options" > "$with.txt"
	fi
	local game=(./gradlew --no-daemon --console=plain runClient "--args=--graphicsBackend vulkan --width $width --height $height --username lookcheck" "-PreshaderRunDir=$folder" "-PreshaderDev=$(realpath "$with")" -Prs.dev.world=lookcheck "-Prs.dev.commands=$commands" "-Prs.dev.views=$views" "-Prs.dev.viewTicks=$ticks" -Prs.dev.exit=true)
	if [ -n "$card" ]; then
		timeout "$seconds" gamescope --backend headless -W "$width" -H "$height" -- "${game[@]}" > "$out/$label.log" 2>&1
	else
		VK_ICD_FILENAMES=${VK_ICD_FILENAMES:-/opt/lavapipe/lvp_icd.json} timeout "$seconds" xvfb-run -a -s "-screen 0 ${width}x${height}x24" "${game[@]}" > "$out/$label.log" 2>&1
	fi
	grep -q "Dev harness done" "$out/$label.log" || echo "lookcheck: scene $label did not get through, see $out/$label.log"
	grep -h "Could not compile\|Validation Error\|Unknown or incomplete command\|do not have permission" "$out/$label.log" | sort -u | head -5
	for shot in "$folder"/screenshots/dev_*.png; do [ -f "$shot" ] && mv "$shot" "$out/shots/${label}_$(basename "$shot" | cut -c5-)"; done
}
# LOOKCHECK_JOBS scenes at once (default 2; on a graphics card 1), each begun once the one before it has left Gradle behind.
for file in "$here"/looks/*.scene; do
	label=$(basename "$file" .scene)
	case " ${LOOKCHECK_SCENES:-$label} " in *" $label "*) ;; *) continue ;; esac
	while [ "$(jobs -rp | wc -l)" -ge "${LOOKCHECK_JOBS:-$([ -n "$card" ] && echo 1 || echo 2)}" ]; do sleep 1; done
	scene "$label" &
	for wait in $(seq 90); do grep -q "Loading Minecraft" "$out/$label.log" 2> /dev/null && break; sleep 1; done
done
wait
if [ -n "$record" ]; then python3 "$here/lookcheck.py" record "$out/shots" "$numbers"; else python3 "$here/lookcheck.py" check "$out/shots" "$numbers"; fi
