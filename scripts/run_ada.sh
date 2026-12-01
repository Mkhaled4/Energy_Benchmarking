#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/config.sh"
JAVA_OPTS="--enable-native-access=ALL-UNNAMED -Djoularcore.lib=$JOULARCORE_LIB" \
"$ROOT/build/install/EnergyBenchmarking/bin/EnergyBenchmarking" \
  ada "$INTERVAL_MS" "$DURATION_S" "$OUT_DIR/ada.csv"