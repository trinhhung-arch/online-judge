# 031 · Slot trống về người đang giữ ít slot hơn, rồi mới tới giờ nộp

Bổ sung cho [013](013-rabbitmq-la-chuong-cua-khong-phai-goi-viec.md) — không thay thế nó. Thứ tự nhận
bài vẫn nằm ở câu claim trong Postgres; câu `ORDER BY (priority, enqueued_at)` nhắc ở đó nay có thêm
số slot đang giữ.

**Bối cảnh.** Câu nhận bài xếp thuần theo giờ vào hàng. Một người có nhiều bài chấm lâu đang xếp hàng
thì slot vừa trống lại về tiếp bài của chính người đó, và cả 6 slot có thể cùng chấm bài của một người
trong khi người khác chờ.

**Quyết định.** Chủ dự án chốt 2026-12-24, kể cả việc bảng xếp hạng lên chậm hơn (P8, xem Hệ quả).
Trong cùng một `priority`, bài của người đang giữ ít slot hơn được nhận trước; bằng nhau thì theo
`enqueued_at`, rồi `submission_id`. Số slot đang giữ là số dòng `judge_queue` có
`claimed_at IS NOT NULL` của người ấy, đếm ngay lúc nhận bài. `priority` vẫn đứng đầu, nên bài chấm
lại không vượt bài trực tiếp. Giữ nguyên `FOR UPDATE SKIP LOCKED`, mỗi lượt nhận một bài, cách tăng
`attempt` và cách đặt `lease_until`.

**Lý do.** Không cần con số mới, không cần cột hay index mới, và người nộp một mình vẫn dùng đủ 6
slot. Trần slot cho mỗi người thì phải chọn thêm một con số, và để slot trống khi chỉ có một người nộp.

Câu lệnh có hai nhánh vì tốc độ. Nhánh đầu tìm bài trực tiếp cũ nhất mà chủ chưa giữ slot nào, đi theo
`ix_judge_queue_ready` và dừng ở bài khớp đầu tiên. Nhánh sau sắp cả hàng, chỉ chạy khi nhánh đầu
không ra bài. Đo trên Postgres 16 với 1 triệu bài nộp, một người đang giữ 6 slot (2026-12-24), trung
vị mỗi lượt nhận: câu cũ 0,4–0,5 ms, câu mới 0,9–1,1 ms, gần như không đổi từ 300 tới 19.900 bài chờ.
Ngân sách của chặng này là 100 ms (`nfrplan.md` 2.1). Hai cách viết gọn hơn chậm dần theo số bài chờ
nên bị loại: sắp cả hàng ở mọi lượt nhận mất 41 ms với 5.000 bài và 173 ms với 19.900 bài;
`JOIN submissions` mất 49 ms và 847 ms.

Pool `oj-judge` tắt JIT. Postgres cộng chi phí ước tính của cả hai nhánh dù chỉ chạy một: quá khoảng
11.600 bài chờ thì tổng ấy vượt `jit_above_cost`, JIT tự bật và một lượt nhận từ khoảng 1 ms lên khoảng
100 ms. Các câu khác trên pool này đều ngắn, không cần JIT.

**Hệ quả chấp nhận.**
- Bài nộp sau có thể được chấm trước, nhưng chỉ khi chủ của bài nộp trước đang có bài khác được chấm.
  Người chưa giữ slot nào thì không bị bài nộp sau cùng loại vượt.
- Không cắt ngang bài đang chấm: khi cả 6 slot đều bận, người mới tới vẫn chờ một slot trống ra.
- Bảng xếp hạng tính theo lô liền mạch, nên bài bị vượt giữ bảng lại lâu hơn. Mô phỏng một giờ thi 100
  người, trong đó một người liên tục có bài chấm 60 giây: p95 chờ chấm của những người còn lại từ 472
  xuống 48 giây; p95 từ lúc nộp tới lúc lên bảng từ 524 thành 557 giây. Cũng mô phỏng ấy mà không có ai
  như vậy thì hai thứ tự cho kết quả như nhau. Tổng việc phải chấm không đổi, nên giờ chốt bảng gần
  như không đổi.
- Slot đang giữ gồm cả bài chấm lại, và cả bài nằm ở một worker vừa chết cho tới khi reaper thu hồi.
- Hai lượt nhận cùng lúc có thể cùng đếm theo số cũ, nên thứ tự lệch đi một lượt. Không bài nào bị
  giao trùng hay bỏ sót: `SKIP LOCKED` giữ việc đó ở cả hai nhánh.
- Thời gian nhận bài tăng theo số bài của người đang giữ slot đứng trước bài được chọn, hoặc theo cả
  hàng khi không còn bài của ai khác: khoảng 4 ms với 360 bài, 50 ms với 2.980 bài, và gấp hai tới bốn
  lần khi máy bận. Nếu cảnh ấy thành thường gặp thì thêm cột `user_id` vào `judge_queue` để khỏi tra
  `submissions`.

**Bổ sung 2026-12-27 — trần bài chưa chấm xong.** Từ [ADR 035](035-tran-bai-chua-cham-xong-moi-nguoi.md),
một người có tối đa 5 bài chưa chấm xong khi nộp ngoài kỳ thi. Câu "người nộp một mình vẫn dùng đủ 6 slot"
ở trên vì vậy chỉ còn đúng trong kỳ thi (trần 10); ngoài kỳ thi một người dùng được tối đa 5 slot.
