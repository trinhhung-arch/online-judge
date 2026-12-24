# 032 · Chấm lại chạy tới khi không còn bài lệch bộ test; dựng lại bảng chờ chấm lại xong

Bổ sung cho [021](021-bang-xep-hang-chot-khi-het-bai-cho.md) và
[029](029-bo-test-chon-luc-worker-nhan-bai.md) — không thay thế.

**Bối cảnh.** Job chấm lại đi qua bài nộp của đề đúng một lượt, theo con trỏ `id`. Một lượt không đủ
trong ba trường hợp:
- Bộ test đổi lần nữa khi lượt chấm lại trước chưa xong: bài mà job đã đi qua dừng ở bộ giữa. Mỗi đề
  chỉ được một job chấm lại đang sống, nên hệ thống không tạo thêm được, chỉ báo ERROR và chờ ADMIN
  chấm lại bằng tay.
- ADMIN dựng lại bảng của một kỳ thi đã chốt khi mới chấm lại được một nửa: bảng mới lấy verdict của
  cả hai bộ test và giữ nguyên như vậy sau khi chấm lại xong.
- Bài nộp sau khi đổi, đã chấm bằng bộ mới, vẫn bị chấm lại: người nộp thấy verdict quay về đang chờ,
  và máy chấm tốn thêm một lượt.

**Quyết định.** Chủ dự án chốt 2026-12-24.
- "Cần chấm lại" là một điều kiện trên dữ liệu: `submissions.testdata_version` khác
  `problems.current_testdata_version`. Job chấm lại chỉ kết thúc khi đề không còn bài nào như vậy.
- Job sinh ra do đổi testdata chỉ lấy bài lệch. Job do ADMIN tự bấm vẫn chấm lại mọi bài, rồi soát
  bài lệch trước khi kết thúc.
- Testdata đổi mà đề đã có job chấm lại đang chờ (`PENDING`, `PAUSED`) thì không báo ERROR và không tạo
  job thứ hai: lượt chạy tới của job đó thấy phiên bản mới.
- `RebuildStandingsJob` soát từng đề của kỳ thi **trước khi xoá bảng**. Còn bài lệch thì job tạm nghỉ,
  bảng cũ giữ nguyên, và lý do nghỉ ghi mã đề.

**Lý do.** Con số để so đã có sẵn và luôn đúng: 029 đóng dấu nó ở mỗi lượt nhận bài. Nhờ vậy không cần
cột mới, khoá mới hay job thứ hai, và job bị ngắt giữa chừng hoặc API khởi động lại cũng không làm sót
bài: điều kiện được hỏi lại từ dữ liệu, không nhớ trong đầu job.

Job không lặp vô hạn. Bài vừa xử lý thì hoặc đã mang phiên bản hiện tại, hoặc đang được chấm bằng bộ cũ,
và khi ấy job tạm nghỉ như từ 2026-12-22.

Câu soát bảng lọc theo `problem_id` trước `contest_id` để dùng được `ix_submissions_problem_recent`
(`postgres-design.md` mục 4). Đo trên Postgres 16 với 200 nghìn bài nộp (2026-12-24): soát một đề 1.390
bài mất 2 ms; lọc theo kỳ thi trước thì quét cả bảng, 47 ms. Câu lấy một lô bài lệch mất 1,1 ms, câu cũ
0,2 ms.

**Hệ quả chấp nhận.**
- Bảng chờ lâu bằng lượt chấm lại. Huỷ lượt chấm lại giữa chừng thì job dựng bảng nghỉ tới khi có người
  chấm lại đề đó, hoặc tới khi job dựng bảng bị huỷ.
- Trong lúc chờ, job dựng bảng vẫn nhận lượt xen kẽ với job chấm lại, vì `JobRunner` chạy một job mỗi nhịp
  5 giây. Lượt chấm lại vì thế chậm tối đa gấp đôi; muốn nhanh thì dựng bảng sau khi chấm lại xong.
- Nhiều API cùng chạy thì job chấm lại đang `RUNNING` ở máy khác có thể vừa soát xong đúng lúc bộ test
  đổi, nên trường hợp ấy vẫn báo ERROR. Một API thì không gặp: `JobRunner` chạy mỗi lúc một job.
- Tiến độ vẫn đếm trên tổng số bài của đề, nên job chỉ lấy bài lệch có thể nhảy thẳng tới 100%.
