#!/usr/bin/env bash
set -uo pipefail
umask 077

CONTAINER=${OJ_MINIO_CONTAINER:-oj-minio}
BUCKET=oj-testdata
THU_MUC=${OJ_TESTDATA_BACKUP_DIR:-$HOME/oj-backup/testdata}
TRAN_DIA=${OJ_TESTDATA_BACKUP_MAX_DISK:-90}

KHO="$THU_MUC/kho"

loi()   { echo "✗ $*" >&2; }
ok()    { echo "✓ $*"; }
luu_y() { echo "  ! $*"; }
trich() { head -5 | sed 's/^/     /' >&2; }

moc="$THU_MUC/moc-thanh-cong"

if [ "${1:-}" = "--kiem" ]; then
    if [ ! -f "$moc" ]; then
        loi "Chưa từng sao lưu testdata thành công ($moc không tồn tại)."
        exit 1
    fi
    truoc=$(cat "$moc")
    gio=$(( ($(date +%s) - truoc) / 3600 ))
    echo "Bản sao testdata gần nhất: ${gio} giờ trước · $(du -sh "$KHO" | cut -f1)"
    if [ "$gio" -gt 48 ]; then
        loi "Quá 48 giờ. Lý do nằm ở ~/oj-backup/sao-luu-testdata.log"
        exit 1
    fi
    ok "Trong ngưỡng."
    exit 0
fi

case "${1:-}" in
    "" | --khoi-phuc) ;;
    *) loi "Tham số lạ: $1 (chỉ có --kiem, --khoi-phuc)"; exit 1 ;;
esac

if [ "$(docker inspect -f '{{.State.Running}}' "$CONTAINER" 2>/dev/null)" != true ]; then
    loi "Container $CONTAINER không chạy."
    exit 1
fi

mkdir -p "$KHO" || { loi "Không tạo được $KHO"; exit 1; }
find "$KHO" -type f -name '*.part.minio' -delete

tam=$(mktemp -d) || { loi "Không tạo được thư mục tạm"; exit 1; }
trap 'rm -rf "$tam"' EXIT

bien() {
    docker inspect -f '{{range .Config.Env}}{{println .}}{{end}}' "$CONTAINER" | sed -n "s/^$1=//p"
}

chay_mc() {
    MINIO_ROOT_USER=$(bien MINIO_ROOT_USER) MINIO_ROOT_PASSWORD=$(bien MINIO_ROOT_PASSWORD) \
    docker run --rm --network "container:$CONTAINER" --user "$(id -u):$(id -g)" \
        --tmpfs /tmp -e HOME=/tmp -e MINIO_ROOT_USER -e MINIO_ROOT_PASSWORD \
        -v "$KHO:/ban-sao" --entrypoint sh "$(docker inspect -f '{{.Image}}' "$CONTAINER")" -c '
            mc alias set oj http://127.0.0.1:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" >&2 &&
            '"$1" > "$tam/ra" 2> "$tam/loi"
    local ma=$?
    grep -oE '[0-9a-f]{64}' "$tam/ra" | sort -u > "$tam/tren-minio"
    return $ma
}

co_ban_sao() {
    ( cd "$KHO" && find . -type f ) | sed 's|.*/||' | grep -E '^[0-9a-f]{64}$' | sort
}

ban_sao_lanh() {
    ( cd "$KHO" && find . -type f -exec shasum -a 256 {} + ) \
        | awk '{ n = split($2, p, "/"); if ($1 == p[n]) print $1 }' | sort
}

co_ban_sao > "$tam/ban-sao"

if [ "${1:-}" = "--khoi-phuc" ]; then
    if [ ! -s "$tam/ban-sao" ]; then
        loi "Không có bản sao nào trong $KHO."
        exit 1
    fi
    ban_sao_lanh > "$tam/lanh"
    hong=$(comm -23 "$tam/ban-sao" "$tam/lanh")
    if [ -n "$hong" ]; then
        loi "Bản sao có tệp hỏng (nội dung không khớp mã băm). Chưa ghi gì lên MinIO. Bỏ các tệp này ra rồi chạy lại:"
        echo "$hong" | trich
        exit 1
    fi
    if ! chay_mc "mc mb --ignore-existing oj/$BUCKET >&2 &&
            mc mirror --quiet --overwrite /ban-sao oj/$BUCKET >&2 &&
            mc ls --recursive oj/$BUCKET"; then
        loi "Ghi lên MinIO hỏng:"
        tail -5 "$tam/loi" | trich
        exit 1
    fi
    thieu=$(comm -23 "$tam/ban-sao" "$tam/tren-minio")
    if [ -n "$thieu" ]; then
        loi "KHÔI PHỤC KHÔNG TRỌN VẸN. MinIO vẫn thiếu:"
        echo "$thieu" | trich
        exit 1
    fi
    ok "Đã khôi phục $(wc -l < "$tam/ban-sao" | tr -d ' ') tệp lên $CONTAINER/$BUCKET."
    exit 0
fi

dung=$(df -P "$THU_MUC" | awk 'NR==2 {gsub(/%/,"",$5); print $5}')
if [ -n "$dung" ] && [ "$dung" -ge "$TRAN_DIA" ]; then
    loi "Ổ chứa bản sao đã dùng ${dung}% — không chép thêm, đĩa đầy là database dừng. Dọn chỗ, hoặc đổi OJ_TESTDATA_BACKUP_DIR sang ổ ngoài."
    exit 1
fi

if ! chay_mc "mc ls --recursive oj/$BUCKET && mc mirror --quiet oj/$BUCKET /ban-sao >&2"; then
    loi "Chép từ MinIO hỏng:"
    tail -5 "$tam/loi" | trich
    exit 1
fi

mat=$(comm -13 "$tam/tren-minio" "$tam/ban-sao")
if [ -n "$mat" ]; then
    loi "MinIO mất $(echo "$mat" | wc -l | tr -d ' ') tệp mà bản sao còn giữ. Đưa lại bằng: $0 --khoi-phuc"
    echo "$mat" | trich
    exit 1
fi

ban_sao_lanh > "$tam/lanh"
thieu=$(comm -23 "$tam/tren-minio" "$tam/lanh")
if [ ! -s "$tam/tren-minio" ] || [ -n "$thieu" ]; then
    loi "Bản sao KHÔNG đủ. Tệp có trên MinIO mà chưa có bản lành (đã có trong $KHO thì là hỏng: xoá đi rồi chạy lại):"
    echo "${thieu:-kho $BUCKET rỗng}" | trich
    exit 1
fi

date +%s > "$moc"
ok "$(wc -l < "$tam/tren-minio" | tr -d ' ') tệp test đều có bản sao khớp mã băm — $(du -sh "$KHO" | cut -f1) tại $KHO"
case "$THU_MUC" in
    "$HOME"/*) luu_y "Bản sao nằm cùng ổ đĩa với MinIO: hỏng ổ là mất cả hai. nfrplan 5.3 đòi thêm ổ ngoài hoặc cloud." ;;
esac
