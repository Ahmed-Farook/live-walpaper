#!/bin/sh
# Prints the update.json to commit to main once a release is public. Usage: tools/update-json.sh v1.6.0 notes.md > update.json
set -eu
python3 - "$1" "$2" <<'PY'
import json, sys
files = ["Uphill-Android.apk", "Uphill-Windows.exe", "Uphill-Mac-Apple-Silicon.dmg", "Uphill-Mac-Intel.dmg"]
notes = open(sys.argv[2], encoding="utf-8").read().strip().split("\n")[0]
print(json.dumps({"tag_name": sys.argv[1], "body": notes, "assets": [{"name": f} for f in files]}, indent=2))
PY
