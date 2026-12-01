#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/config.sh"
export INTERVAL_MS DURATION_S RUN_ID OUT_DIR JOULARCORE_LIB
mkdir -p "$OUT_DIR"

"$ROOT/scripts/enable-rapl.sh"

(cd "$ROOT" && ./gradlew -q installDist)
[[ " $SAMPLERS " == *" c "* ]] && make -C "$ROOT/c"

# record the settings for this run
printf 'INTERVAL_MS=%s\nDURATION_S=%s\nPAUSE_S=%s\nRUNS=%s\nSAMPLERS=%s\nPHASES=%s\nLOAD_CMD=%s\n' \
  "$INTERVAL_MS" "$DURATION_S" "$PAUSE_S" "$RUNS" "$SAMPLERS" "$PHASES" "$LOAD_CMD" > "$OUT_DIR/meta.txt"

load_pid=""
trap '[[ -n "$load_pid" ]] && kill "$load_pid" 2>/dev/null || true' EXIT   # stop load on Ctrl+C

BASE_DIR="$OUT_DIR"
for ((r = 1; r <= RUNS; r++)); do
  order="$SAMPLERS"
  (( r % 2 == 0 )) && order=$(echo $SAMPLERS | tr ' ' '\n' | tac | tr '\n' ' ')

  for phase in $PHASES; do
    export OUT_DIR="$BASE_DIR/run-$r/$phase"
    mkdir -p "$OUT_DIR"
    echo "== run $r/$RUNS, $phase: $order"

    for s in $order; do
      if [[ "$phase" == load ]]; then
        $LOAD_CMD > /dev/null 2>&1 &
        load_pid=$!
        sleep "$LOAD_WARMUP_S"
      fi

      echo "running $s..."
      "$ROOT/scripts/run_$s.sh"

      if [[ -n "$load_pid" ]]; then
        kill "$load_pid"; wait "$load_pid" 2>/dev/null || true
        load_pid=""
      fi
      echo "cooling down..."
      sleep "$PAUSE_S"
    done
  done
done
echo "results in $BASE_DIR"