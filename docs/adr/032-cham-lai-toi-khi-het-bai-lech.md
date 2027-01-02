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

**Bổ sung 2027-01-01 — trần chấm lại đếm cả bài đang chấm, và job có hai kiểu nghỉ.** Trần
`oj.judge.rejudge.max-in-flight` chỉ đếm bài đang **chờ**, nên cứ máy chấm nhận bài là job đẩy thêm: có
lúc chấm lại chiếm cả 6 slot. Ngược lại, mỗi lần đủ trần job nghỉ 5 giây, lâu hơn hẳn thời gian chấm một
bài, nên máy chấm ngồi không giữa hai lô.
- `NhipHangDoi` đếm mọi dòng ưu tiên chấm lại trong `judge_queue`, kể cả dòng đã có máy nhận. Con số 2 giữ
  nguyên. Máy chấm chết thì hai suất ấy bị giữ tới khi reaper thu hồi (120 giây).
- Nghỉ **một nhịp** khi đủ trần: lý do tự hết trong chừng một giây, nên job được nhận lại ngay ở nhịp kế
  tiếp. `oj.jobs.poll-interval` giảm từ 5 giây xuống 500 ms; `HopDongVanHanhTest` giữ nó ngắn hơn thời
  gian chấm một bài.
- Nghỉ **dài** (`oj.jobs.pause`, 5 giây như cũ) khi chờ thứ kéo dài: kỳ thi đang chạy, công tắc tắt, bài
  nộp trực tiếp chờ lâu, bảng chờ chấm lại xong. Không để nó chạy theo nhịp mới vì mỗi lượt chạy là một
  lần đếm bài của đề và có khi một dòng nhật ký.
- Job `PAUSED` không ai giữ, nên `jobs.lease_until` của nó mang nghĩa "chưa ai được nhận trước giờ này".
  Không cần migration. Job dựng bảng đang chờ nay chỉ lấy một lượt mỗi 5 giây, không xen kẽ từng lượt nữa.

Đo ngày 2027-01-01 trên máy dev, đề có 10.000 bài, máy chấm giả 6 slot, mỗi bài 1,2 giây: trước đó 0,53
bài/giây và có lúc cả 6 slot cùng chấm lại, nay 1,2 tới 1,3 bài/giây và không lúc nào quá 2 slot. Mỗi lượt
chạy tốn một lần đếm bài của đề, 1,8 ms; câu nhận việc tốn 0,06 ms khi `jobs` có 50 nghìn dòng.
