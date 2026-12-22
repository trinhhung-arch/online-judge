# Đổi ảnh kho testdata từ MinIO sang Silo (máy Mac)

Vì sao đổi: [ADR 028](adr/028-minio-doi-sang-silo.md). Silo dùng lại **nguyên** volume
`minio-data` — không export/import từng đối tượng. Toàn bộ việc dưới đây xoay quanh **một quy
tắc**: lưu ảnh MinIO cũ ra file **trước** khi làm bất cứ thứ gì có thể mất nó, vì không kho công
khai nào còn ảnh ấy để kéo lại.

Làm **ngoài giờ thi**. Trong lúc MinIO tắt, đề chưa cache sẽ không chấm được và không upload đề
mới được (`nfrplan.md` 2.4, degraded mode) — đề đã cache ở worker vẫn chấm bình thường. Bản thử
trên máy Windows: gián đoạn khoảng 40 giây.

Mọi lệnh chạy từ gốc repo trên máy chủ, trong **cùng một cửa sổ terminal** (các bước dùng chung
biến `VOL`). Volume ops mượn `postgres:16-alpine` — ảnh đã có sẵn trên host (xem
[`khoi-phuc-pitr.md`](khoi-phuc-pitr.md)); ảnh Silo không có `tar`.

## 1. Lưu ảnh MinIO cũ ra file — BẮT BUỘC, làm trước mọi thứ

```bash
mkdir -p ~/oj-backup/anh
VOL=$(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/data"}}{{.Name}}{{end}}{{end}}' oj-minio)
echo "$VOL"                                   # phải in ra tên volume, ví dụ oj_minio-data
docker tag "$(docker inspect -f '{{.Image}}' oj-minio)" oj-minio-luu:2024-10-13
docker save oj-minio-luu:2024-10-13 | gzip > ~/oj-backup/anh/oj-minio-2024-10-13.tar.gz
gzip -t ~/oj-backup/anh/oj-minio-2024-10-13.tar.gz && ls -lh ~/oj-backup/anh/oj-minio-2024-10-13.tar.gz
```

File phải nặng vài chục MB (bản thử: 92 MB). Nhỏ hơn hẳn, hoặc `gzip -t` báo lỗi, là lưu hỏng —
dừng lại, đừng đi tiếp. Chép thêm một bản ra ổ ngoài: mất file này là không quay lại MinIO được.

## 2. Sao lưu testdata (độc lập với bản chép volume)

```bash
~/oj-backup/bin/sao-luu-testdata.sh
```

Phải ra dòng "… tệp test đều có bản sao khớp mã băm". Đây là lưới an toàn thứ hai: kể cả khi cả
volume lẫn ảnh hỏng, `--khoi-phuc` dựng lại được kho trên ảnh mới.

## 3. Kéo ảnh Silo trong lúc MinIO cũ còn chạy

Giảm thời gian gián đoạn. `docker-compose.yml` đã trỏ Silo sau khi kéo mã mới về.

```bash
docker compose pull minio
```

## 4. Dừng MinIO rồi chép cả volume — lúc nó đã dừng

Chép lúc container còn chạy cho bản sao **không nhất quán**: tiến trình nền của MinIO vẫn ghi
`.minio.sys`.

```bash
docker compose stop minio
docker run --rm -v "$VOL":/data:ro postgres:16-alpine cat /data/.minio.sys/format.json
```

Dòng trên phải chứa `"format":"xl-single"`. Nếu là `"fs"` thì **dừng lại và hỏi người** — bản
`fs` cũ không đổi tại chỗ được, phải export/import (ngoài phạm vi tài liệu này).

```bash
docker run --rm -v "$VOL":/data:ro -v ~/oj-backup/anh:/sao postgres:16-alpine \
    tar -czf /sao/minio-volume-truoc-silo.tar.gz -C /data .
gzip -t ~/oj-backup/anh/minio-volume-truoc-silo.tar.gz && echo "ban chep volume: OK"
```

**Đừng bao giờ `docker compose down -v`** — cờ `-v` xoá volume `minio-data`.

## 5. Đổi sang Silo

```bash
docker compose up -d --no-deps --wait minio
docker compose logs --tail=30 minio
```

`--wait` đợi healthcheck `mc ready local` (Silo chạy được lệnh này) báo khoẻ. Log phải có dòng
`Silo Object Storage Server`. Chưa bật lại gì phụ thuộc cho tới khi bước 6 qua.

## 6. Đối chiếu trước khi mở lại

```bash
~/oj-backup/bin/sao-luu-testdata.sh --kiem
~/oj-backup/bin/sao-luu-testdata.sh
```

Lệnh thứ hai đọc lại **toàn bộ** kho từ Silo và đối chiếu mã băm từng tệp; một tệp đọc ra không
khớp là nó báo và **không** ghi đè bản sao. Cả hai phải ra ✓. Qua rồi thì bật lại API/worker như
thường.

## Quay lại ảnh MinIO cũ

Chỉ khi bước 6 hỏng. Silo có thể đã ghi metadata mới vào `.minio.sys`, nên quay lại đòi trả cả
**bản sao volume ở bước 4**, không chỉ đổi ảnh. Vẫn trong cửa sổ terminal có biến `VOL`:

```bash
docker compose stop minio
docker load < ~/oj-backup/anh/oj-minio-2024-10-13.tar.gz
docker run --rm -v "$VOL":/data -v ~/oj-backup/anh:/sao postgres:16-alpine \
    sh -c 'rm -rf /data/..?* /data/.[!.]* /data/* && tar -xzf /sao/minio-volume-truoc-silo.tar.gz -C /data'
```

Rồi trỏ `docker-compose.yml` về ảnh cũ **đã nạp lại** — sửa dòng `image:` của service `minio`
thành `oj-minio-luu:2024-10-13` (ảnh cũ trên quay.io không kéo lại được nữa), và bật lên:

```bash
docker compose up -d --no-deps --wait minio
```

Sau khi quay lại: đừng chạy Silo trên volume này nữa nếu chưa chép lại bản mới. Mọi đề upload
trong khoảng từ lúc đổi tới lúc quay lại sẽ mất theo bản chụp — đó là lý do làm bước này ngoài
giờ thi và không mở lại API cho tới khi đối chiếu xong.
