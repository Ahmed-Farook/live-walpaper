#!/bin/sh
# Stamps website/app/sw.js with a version made from the files it keeps, so browsers notice a change.
# With --check it only says whether the stamp is up to date.
cd "$(dirname "$0")/../website" || exit 1
V=$( (cat vercel.json app/index.html app/app.css app/app.js app/store.js app/sync.js app/calendar.js app/quick.js app/manifest.webmanifest app/icon-*.png assets/scene.js assets/icon.png; sed "s/VERSION = '[^']*'//" app/sw.js) | shasum -a 256 | cut -c1-10)
if [ "$1" = --check ]; then grep -q "VERSION = '$V'" app/sw.js; exit; fi
sed "s/VERSION = '[^']*'/VERSION = '$V'/" app/sw.js > app/sw.tmp && mv app/sw.tmp app/sw.js && echo "$V"
