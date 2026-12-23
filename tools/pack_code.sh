#!/usr/bin/env bash
# Archive légère du code suivi par git : ni images, ni vidéos, ni gros fichiers. Ajoute FICHIERS.txt (lignes et noms).
set -euo pipefail
OUT="$(realpath -m "$1")"
W="$(mktemp -d)"
git ls-files -z | while IFS= read -r -d '' f; do
  case "$f" in *.webp|*.png|*.jpg|*.jpeg|*.gif|*.mp4|*.mp3|*.apk|*.jar|*.tpk|*.wgt|*.zip|*.p12|*.ttf) continue;; esac
  if [ "$(stat -c %s "$f")" -gt 400000 ]; then continue; fi
  mkdir -p "$W/$(dirname "$f")"; cp "$f" "$W/$f"
done
( cd "$W" && find . -type f -printf '%P\0' | sort -z | xargs -0 wc -l | grep -v ' total$' > /tmp/FICHIERS.txt && mv /tmp/FICHIERS.txt . )
tar -czf "$OUT" -C "$W" .
