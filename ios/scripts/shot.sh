#!/usr/bin/env bash
# The simulator's screen as a PNG, upright. The app is landscape; the picture is turned only when it comes portrait (an
# app on the UIScene life cycle reports its orientation, and the simulator's picture is then landscape already).
set -euo pipefail
cd "$(dirname "$0")/.."
xcrun simctl io "$(cat target/sim.udid)" screenshot "$1" >/dev/null 2>&1
w=$(sips -g pixelWidth "$1" | awk '/pixelWidth/ {print $2}') h=$(sips -g pixelHeight "$1" | awk '/pixelHeight/ {print $2}')
if [ "$h" -gt "$w" ]; then sips -r 270 "$1" >/dev/null; fi
