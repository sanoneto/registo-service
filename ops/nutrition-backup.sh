#!/usr/bin/env bash
# Source from the existing PostgreSQL backup job. Never place the sidecar in the global rotation.
nutrition_expire() (
  set -euo pipefail
  local root=$1 now file name
  [[ "$root" = /*/nutrition-30d && ! -L "$root" && -d "$root" && $(realpath -e "$root") == "$root" ]] || exit 2
  [[ $(stat -c '%u:%a' "$root") == "$EUID:700" ]] || exit 2
  now=$(date -u +%s)
  shopt -s nullglob
  for file in "$root"/nutrition-*.dump.cms; do
    name=${file##*/}
    [[ "$name" =~ ^nutrition-([1-9][0-9]{9})\.dump\.cms$ && -f "$file" && ! -L "$file" ]] || continue
    if (( now - BASH_REMATCH[1] >= 2592000 )); then
      unlink -- "$file" || exit 3
    fi
  done
)

nutrition_split_dump() (
  set -euo pipefail
  umask 077
  local root=$1 snapshot=$2 out t
  # The caller keeps this exported snapshot open until BOTH pg_dump calls finish.
  [[ "$snapshot" =~ ^[0-9a-fA-F]+-[0-9a-fA-F]+-[0-9]+$ ]] || exit 2
  nutrition_expire "$root" || exit 3
  local -a common=(-U user_postgres -d postgres --role=pa_backup_pg --lock-wait-timeout=5s -Fc "--snapshot=$snapshot")
  local -a only=() skip=()
  for t in meal ai_request water_log plus_dev meter_dev invite pilot_usage consent_proof month_count budget_tail budget_stop; do
    only+=("--table=registos.nutrition_$t")
    skip+=("--exclude-table-data=registos.nutrition_$t")
  done
  out="$root/nutrition-$(date -u +%s).dump.cms"
  # Write directly to an exclusive target. No clear text on disk.
  set -C
  if ! db pg_dump "${common[@]}" --data-only --strict-names "${only[@]}" |
    openssl cms -encrypt -binary -stream -aes-256-cbc -outform DER owner.pem recovery.pem >"$out"; then
    echo "Nutrition backup failed. Do not promote this pair." >&2
    exit 4
  fi
  [[ -s "$out" ]] || exit 4
  db pg_dump "${common[@]}" "${skip[@]}" || exit 5
  echo "Nutrition sidecar: ${out##*/}" >&2
)

# Caller provides db (pg_dump), db_input (stdin-enabled docker exec) and enc.
nutrition_backup_pair() (
  set -euo pipefail
  local snapshot
  coproc HOLD { db_input psql -U user_postgres -XAtq -v ON_ERROR_STOP=1 -d postgres; }
  local pid=$HOLD_PID
  echo 'begin isolation level repeatable read read only; select pg_export_snapshot();' >&"${HOLD[1]}"
  read -r -t 30 snapshot <&"${HOLD[0]}"
  nutrition_split_dump "$1" "$snapshot" | enc pg
  echo 'rollback;' >&"${HOLD[1]}"
  echo '\q' >&"${HOLD[1]}"
  wait "$pid"
)
