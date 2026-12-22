#!/usr/bin/env bash
set -uo pipefail

O_DAY=$(dirname "$0")

loi() { echo "✗ $(date '+%F %T') $*" >&2; }
ok()  { echo "✓ $(date '+%F %T') $*"; }

hong=0

kiem() {
    local ten=$1 ra
    shift
    ra=$("$@" 2>&1) && return
    loi "HỎNG: $ten"
    echo "$ra" | sed 's/^/     /' >&2
    hong=1
}

kiem "WAL vào kho" "$O_DAY/kiem-wal.sh"
kiem "pg_dump mỗi 15 phút" "$O_DAY/sao-luu-db.sh" --kiem
kiem "base backup mỗi đêm" "$O_DAY/sao-luu-goc.sh" --kiem
kiem "testdata mỗi đêm" "$O_DAY/sao-luu-testdata.sh" --kiem

[ "$hong" -eq 0 ] || exit 1

tra_loi=$(curl -fsS -m 10 --retry 3 "${OJ_BACKUP_PING_URL:-}" 2>&1)
if [ "$tra_loi" != "OK" ]; then
    loi "Bốn phép kiểm đều đạt nhưng không gửi được nhịp tới OJ_BACKUP_PING_URL: $tra_loi"
    exit 1
fi
ok "Bốn phép kiểm đều đạt, đã gửi nhịp."
