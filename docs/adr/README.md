# ADR — Architecture Decision Record

Mỗi quyết định lớn = một file ~10 dòng: **bối cảnh · lựa chọn · lý do · hệ quả chấp nhận**
(`nfrplan.md` 8.3). Chi phí 15 phút/file; lợi ích là tháng sau không ai lôi ra bàn lại, và
hội đồng hỏi *"sao em không dùng Kafka"* thì đã có câu trả lời viết sẵn.

Quy tắc: ADR **không sửa, chỉ thay thế**. Đổi ý thì viết file mới và ghi `Thay thế: 00x`.

| # | Quyết định | Mốc |
|---|---|---|
| [001](001-hang-doi-postgres-roi-rabbitmq.md) | Hàng đợi ở Postgres trước, RabbitMQ sau | M1 |
| [002](002-vi-sao-isolate-khong-tu-viet-sandbox.md) | Dùng `isolate`, không tự viết sandbox | M2 |
| [003](003-vi-sao-modular-monolith-khong-microservices.md) | Modular monolith, không microservices | M0 |
| [004](004-worker-pull-khong-push.md) | Worker tự đi xin việc (pull), không bị đẩy | M1 |
| [005](005-chap-nhan-postgres-la-spof.md) | Chấp nhận Postgres là điểm hỏng duy nhất | M0 |
| [006](006-host-tren-mac-arm-dev-tren-wsl-x86.md) | Host ARM trên Mac, dev x86 trên WSL | M0 |
| [007](007-ai-review-bat-dong-bo-va-tat-trong-contest.md) | AI review bất đồng bộ, tắt trong contest | M6 |
| [008](008-6-judge-slot-thay-vi-9-vi-nhiet.md) | 6 judge slot thay vì 9, vì throttle nhiệt | M1 |
| [009](009-khoa-lac-quan-tren-judge-queue.md) | Khoá lạc quan trên `judge_queue` | M1 |
| [010](010-input-qua-fd-output-qua-ong.md) | Input vào bằng fd, output ra bằng ống, box dựng lại giữa mỗi test | M2 |
| [011](011-redis-pubsub-tu-M3-khong-doi-M4.md) | Redis pub/sub cho SSE làm ở M3, không đợi M4 | M3 |
| [012](012-tu-viet-jwt-hs256-thay-vi-them-thu-vien.md) | Tự viết JWT HS256 bằng JDK, không thêm thư viện JOSE | M4 |
| [013](013-rabbitmq-la-chuong-cua-khong-phai-goi-viec.md) | RabbitMQ là chuông cửa, không phải gói việc — message chỉ mang `submissionId` | M6 |
| [014](014-worker-lay-testdata-qua-api-khong-qua-minio.md) | Worker lấy testdata qua API (endpoint thứ năm), không qua MinIO | M6 |
| [015](015-thu-tu-de-trong-ky-thi-la-chinh-cai-nhan.md) | Thứ tự đề trong kỳ thi chính là cái nhãn — bỏ cột `ordinal` | M5 |
| [016](016-xac-minh-email-muc-mem.md) | Xác minh email ở mức mềm — một cái nhãn, không phải một cánh cổng | v1.1 |
| [017](017-cong-hai-lop-ha-vai-tro-tai-goc.md) | Cổng 2FA của ADMIN hạ vai trò tại gốc, không kiểm ở từng use-case | v1.1 |
| [018](018-khoa-tu-van-cho-moi-luot-ghi-bang-xep-hang.md) | Mọi lượt ghi bảng xếp hạng của một kỳ thi xếp hàng sau một khoá tư vấn | v1.1 |
| [019](019-tran-so-lan-reaper-tha-lai.md) | Reaper có trần: hết lease lần thứ 3 thì ghi IE, không quay vòng mãi | v1.1 |
| [020](020-ce-ie-khong-tinh-lan-sai-icpc.md) | ICPC: chỉ WA, TLE, MLE, RE tính là lần sai — CE và IE không bị phạt | v1.1 |
| [021](021-bang-xep-hang-chot-khi-het-bai-cho.md) | Bảng xếp hạng chốt khi hết bài chờ chấm, không dừng cứng sau 5 phút | v1.1 |
| [022](022-ban-chup-dong-bang-tinh-tu-bai-nop-truoc-freeze.md) | Bản chụp đóng băng tính lại từ bài nộp trước `freeze_at` | v1.1 |
| [023](023-icpc-phat-theo-phut-ioi-quy-doi-theo-points.md) | ICPC phạt theo phút làm tròn xuống; IOI quy đổi điểm theo `points` của đề | v1.1 |
| [024](024-cache-bang-xep-hang-ghi-theo-phien-ban.md) | Cache bảng xếp hạng chỉ được ghi khi bảng chưa đổi kể từ lúc đọc | v1.1 |
| [025](025-khoa-lac-quan-chi-nhan-luot-con-giu-lease.md) | Khoá lạc quan chỉ nhận kết quả của lượt còn giữ lease | v1.1 |
| [026](026-gia-han-lease-theo-tien-do.md) | Lease được gia hạn theo tiến độ: reaper bắt worker im lặng, không bắt bài chấm lâu | v1.1 |
| [027](027-bai-bi-an-khong-tinh-diem.md) | Bài bị ẩn không tính điểm; ẩn hay hiện lại thì tính lại dòng của đúng người đó | v1.1 |
| [028](028-minio-doi-sang-silo.md) | Đổi ảnh MinIO sang Silo (`pgsty/silo`) — quay.io gỡ ảnh, đổi tại chỗ, giữ nguyên volume | vận hành |
| [029](029-bo-test-chon-luc-worker-nhan-bai.md) | Bộ test chọn lúc worker nhận bài, không phải lúc nộp; đề thi khoá tới khi bảng chốt | v1.1 |
| [030](030-api-chay-java-25.md) | API chạy trên Java 25, mã vẫn biên dịch ở mức 21 | vận hành |
| [031](031-slot-trong-ve-nguoi-dang-giu-it-slot-hon.md) | Slot trống về người đang giữ ít slot hơn, rồi mới tới giờ nộp | v1.1 |
| [032](032-cham-lai-toi-khi-het-bai-lech.md) | Chấm lại chạy tới khi không còn bài lệch bộ test; dựng lại bảng chờ chấm lại xong | v1.1 |
| [033](033-box-chi-doc-luc-chay.md) | Lúc chạy bài nộp, `/box` chỉ đọc; chỉ bước biên dịch ghi được | v1.1 |
| [034](034-token-phien-vua-doi-con-doi-lai-duoc-30-giay.md) | Token phiên vừa đổi còn đổi lại được trong 30 giây, khi token mới chưa ai dùng | v1.1 |
| [035](035-tran-bai-chua-cham-xong-moi-nguoi.md) | Mỗi người có tối đa 5 bài chưa chấm xong cùng lúc, nộp trong kỳ thi thì 10 | v1.1 |
| [036](036-doi-gioi-han-la-mot-phien-ban-moi-cua-bo-test.md) | Đổi giới hạn hoặc cách so đáp án là một phiên bản mới của bộ test | v1.1 |
