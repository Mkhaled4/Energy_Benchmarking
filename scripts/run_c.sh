#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/config.sh"
"$ROOT/c/sampler" "$INTERVAL_MS" "$DURATION_S" "$OUT_DIR/c.csv"