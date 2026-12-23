# 029 · Bộ test chọn lúc worker nhận bài; đề thi khoá tới khi bảng chốt

Bổ sung cho [021](021-bang-xep-hang-chot-khi-het-bai-cho.md) — không thay thế nó.

**Bối cảnh.** `SubmitSolutionUseCase` đọc `current_testdata_version` trước, rồi mới ghi bài vào
Postgres. Đổi bộ test và job chấm lại chạy xong đúng vào giữa hai bước ấy thì bài mang số của bộ
**cũ**: job đã đi qua, không ai quay lại, và người nộp giữ một verdict tính bằng bộ test đã bị
thay. Khoảng giữa thường chỉ vài mili giây, nhưng dài bằng thời gian chờ kết nối DB khi quá tải.
Bản sửa 2026-12-22 của FR-PROB-10 chỉ thấy bài đã nằm trong hàng đợi, không thấy bài chưa ghi xuống.

**Quyết định.** Chủ dự án chốt 2026-12-23.
- Phiên bản đọc từ `problems.current_testdata_version` **lúc worker nhận bài** (`CLAIM_PAYLOAD`),
  cùng transaction với câu claim. Chính số ấy được đưa cho worker và ghi vào
  `submissions.testdata_version` (`markJudging`). Lượt nào nhận bài cũng đọc lại, nên bài bị reaper
  thu hồi cũng chuyển sang bộ mới. Số ghi lúc nộp chỉ còn là giá trị ban đầu.
- FR-PROB-11 khoá đề từ lúc kỳ thi bắt đầu tới khi `standings_settled_at` có giá trị, thay vì tới
  `ends_at`. Ba chỗ dùng chung một câu, `ContestWindowQuery.deThuocKyThiChuaChot`: sửa đề, nhận gói
  testdata, kích hoạt testdata.

**Lý do.** Hai phần phải đi cùng nhau. Bảng xếp hạng đọc verdict của mỗi bài một lần. Mở khoá ngay ở
`ends_at` mà hàng đợi chưa cạn thì bài chấm trước theo bộ cũ, bài chấm sau theo bộ mới, và một bảng
trộn hai bộ test. Bảng chốt rồi thì mọi bài của kỳ thi đều đã vào bảng.

Đưa cho worker và ghi sổ phải dùng chung **một** lần đọc. Để `markJudging` tự đọc lại
`current_testdata_version` thì hai lần đọc có thể ra hai số, và `judge_runs` ghi sai bộ test đã dùng.
Không khoá dòng `problems` lúc nộp: người ra đề phải chờ mọi bài đang nộp dở, và đường nộp bài có
thêm một chỗ nghẽn.

Đo trên Postgres 16 với 200 nghìn bài nộp (2026-12-23): câu lấy bài đọc 12 trang thay vì 11, mọi
lượt cập nhật `submissions` vẫn là HOT, chênh lệch thời gian nằm trong nhiễu đo.

**Hệ quả chấp nhận.**
- Người ra đề chờ ít nhất `oj.contest.standings-grace` (5 phút) sau giờ thi mới sửa được đề, lâu hơn
  nếu còn bài chưa chấm xong. Worker tắt thì đề khoá tới khi worker chạy lại và chấm hết.
- Bảng không chốt được vì lỗi thì đề bị khoá theo. Đã biết một lỗi như vậy: bảng IOI đứng khi bài đầu
  tiên của một người ở một đề được 0 điểm (`IoiFormat`). Bản sửa lỗi ấy phải vào `main` **trước** bản
  này. Dấu hiệu: dòng ERROR "Cập nhật bảng xếp hạng contest … hỏng" lặp lại mỗi nhịp.
- Bài đã chấm nhầm từ trước không tự sửa. Chấm lại đề ấy một lần là đủ.
