#!/bin/sh
# Prints the update.json to commit to main once a release is public. The apps only install a file that
# matches its checksum here, so point it at the very files that were uploaded.
# Usage: tools/update-json.sh v1.7.0 notes.md folder-with-the-four-files > update.json
set -eu
python3 - "$1" "$2" "$3" <<'PY'
import hashlib, json, os, sys
files = ["Uphill-Android.apk", "Uphill-Windows.exe", "Uphill-Mac-Apple-Silicon.dmg", "Uphill-Mac-Intel.dmg"]
notes = open(sys.argv[2], encoding="utf-8").read().strip().split("\n")[0]
def digest(name):
    with open(os.path.join(sys.argv[3], name), "rb") as f: return "sha256:" + hashlib.sha256(f.read()).hexdigest()
print(json.dumps({"tag_name": sys.argv[1], "body": notes, "assets": [{"name": f, "digest": digest(f)} for f in files]}, indent=2))
PY
