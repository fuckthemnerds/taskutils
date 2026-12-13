#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VAULT_DIR="${1:-/home/sisyphus/Storage-Syncthing/obsidian/MyVault}"
PLUGIN_DIR="$VAULT_DIR/.obsidian/plugins/taskutil"
COMMUNITY_PLUGINS="$VAULT_DIR/.obsidian/community-plugins.json"

mkdir -p "$PLUGIN_DIR"
cp "$SCRIPT_DIR/manifest.json" "$PLUGIN_DIR/manifest.json"
cp "$SCRIPT_DIR/main.js" "$PLUGIN_DIR/main.js"
cp "$SCRIPT_DIR/styles.css" "$PLUGIN_DIR/styles.css"

if [[ -f "$COMMUNITY_PLUGINS" ]]; then
  if ! grep -q '"taskutil"' "$COMMUNITY_PLUGINS"; then
    tmp_file="$(mktemp)"
    awk '
      BEGIN { inserted = 0 }
      /\]/ && !inserted {
        sub(/\]/, "  ,\"taskutil\"\n]")
        inserted = 1
      }
      { print }
    ' "$COMMUNITY_PLUGINS" > "$tmp_file"
    # Clean up formatting if array had a trailing element on previous line
    sed -i ':a;N;$!ba;s/\n  ,"taskutil"/,\n  "taskutil"/g' "$tmp_file"
    mv "$tmp_file" "$COMMUNITY_PLUGINS"
  fi
else
  printf '[\n  "taskutil"\n]\n' > "$COMMUNITY_PLUGINS"
fi

echo "Installed TaskUtil Obsidian plugin to $PLUGIN_DIR"
