#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
exec nix develop "$ROOT_DIR" -c bash -c 'cd "$1"; shift; exec gradle -Pandroid.aapt2FromMavenOverride="$AAPT2_OVERRIDE" "$@"' -- "$ROOT_DIR" "$@"
