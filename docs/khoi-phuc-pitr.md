# Khôi phục Postgres về đúng một thời điểm (PITR)

PITR đưa database về **đúng một giây** do bạn chọn. Nó dùng bản gốc mỗi đêm (`~/oj-backup/goc`)
cộng WAL lưu mỗi phút (`~/oj-backup/wal`), và đòi cùng Postgres 16, cùng kiến trúc CPU. Chuyển sang
máy khác kiến trúc thì dùng bản `pg_dump` ([`scripts/khoi-phuc-db.sh`](../scripts/khoi-phuc-db.sh),
mất tối đa 15 phút).

**Chọn đường đi trước khi gõ lệnh nào:**

| Tình huống | Đường | Cái giá |
|---|---|---|
| Vài bảng bị xoá hoặc sửa nhầm, hệ thống vẫn chạy | **A**: bước 2 → 3 → 4 → 5A → 7 | Không mất bài nộp, không phải dừng gì |
| Hỏng lan rộng, Postgres không lên được, hoặc mất volume | **B**: bước 1 → 2 → 3 → 4 → 5B → 6 → 7 | Mất mọi thứ sau mốc, kể cả bài nộp |
| Diễn tập | bước 2 → 3 → 4 → 7, mốc cách đây vài phút | Không đụng dữ liệu thật |

Mọi lệnh chạy từ gốc repo trên máy chủ, trong **cùng một cửa sổ terminal** (các bước dùng chung biến).

## 1. Dừng ghi (chỉ đường B)

```bash
./scripts/khoi-dong-api.sh go
docker stop oj-worker
docker compose stop postgres
docker compose create postgres
VOL=$(docker inspect -f '{{range .Mounts}}{{if eq .Type "volume"}}{{.Name}}{{end}}{{end}}' oj-postgres)
echo "$VOL"
```

- `go` gỡ API khỏi launchd, nên nó không tự bật lại kể cả khi máy khởi động lại. Đừng `kill` tiến
  trình java: launchd dựng lại ngay.
- Worker phải dừng: nó giữ trong bộ nhớ những kết quả chưa gửi được, mà id bài sau mốc sẽ được cấp
  lại cho bài khác.
- `create` chỉ tạo container, không chạy. **Đừng `up` ở bước này**: nếu volume đã mất, `up` dựng một
  cụm trống và cụm ấy ghi WAL của nó vào kho cũ.
- Dòng cuối phải in ra tên volume.

## 2. Chọn mốc và bản gốc

```bash
ls -l ~/oj-backup/goc
```

```bash
MOC='2026-12-22 14:32:00+07'
GOC=~/oj-backup/goc/goc-20261222-031500.tar.gz
```

- `MOC`: giữ mọi giao dịch tới mốc này, bỏ mọi giao dịch sau nó. **Phải có `+07`**, thiếu là
  Postgres hiểu thành giờ UTC, lệch 7 tiếng. Mất cả cụm thì đặt `MOC=''`: về giao dịch cuối cùng
  còn lưu được.
- `GOC`: bản mới nhất có giờ trong tên **trước** mốc. Chọn nhầm bản sau mốc thì Postgres **không báo
  lỗi**, nó trả về dữ liệu lúc chụp bản gốc.
- Máy giữ 3 bản gốc, và job 03:15 xoá bản cũ nhất cùng WAL của nó. Cần đúng bản ấy thì chép
  `~/oj-backup/goc` và `~/oj-backup/wal` ra chỗ khác trước.

## 3. Dựng Postgres tạm, phát lại WAL tới mốc

Hai lệnh đầu dọn lần thử trước; lần đầu chúng không có gì để xoá.

```bash
docker rm -f oj-pitr
docker volume rm -f oj-pitr
docker run --rm -i -v oj-pitr:/var/lib/postgresql/data postgres:16-alpine \
    sh -c 'tar xzf - -C "$PGDATA" && touch "$PGDATA/recovery.signal"' < "$GOC"
```

**Đường B** chép thêm WAL chưa kịp vào kho từ volume cũ, nhờ đó không mất phút cuối. Volume cũ đã mất
thì lệnh này báo `can't stat`, cứ đi tiếp:

```bash
docker run --rm -v "$VOL":/cu:ro -v oj-pitr:/moi postgres:16-alpine sh -c 'cp -a /cu/pg_wal/. /moi/pg_wal/'
```

Rồi chạy (cả ba đường):

```bash
docker run -d --name oj-pitr -v oj-pitr:/var/lib/postgresql/data -v ~/oj-backup/wal:/wal-archive:ro \
    postgres:16-alpine postgres -c archive_mode=on \
    -c restore_command='gunzip -c /wal-archive/%f.gz > %p' \
    -c recovery_target_action=promote ${MOC:+"--recovery_target_time=$MOC"}
```

- Giữ `:ro` ở kho WAL: bản tạm không được ghi vào lịch sử bạn đang cần.
- Giữ `archive_mode=on` dù không có `archive_command`: bản tạm chỉ **đánh dấu** WAL của dòng thời gian
  mới, cụm thật sẽ chép nốt vào kho sau bước 5B. Bỏ nó thì kho thiếu tệp `.history`, và lần PITR sau
  từ một bản gốc cũ sẽ âm thầm ra dữ liệu sai.

## 4. Kiểm trước khi tin

Chạy lại lệnh đầu tới khi thấy `archive recovery complete` hoặc `FATAL`:

```bash
docker logs oj-pitr 2>&1 | grep -E 'FATAL|recovery stopping|last completed|archive recovery complete'
docker exec -e PGTZ=Asia/Ho_Chi_Minh oj-pitr psql -U ojuser -d ojdb_prod -c "SELECT max(id), max(created_at) FROM submissions"
```

Đúng khi `max(created_at)` (giờ Việt Nam) sát ngay trước mốc **và** chính thứ bị hỏng thì còn nguyên:
viết thêm một câu `SELECT` cho nó. Giờ trong log là giờ UTC. Sai mốc thì đổi `MOC` rồi làm lại cả bước 3.

| Log | Nghĩa là | Làm gì |
|---|---|---|
| `FATAL: recovery ended before configured recovery target was reached` | Kho không có giao dịch nào **sau** mốc | Thiếu `+07`? Mốc muộn hơn lần ghi cuối? Phút cuối chưa kịp vào kho: đợi 1 phút rồi làm lại bước 3. Muốn lấy hết những gì còn: `MOC=''` |
| `max(created_at)` muộn hơn mốc | `GOC` chụp sau mốc | Chọn bản gốc cũ hơn |
| `gunzip: … No such file or directory` | Bình thường: Postgres dò tệp kế tiếp | — |
| `WARNING: archive_mode enabled, yet archiving is not configured` | Bình thường, xem cuối bước 3 | — |

## 5A. Cứu riêng vài bảng

Chép bảng cũ vào cạnh bảng thật, dưới tên `cuu_…`:

```bash
B=submissions
docker exec oj-postgres psql -U ojuser -d ojdb_prod -c "CREATE TABLE cuu_$B (LIKE $B)"
docker exec oj-pitr psql -U ojuser -d ojdb_prod -c "COPY (SELECT * FROM $B) TO STDOUT" \
    | docker exec -i oj-postgres psql -U ojuser -d ojdb_prod -c "COPY cuu_$B FROM STDIN"
```

Rồi sửa bằng SQL. Một câu `UPDATE` quên `WHERE` đã đổi hết verdict:

```bash
docker exec oj-postgres psql -U ojuser -d ojdb_prod -c "UPDATE submissions s SET verdict = c.verdict FROM cuu_submissions c WHERE c.id = s.id AND s.verdict IS DISTINCT FROM c.verdict"
```

Hoặc một câu `DELETE` đã xoá nhầm bài nộp:

```bash
docker exec oj-postgres psql -U ojuser -d ojdb_prod -c "INSERT INTO submissions OVERRIDING SYSTEM VALUE SELECT * FROM cuu_submissions c WHERE NOT EXISTS (SELECT 1 FROM submissions s WHERE s.id = c.id)"
```

Kiểm xong thì bỏ bảng `cuu_…`:

```bash
docker exec oj-postgres psql -U ojuser -d ojdb_prod -c "DROP TABLE cuu_submissions"
```

- Dòng được sửa hoặc xoá **hợp lệ** sau mốc cũng nằm trong bảng `cuu_…` với giá trị cũ. Thêm điều
  kiện để chỉ đụng những dòng bị hỏng.
- Bị xoá ở nhiều bảng thì chép bảng cha trước, bảng con sau: `submissions` → `judge_runs` →
  `judge_run_subtasks`.

## 5B. Đổi cả cụm

```bash
docker stop oj-pitr
CU=oj-postgres-truoc-$(date +%Y%m%d-%H%M)
docker run --rm -v "$VOL":/cu -v "$CU":/giu -v oj-pitr:/moi:ro postgres:16-alpine \
    sh -c 'cp -a /cu/. /giu/ && find /cu -mindepth 1 -delete && cp -a /moi/. /cu/'
docker compose up -d --wait postgres
```

Cụm cũ còn nguyên trong volume `$CU`. Cả cụm lùi về mốc, tức là `ojdb` (DB dev) cũng lùi theo.

**Đổi xong mới biết chọn sai mốc?** Dữ liệu cũ vẫn còn, nhưng **đừng làm lại y nguyên**: Postgres sẽ
đi theo dòng thời gian vừa tạo, báo thành công và ra lại đúng dữ liệu sai. Làm lại từ bước 1, khác hai
chỗ ở bước 3: chép WAL từ `"$CU"` của lần đổi đầu tiên thay cho `"$VOL"`, và thêm
`-c recovery_target_timeline=current` vào cuối lệnh chạy.

## 6. Bật lại (chỉ đường B)

Hai việc trước khi bật API:

- Đổi `OJ_JWT_SECRET` trong `.env`. Id người dùng đăng ký sau mốc sẽ được cấp lại, mà token cũ còn
  sống tới 15 phút và chỉ mang id.
- Sự cố do bản API mới (migration hỏng) thì trỏ `~/oj-release/oj-api-hien-tai.jar` về jar cũ, nếu
  không migration ấy chạy lại ngay lúc API lên.

```bash
./scripts/sao-luu-goc.sh
./scripts/kiem-wal.sh
./scripts/khoi-dong-api.sh cai
docker start oj-worker
```

`kiem-wal.sh` phải ra `WAL archiving khoẻ`. Nó báo đang hỏng thì xem mục "Kho WAL kẹt" bên dưới.

## 7. Dọn

```bash
docker rm -f oj-pitr
docker volume rm oj-pitr
```

Volume `$CU` thì giữ vài ngày rồi hãy xoá.

---

## Kho WAL kẹt

**Dấu hiệu:** `kiem-wal.sh` báo `ĐANG HỎNG NGAY LÚC NÀY` dù `/wal-archive` vẫn ghi được, và
`docker logs oj-postgres` lặp lại `archive command failed with exit code 1`. Mọi segment sau xếp hàng
chờ: **WAL thôi vào kho, và `pg_wal` phình tới khi đầy đĩa**.

**Vì sao:** Postgres chép xong một segment rồi mới ghi nhận là đã chép. Sập đúng giữa hai việc ấy thì
lúc bật lại nó chép lần nữa. `archive_command` cũ (trước 2026-12-22) mở đầu bằng `test ! -f`: thấy tệp
đã có là báo hỏng, và cứ thế mãi. Mất điện dễ gặp hơn chỉ sập tiến trình, vì Postgres cố ý không fsync
bước ghi nhận
([tài liệu](https://www.postgresql.org/docs/16/continuous-archiving.html#BACKUP-ARCHIVING-WAL),
[mã nguồn](https://github.com/postgres/postgres/blob/REL_16_STABLE/src/backend/postmaster/pgarch.c)).

Lệnh hiện tại trong `docker-compose.yml` so nội dung: giống hệt thì coi như xong, khác thì báo hỏng và
không ghi đè. `LuuWalIT` canh hành vi này.

**Container đang chạy lệnh nào?** In ra `test ! -f` là lệnh cũ. Kéo mã mới về thôi chưa đủ, phải dựng
lại container.

```bash
docker exec oj-postgres psql -U ojuser -d ojdb_prod -tAc "SHOW archive_command"
```

**Đổi sang lệnh mới:** làm ngoài giờ thi, vì Postgres vắng mặt vài giây. Kho đang kẹt thì tự thông.

```bash
docker compose up -d --wait postgres
./scripts/kiem-wal.sh
```

`kiem-wal.sh` có thể đứng đợi tới một phút: nó phải thấy một segment vào kho **sau** lúc Postgres bật lại
rồi mới báo khoẻ. Đừng bỏ lượt chạy này: Postgres vừa bật lại có thể 5 phút sau mới tự đóng segment đầu,
dù `archive_timeout=60s` (đo được 300 giây; cùng nguyên nhân với
[lỗi này](https://www.postgresql.org/message-id/20170621175838.3kva7ajqk5qru657%40alap3.anarazel.de)). Hỏng
máy trong khoảng ấy là mất tới 5 phút dữ liệu. Script ra lệnh `CHECKPOINT` nên khép luôn khoảng hở.

**Đang thi mà kho kẹt vì lệnh cũ:** lệnh dưới thông kho mà không phải dừng gì. Nó so bản trong kho với
bản của Postgres, giống hệt thì đổi tên bản trong kho thành `.gz.trung`. Postgres tự chép lại trong vòng
1 phút.

```bash
docker exec -u postgres oj-postgres sh -c 'cd "$PGDATA/pg_wal" && f=$(ls archive_status | sed -n "s/\.ready$//p" | head -1) && gunzip -c "/wal-archive/$f.gz" | cmp - "$f" && mv "/wal-archive/$f.gz" "/wal-archive/$f.gz.trung" && echo "da go $f"'
```

**Đã là lệnh mới mà vẫn kẹt**, hoặc `cmp` ở lệnh trên báo khác nhau: hai cụm Postgres đang ghi chung một
kho, hoặc bản trong kho bị cụt. Cần người xem trước khi làm tiếp.

---

## Kết quả diễn tập 2026-12-22

Chạy bằng container tạm trên máy Windows (Docker Desktop, Postgres 16.15 x86_64), dùng nguyên khối
`command:` của `docker-compose.yml`, schema thật V1–V18 và khoảng 5.000 bài nộp (DB 13 MB). Từng khối
lệnh ở trên được chạy nguyên văn, chỉ đổi tên container, trừ những gì ghi ở cuối mục.

| Ca | Kết quả | Thời gian |
|---|---|---|
| **A** · `UPDATE` quên `WHERE` | 3.364 verdict về đúng, 20 bài nộp sau sự cố còn nguyên | 7 giây (bước 3 → 5A) |
| **A** · `DELETE` nhầm 1.753 bài | Đủ 1.753 bài trở lại, 5 bài nộp sau sự cố còn nguyên | 10 giây (bước 3 → 5A) |
| **B** · `TRUNCATE submissions` | Đủ 5.080 bài trước mốc; 7 bài và một bảng tạo sau mốc không còn | 29 giây (bước 1 → 6) |
| **B** · đổi cụm rồi mới biết sai mốc | Làm lại y nguyên: báo thành công nhưng thiếu 10 bài. Theo cách ở bước 5B: đủ | — |
| **B** · `kill -9`, volume còn | Không mất bài nào | — |
| **B** · `kill -9`, volume mất | Mất 27 giây cuối; sập đúng cuối chu kỳ lưu WAL thì mất 59,4 giây | 31 giây (bước 1 → 6) |

- **R4 (mất tối đa 1 phút): đạt, nhưng sát nút.** Dưới tải ghi liên tục, từ lúc đóng một segment tới lúc
  segment kế tiếp nằm trong kho là 60,6 giây, nên ca xấu nhất có thể quá một phút khoảng nửa giây.
- **RTO (≤ 30 phút): dư nhiều.** Phát lại 242 segment gần như trống mất 37 giây, suy ra khoảng 4 phút
  cho trọn một ngày WAL. Ngày có kỳ thi sẽ lâu hơn.
- **Kho WAL kẹt: có thật với lệnh cũ.** Giết Postgres ngay sau lúc chép xong một segment: bật lại thì 0
  segment vào kho, 9 lần báo hỏng. Lệnh thông kho không dừng máy mất 58 giây.
- **Lệnh mới qua đúng cú sập ấy mà không kẹt.** Tệp có sẵn mà khác nội dung hoặc bị cụt vẫn không bị ghi
  đè. Đổi lệnh lúc kho đang kẹt: Postgres vắng mặt 2 giây, kho tự thông, không mất dòng nào.

**Chưa diễn tập được ở đây:** hai lệnh `khoi-dong-api.sh` (cần launchd), OrbStack, chip arm64, zsh. Cần
một lượt "Diễn tập" (bước 2 → 3 → 4 → 7) trên chính máy Mac; lượt ấy không đụng dữ liệu thật.
