#!/bin/sh
# Switches syncing on in the builds. Give it the file Google offers when you create the "Desktop app" client:
#   sh tools/google-setup.sh ~/Downloads/client_secret_….json
# It goes into ~/.gradle/gradle.properties for builds on this computer, and into the repo's Actions secrets
# for those on GitHub. Nothing is written to the project itself.
set -e
[ -f "$1" ] || { echo "Usage: sh tools/google-setup.sh client_secret_….json"; exit 1; }
field() { python3 -I -c 'import json,sys; print(json.load(open(sys.argv[1]))["installed"][sys.argv[2]])' "$file" "$1"; }
file=$1
id=$(field client_id) || { echo "That isn't a Desktop app client. Create one of that type and try its file."; exit 1; }
secret=$(field client_secret)
props="$HOME/.gradle/gradle.properties"
mkdir -p "$HOME/.gradle"
touch "$props"
kept=$(grep -v '^googleClient\(Id\|Secret\)=' "$props" || true)
printf '%s\n' "$kept" "googleClientId=$id" "googleClientSecret=$secret" | sed '/^$/d' > "$props.new"
chmod 600 "$props.new"
mv "$props.new" "$props"
repo=$(git -C "$(dirname "$0")" remote get-url origin | sed 's/.*github.com[:/]//; s/\.git$//')
printf %s "$id" | gh secret set UPHILL_GOOGLE_ID -R "$repo"
printf %s "$secret" | gh secret set UPHILL_GOOGLE_SECRET -R "$repo"
echo "Done. Syncing is part of the next build."
