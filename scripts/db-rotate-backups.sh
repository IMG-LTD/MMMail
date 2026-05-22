#!/usr/bin/env bash
set -euo pipefail

# Retain the most recent N backups under $ROOT_DIR/backups by directory name
# (lexicographic descending). Sort by name, not mtime — restore operations
# bump mtime and would otherwise hide old data.

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BACKUP_DIR="${1:-$ROOT_DIR/backups}"
RETAIN="${MMMAIL_BACKUP_RETAIN:-7}"

if [[ ! -d "$BACKUP_DIR" ]]; then
  echo "backup directory not found: $BACKUP_DIR" >&2
  exit 0
fi

if ! [[ "$RETAIN" =~ ^[0-9]+$ ]] || (( RETAIN < 1 )); then
  echo "MMMAIL_BACKUP_RETAIN must be a positive integer (got '$RETAIN')" >&2
  exit 1
fi

mapfile -t entries < <(
  find "$BACKUP_DIR" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' \
    | LC_ALL=C sort -r
)

if (( ${#entries[@]} <= RETAIN )); then
  echo "[db-rotate-backups] $BACKUP_DIR has ${#entries[@]} backup(s); retention $RETAIN — nothing to prune"
  exit 0
fi

retained=()
removed=()
for entry in "${entries[@]}"; do
  if (( ${#retained[@]} < RETAIN )); then
    retained+=("$entry")
    continue
  fi
  candidate="$BACKUP_DIR/$entry"
  manifest="$candidate/manifest.txt"
  # Defense in depth: refuse to remove a backup whose manifest does not
  # contain a directory marker matching the candidate dirname.
  if [[ -f "$manifest" ]]; then
    if grep -q "^directory=${entry}$" "$manifest" || ! grep -q "^directory=" "$manifest"; then
      rm -rf -- "$candidate"
      removed+=("$entry")
    else
      echo "[db-rotate-backups] skipping $entry: manifest.txt directory marker mismatch" >&2
    fi
  else
    rm -rf -- "$candidate"
    removed+=("$entry")
  fi
done

echo "[db-rotate-backups] retained ${#retained[@]}: ${retained[*]}"
if (( ${#removed[@]} > 0 )); then
  echo "[db-rotate-backups] removed ${#removed[@]}: ${removed[*]}"
fi
