#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/config.sh"
"$ROOT/build/install/EnergyBenchmarking/bin/EnergyBenchmarking" \
  java "$INTERVAL_MS" "$DURATION_S" "$OUT_DIR/java.csv"