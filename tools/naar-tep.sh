#!/usr/bin/env bash
# Zet over naar Tep wat de tablet met de telefoon deelt: de motor met de feitjes (kern/), en de letters en pictogrammen.
# Gebruik: tools/naar-tep.sh [map van tep], standaard ../tep. Daarna in Tep testen en daar een versie maken.
set -euo pipefail
cd "$(dirname "$0")/.."
TO="$(cd "${1:-../tep}" && pwd)/wisk"
[ -f "$TO/build.gradle.kts" ] || { echo "Geen module wisk in $(dirname "$TO")"; exit 1; }
[ -z "$(git status --porcelain kern app/src/main/res)" ] || { echo "Eerst committen: Tep onthoudt van welke versie dit is."; exit 1; }

rm -rf "$TO/src"
mkdir -p "$TO/src/main/res/font" "$TO/src/main/res/drawable"
cp -R kern/src/. "$TO/src/"
# In Tep zitten meer apps bij elkaar: daar krijgt elk plaatje en elke letter een eigen voorvoegsel.
for f in app/src/main/res/font/{gabarito,figtree}_*.ttf; do cp "$f" "$TO/src/main/res/font/wisk_$(basename "$f")"; done
for f in app/src/main/res/drawable/cat_*.xml app/src/main/res/drawable/ic_{knew,deeper,broader,ask,other,undo,right,wrong,minus,plus}.xml; do
  cp "$f" "$TO/src/main/res/drawable/wisk_$(basename "$f")"
done
cat > "$TO/LEESMIJ.md" <<TXT
Deze map komt uit Wisk (\`kern/\` in constantdynamics/wisk, met de letters en pictogrammen van de app) en wordt overgezet met
\`tools/naar-tep.sh\`. Pas hem daar aan, niet hier. Laatste keer: $(git rev-parse --short HEAD).
TXT
echo "Overgezet naar $TO"
