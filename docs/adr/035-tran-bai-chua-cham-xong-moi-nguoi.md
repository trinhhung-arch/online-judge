# 035 · Mỗi người có tối đa 5 bài chưa chấm xong cùng lúc, nộp trong kỳ thi thì 10

Bổ sung cho [031](031-slot-trong-ve-nguoi-dang-giu-it-slot-hon.md) — không thay thế nó. ADR ấy chọn bài
nào được chấm trước; ADR này giới hạn số bài một người được xếp vào hàng.

**Bối cảnh.** Giới hạn 1 bài mỗi 10 giây giữ được nhịp nộp, không giữ được số bài dồn lại. Bài nào cũng
chấm lâu hơn 10 giây thì phần hàng đợi của một người dài ra mãi, và người khác chờ lâu theo.

**Quyết định.** Chủ dự án chốt 2026-12-27: một người có tối đa **5** bài chưa chấm xong khi nộp ngoài
kỳ thi, **10** khi nộp vào một kỳ thi đang chạy (`oj.submission.max-pending` và `max-pending-contest`).
- Đếm mọi bài chưa có verdict của người đó, cả trong lẫn ngoài kỳ thi. Bài đang nộp thuộc loại nào thì
  áp trần của loại ấy.
- Bài đang chấm lại không tính: người nộp không yêu cầu lượt chấm đó.
- Chạm trần thì trả 429 mã `submission.qua_nhieu_bai_cho`, không ghi gì, không mất lượt 10 giây. Không
  có `Retry-After` vì không ai biết bao giờ một bài chấm xong; trang nộp bài hiện lý do, không đếm ngược.
- ADMIN, và người ra đề khi nộp vào đề của mình, theo trần ngoài kỳ thi: bài ấy không thuộc kỳ thi nào.

**Lý do.** Trần càng thấp thì hàng càng ngắn, nhưng càng nhiều người bị từ chối. Mô phỏng một kỳ thi 200
người trong 2 giờ, lúc hàng đợi bị dồn dài (2026-12-24):

| Trần | p95 chờ chấm | Thí sinh bị từ chối ít nhất một lần |
|---|---|---|
| 3 | 4,6 phút | 34,5% |
| 5 | 7,5 phút | 11,4% |
| 10 | 14,4 phút | 0,3% |

Ngoài kỳ thi, một lượt bị từ chối chỉ là chờ thêm. Trong kỳ thi nó là mất thời gian tính điểm, nên trần
ở đó rộng hơn. Hàng đợi bình thường thì không ai chạm trần nào trong bảng.

Phép đếm đọc các bài chưa có verdict của người đó theo `ix_submissions_user_recent`, dừng khi đủ trần, và
không đi quá bài trực tiếp cũ nhất còn trong `judge_queue`. Không `COUNT(*)`, không index mới, nên update
trên `submissions` vẫn là HOT (ADR 009). Đo trên Postgres 16 với 1 triệu bài nộp (2026-12-27): trung vị
dưới 1 ms một lượt đếm. Xấu nhất đo được là 9 ms, khi một bài cũ kẹt mãi trong hàng và người nộp đã có
hơn 10.000 bài chấm xong từ lúc ấy.

Kiểm hai lần. Lần đầu trước rate limit, để chạm trần không mất lượt 10 giây. Lần hai trong transaction
ghi bài, sau `pg_advisory_xact_lock(vùng "SUBM", id người nộp)`: Redis chết thì hai lượt nộp cùng lúc có
thể cùng qua rate limit. Khoá và đếm là hai câu riêng, cùng lý do với ADR 018.

**Hệ quả chấp nhận.**
- Ngoài kỳ thi, người nộp một mình dùng được tối đa 5 trong 6 slot.
- Máy chấm ngừng thì mỗi người chỉ nộp thêm được tới trần. Bài đã nhận vẫn không mất, và lượt bị từ chối
  được báo rõ là bài chưa được nhận.
- Người đang có từ 5 bài thi chờ chấm thì chưa nộp được bài luyện tập; bài thi vẫn nộp được tới 10.
- Mỗi lượt nộp thêm ba câu SQL ngắn. Đo xen kẽ với bản cũ trên máy phát triển, DB còn ít bài, bốn lượt
  mỗi bản, 1.000 bài mỗi lượt (2026-12-27): trung vị khoảng 15 ms so với 12 ms, p95 từ 21 tới 80 ms so
  với 17 tới 57 ms. Ngân sách P2 là 300 ms.
- Kịch bản `quet` của `scripts/tai-trong` thấy nhiều 429 hơn khi quá tải: hàng đợi nay dài tối đa 5 bài
  mỗi tài khoản.
