#!/usr/bin/env bash

set -uo pipefail

CONTAINER=${OJ_PG_CONTAINER:-oj-postgres}
DB=${OJ_DB_NAME:-ojdb}
THU_MUC=${OJ_BACKUP_DIR:-$HOME/oj-backup/$DB}
NGUOI_DUNG=${OJ_DB_DUMP_USER:-ojuser}
DB_TAM=${DB}_dientap
RTO_GIAY=${OJ_RTO_SECONDS:-1800}

loi()   { echo "✗ $*" >&2; exit 1; }
ok()    { echo "✓ $*"; }
luu_y() { echo "  ! $*"; }

xoa_tam() {
    docker exec "$CONTAINER" dropdb -U "$NGUOI_DUNG" --if-exists --force "$DB_TAM" >/dev/null 2>&1
}

dem() {
    docker exec "$CONTAINER" psql -U "$NGUOI_DUNG" -d "$1" -tAc \
        "SELECT count(*) FROM $2" 2>/dev/null | tr -d ' \r'
}

that=0
file=""
for a in "$@"; do
    case "$a" in
        --that) that=1 ;;
        -*) loi "Tham số lạ: $a" ;;
        *)  file=$a ;;
    esac
done

[ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null)" = true ] \
    || loi "Container $CONTAINER không chạy."

if [ -z "$file" ]; then
    file=$(ls -t "$THU_MUC/gio"/oj-*.dump 2>/dev/null | head -1)
    [ -n "$file" ] || loi "Không có bản sao lưu nào trong $THU_MUC/gio. Chạy ./scripts/sao-luu-db.sh trước."
fi
[ -f "$file" ] || loi "Không thấy file $file"

echo "Bản sao lưu: $file"
echo "             $(du -h "$file" | cut -f1) · tạo lúc $(date -r "$file" '+%Y-%m-%d %H:%M:%S')"
echo

if [ "$that" -eq 1 ]; then
    echo "⚠️  KHÔI PHỤC THẬT: nội dung của bản sao lưu trên sẽ thay vào '$DB'."
    echo "    Mọi bài nộp sau mốc $(date -r "$file" '+%H:%M') sẽ không còn trong đó."
    echo "    Database đang có không bị xoá: nó được giữ lại dưới một tên khác."
    echo
    noi=$(docker exec "$CONTAINER" psql -U "$NGUOI_DUNG" -d postgres -tAc \
        "SELECT string_agg(DISTINCT coalesce(nullif(application_name, ''), '?'), ', ')
           FROM pg_stat_activity WHERE datname = '$DB' AND backend_type = 'client backend'" 2>/dev/null)
    [ -z "$noi" ] || loi "Còn chương trình đang nối vào '$DB': $noi. Tắt nó rồi chạy lại.
  ('PostgreSQL JDBC Driver' là API. Trên host tắt bằng: ./scripts/khoi-dong-api.sh go)"
    # Worker không nối vào database nên phải hỏi riêng: nó còn giữ kết quả chưa gửi, mà id bài nộp sắp được cấp lại.
    [ "$(docker inspect -f '{{.State.Running}}' oj-worker 2>/dev/null)" != true ] \
        || loi "oj-worker còn chạy. Tắt nó rồi chạy lại: docker stop oj-worker"
    [ -t 0 ] || loi "Không có terminal. Khôi phục thật chỉ chạy khi có người xác nhận."
    printf "    Gõ đúng tên database để xác nhận (%s): " "$DB"
    read -r tra_loi
    [ "$tra_loi" = "$DB" ] || loi "Không khớp. Không làm gì cả."
    echo
fi

echo "── Dựng bản sao vào '$DB_TAM' (KHÔNG đụng '$DB') ──"
bat_dau=$(date +%s)
xoa_tam
# Ba phần: bản mới, WAL của nó, và WAL ấy trong kho. Hết đĩa giữa chừng thì Postgres có thể tắt, không chỉ lệnh này hỏng.
# shortcut: tính theo database đang có; nó vừa bị xoá sạch thì con số quá nhỏ, khi ấy phải tính theo tệp dump.
can=$(docker exec "$CONTAINER" psql -U "$NGUOI_DUNG" -d postgres -tAc \
    "SELECT pg_database_size(oid) * 3 / 1048576 FROM pg_database WHERE datname = '$DB'" 2>/dev/null | tr -d ' \r')
# Hỏi cả máy lẫn container rồi lấy số nhỏ hơn: kho WAL nằm trên máy, và đĩa ảo của container có thể báo trống nhiều hơn thật.
con=$({ df -Pk "$HOME"; docker exec "$CONTAINER" sh -c 'df -Pk "$PGDATA"'; } 2>/dev/null \
    | awk '$4 ~ /^[0-9]+$/ && (!n++ || $4 + 0 < m) { m = $4 + 0 } END { print int(m / 1024) }')
[ "$con" -ge "${can:-0}" ] \
    || loi "Ổ đĩa còn trống $con MB, dựng bản sao cần $can MB. Dọn chỗ rồi chạy lại; '$DB' chưa bị đụng tới."
docker exec "$CONTAINER" createdb -U "$NGUOI_DUNG" "$DB_TAM" || loi "Không tạo được $DB_TAM"

log=$(mktemp)
# Không dùng --no-owner: Flyway có thể chạy bằng role riêng, bảng sai chủ là API không lên được.
docker exec -i "$CONTAINER" pg_restore -U "$NGUOI_DUNG" -d "$DB_TAM" < "$file" 2>"$log"
ma=$?
giay=$(( $(date +%s) - bat_dau ))

echo
if [ "$ma" -ne 0 ]; then
    luu_y "pg_restore thoát $ma với $(grep -ci 'error' "$log") dòng lỗi:"
    { grep -i 'error' "$log" || cat "$log"; } | head -5 | sed 's/^/     /'
fi
rm -f "$log"

echo "── Số dòng ──"
hong=0
[ "$ma" -eq 0 ] || hong=1
printf "  %-16s %10s %10s\n" "bảng" "khôi phục" "đang chạy"
for bang in users problems testcases submissions judge_runs judge_hosts; do
    a=$(dem "$DB_TAM" "$bang"); a=${a:-?}
    b=$(dem "$DB" "$bang")
    # Khôi phục thật lên máy trắng: chưa có gì để so thì không tính là hỏng.
    [ "$that" -eq 0 ] || b=${b:--}
    b=${b:-?}
    dau=" "
    ghi_chu=""
    case "$a:$b" in
        "?:"*)       dau="✗"; hong=1 ;;
        0:0 | 0:-)   ;;
        0:*)         dau="✗"; hong=1 ;;
        *:[0-9]*)    [ $((a * 2)) -ge "$b" ] || { dau="!"; ghi_chu="  ← chưa tới một nửa"; } ;;
    esac
    printf "%s %-16s %10s %10s%s\n" "$dau" "$bang" "$a" "$b" "$ghi_chu"
done

echo
echo "── Thời gian restore: ${giay}s (RTO cho phép ${RTO_GIAY}s) ──"
if [ "$giay" -gt "$RTO_GIAY" ]; then
    luu_y "Vượt R5. Phần restore một mình đã hết ngân sách, chưa tính thời gian con người."
fi

if [ "$that" -eq 1 ]; then
    echo
    if [ "$hong" -ne 0 ]; then
        xoa_tam
        luu_y "Chạy lại với bản sao khác: OJ_DB_NAME=$DB $0 --that <file.dump>"
        loi "KHÔI PHỤC KHÔNG TRỌN VẸN — '$DB' vẫn y như trước khi chạy lệnh này."
    fi

    co_cu=$(dem postgres "pg_database WHERE datname = '$DB'")
    cu="${DB}_cu_$(date '+%Y%m%d_%H%M%S')"
    # Một transaction: đổi được cả hai tên hoặc không tên nào. Còn ai nối vào thì Postgres tự từ chối.
    if ! docker exec -i "$CONTAINER" psql -U "$NGUOI_DUNG" -d postgres -q -v ON_ERROR_STOP=1 \
        -v db="$DB" -v tam="$DB_TAM" -v cu="$cu" -v co_cu="$co_cu" <<'SQL'
BEGIN;
\if :co_cu
ALTER DATABASE :"db" RENAME TO :"cu";
\endif
ALTER DATABASE :"tam" RENAME TO :"db";
COMMIT;
SQL
    then
        xoa_tam
        loi "Không đổi được tên, lý do ở ngay trên. '$DB' vẫn y như trước khi chạy lệnh này."
    fi
    ok "Đã khôi phục '$DB'."
    echo
    echo "  Ba việc còn lại, đúng thứ tự:"
    echo "   1. đổi OJ_JWT_SECRET trong .env — id người dùng sắp được cấp lại, token cũ của người này sẽ vào tài khoản người khác"
    echo "   2. bật lại API rồi worker. Trên host: ./scripts/khoi-dong-api.sh cai && docker start oj-worker"
    echo "   3. OJ_BACKUP_MIN_RATIO=0 OJ_DB_NAME=$DB ./scripts/sao-luu-db.sh — bản sao đầu tiên của đời sống mới, nhỏ hơn bản trước cũng nhận"
    if [ "$co_cu" = 1 ]; then
        echo
        luu_y "Dữ liệu trước khi khôi phục còn nguyên trong database '$cu', và vẫn chiếm chỗ."
        echo "    Chắc chắn không cần nữa thì xoá: docker exec $CONTAINER dropdb -U $NGUOI_DUNG $cu"
    fi
    exit 0
fi

xoa_tam
if [ "$hong" -ne 0 ]; then
    loi "Diễn tập HỎNG. BẢN SAO LƯU NÀY KHÔNG KHÔI PHỤC TRỌN VẸN ĐƯỢC."
fi
ok "Diễn tập đạt. Bản sao lưu này khôi phục được, DB tạm đã dọn."
