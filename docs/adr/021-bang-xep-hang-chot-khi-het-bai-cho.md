# 021 · Bảng xếp hạng chốt khi hết bài chờ chấm, không dừng cứng sau 5 phút

**Bối cảnh.** `StandingsUpdater` chỉ cập nhật kỳ thi có `ends_at > bây giờ − standings-grace`
(5 phút). Bài nộp trước giờ kết thúc mà chấm xong muộn hơn — hàng đợi dồn cuối giờ, worker chết
và reaper đi hết ba lease (ADR 019, ~6 phút) — không bao giờ vào bảng, cùng mọi bài sau nó (lô
liền mạch). Đối soát chỉ báo lệch, không sửa (ca BX-07).

**Quyết định.** Cột mới `contests.standings_settled_at` (V17). Kỳ thi được cập nhật từ lúc bắt
đầu cho tới khi **chốt**. Chốt khi: đã quá `standings-grace`, **không** còn bài nào của kỳ thi trong
`judge_queue` (kiểm **trước** lượt cập nhật, qua `JudgingQueries.conBaiChoChamTrongContest`), và
lượt cập nhật không tính thêm bài nào. V17 đánh dấu sẵn đã chốt cho mọi kỳ thi kết thúc quá 5 phút.

**Lý do.** Bài chưa có verdict ⇔ còn dòng trong `judge_queue` (nộp bài, ghi verdict, reaper đều
đổi hai thứ trong cùng transaction — bất biến #7). Sau `ends_at` không bài mới nào được gắn vào kỳ
thi, nên "hàng đợi trống rồi một lượt không tính thêm gì" nghĩa là bảng đã đủ. `judge_queue` chỉ
vài trăm dòng; kiểm bằng nó rẻ hơn quét `submissions` (không có index theo `contest_id`).

**Hệ quả chấp nhận.** Kỳ thi kết thúc mà còn bài kẹt hàng đợi (worker tắt cả giờ) được quét lại
mỗi 2 giây tới khi chấm xong. Chấm lại **sau** khi đã chốt vẫn không tự vào bảng — vẫn là đối soát
+ dựng lại như trước (ca DS-04).

**Bổ sung 2026-12-23 — dựng lại thì mở lại bảng.** Câu xoá bảng của `RebuildStandingsJob` đặt luôn
`standings_settled_at` về NULL, nên nhịp cập nhật chạy tiếp cho tới khi bảng chốt lại. Trước đó, nếu
còn bài đang chấm lại đúng lúc dựng lại thì lô liền mạch dừng ở bài ấy, mà bảng đã chốt nên không còn
nhịp nào lấy phần còn lại. Đổi lại, kỳ thi cũ hẹn tự công bố mà chưa công bố sẽ được công bố ở lượt
chốt này.

**Bổ sung 2026-12-26 — bài nộp trước mà ghi xong sau thì bảng chờ nó.** Id phát lúc chèn, còn bài
chỉ hiện ra khi giao dịch nộp ghi xong, nên hai lượt nộp song song có thể hiện ra ngược thứ tự id.
Bài id lớn đã chấm xong thì watermark vượt qua bài id nhỏ còn đang ghi, và không nhịp nào quay lại
lấy nó. `baiDaChamLienMach` giờ chỉ tính một bài khi mọi giao dịch ghi bắt đầu trước verdict của nó
đã xong (so `xmin` của dòng với `pg_snapshot_xmin`). Giao dịch chỉ đọc, như bản sao lưu đang chạy,
không giữ bảng lại.
- Trần chờ là `standings-grace`: bài nộp quá 5 phút thì tính luôn, nên một giao dịch bị treo làm bảng
  trễ tối đa 5 phút chứ không đứng.
- Hết ân hạn thì không chờ nữa. Lúc ấy không còn lượt nộp nào đang ghi, mà nhịp nào không tính thêm
  bài thì chốt, nên chờ vì một giao dịch không liên quan sẽ chốt thiếu bài.
- Không dùng khoá chung với đường nộp bài: một lượt nộp chậm sẽ chặn mọi lượt nộp khác của kỳ thi.

**Bổ sung 2026-12-27 — trước khi chốt thì đối chiếu lại cả bảng, và chờ việc chấm lại.** Watermark
không quay lại bài đã tính, nên một bài chấm lại ra kết quả khác trước lúc chốt (ví dụ `IE` thành `AC`)
không vào bảng, dù lúc ấy chưa có kết quả chính thức nào. Lượt chốt giờ làm tất cả trong một giao dịch
giữ khoá của kỳ thi: lấy giờ chốt, nhìn lại hàng đợi, tính lại cả bảng từ `submissions`, ai lệch thì
tính lại riêng người đó, ghi một dòng đối soát, rồi mới công bố (nếu hẹn trước) và đặt
`standings_settled_at`.
- Giờ chốt lấy **trước** khi nhìn hàng đợi. Dòng `judge_queue` bị xoá cùng giao dịch với verdict, nên
  hàng đợi trống nghĩa là mọi lượt chấm xong trước giờ chốt đều đã ghi xong. Nhờ vậy "verdict lúc chốt"
  (ADR 027) đúng là thứ bảng đã tính.
- Job chấm lại cả đề đẩy bài từng lô, giữa hai lô hàng đợi trống. Vì thế `conBaiChoChamTrongContest`
  tính cả job `REJUDGE` đang sống của một đề trong kỳ thi (hỏi theo danh sách đề, không quét
  `submissions`: 0,1 ms với 200.000 bài). Job do nạp bộ test tạo ra thì không tính: nó chỉ chấm lại bài
  mang bộ test cũ, mà đề của kỳ thi khoá từ lúc bắt đầu tới lúc chốt.
- Đổi lại: job chấm lại bị phanh (tắt công tắc, hoặc kỳ thi khác đang chạy) thì kỳ thi chưa chốt, nên
  tự công bố và mở khoá đề cũng chờ theo. ADMIN vẫn công bố tay được, hoặc huỷ job.
- Chi phí: đối chiếu 10.000 bài nộp mất 61 ms. Mỗi người phải tính lại thêm khoảng 20 ms, mà luồng nhịp
  dùng chung cho mọi kỳ thi. Vì vậy mỗi nhịp chỉ tính lại trong một `standings-interval` rồi nhường, nhịp
  sau đối chiếu lại và làm tiếp; không còn ai lệch mới chốt. Đo trên máy dev với 1.000 người cùng lệch:
  21 nhịp, nhịp lâu nhất 2,3 giây; làm một mạch thì mọi kỳ thi khác phải chờ 24 giây.
- Chấm lại **sau** khi đã chốt vẫn không tự vào bảng: đề đổi bộ test không được âm thầm đổi kết quả
  chính thức của kỳ thi cũ. Trang vận hành ghi rõ kỳ thi nào đang lệch, và trang kỳ thi có nút "Dựng
  lại bảng xếp hạng" cho ADMIN.
