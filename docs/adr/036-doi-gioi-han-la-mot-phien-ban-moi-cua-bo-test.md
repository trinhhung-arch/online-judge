# 036 · Đổi giới hạn hoặc cách so đáp án là một phiên bản mới của bộ test

Bổ sung cho [029](029-bo-test-chon-luc-worker-nhan-bai.md) và
[032](032-cham-lai-toi-khi-het-bai-lech.md), không thay thế.

**Bối cảnh.** `frplan.md` 3.12 đòi chấm lại khi đổi testdata **hoặc giới hạn**. "Cần chấm lại" là một điều
kiện trên dữ liệu: `submissions.testdata_version` khác `problems.current_testdata_version` (032). Giới hạn
thời gian, bộ nhớ, bộ so sánh và epsilon nằm thẳng trên `problems`, không có phiên bản nào. Đổi chúng thì
không câu truy vấn nào nhận ra bài đã chấm theo giá trị cũ.

**Quyết định.** Chủ dự án giao sửa 2027-01-01. Lưu đề mà giới hạn thời gian, bộ nhớ, bộ so sánh, epsilon
hoặc cách tính điểm đổi, và đề đã có bài nộp, thì trong cùng một transaction:
- đề sang một phiên bản mới, chép nguyên danh sách test và nội dung test mẫu của phiên bản đang dùng;
- job chấm lại đang sống của đề bị huỷ, một job mới mang phiên bản vừa tạo thay cho nó;
- `audit_log` ghi giá trị trước, giá trị sau, phiên bản và số của job (`PROBLEM_LIMITS_CHANGED`).

Đề chưa có bài nộp, hoặc chỉ sửa chữ, thì không có gì ở trên xảy ra. Bộ test đang được nạp thì từ chối lưu
(409), vì việc nạp đã giữ trước một số phiên bản và ghi đè lên đúng số ấy. Chiều ngược lại, việc nạp đợi
dòng đề được nhả rồi mới lấy số phiên bản.

**Lý do.** Mọi thứ 032 dựng lên dùng lại được nguyên vẹn: job chấm lại, việc dựng bảng xếp hạng chờ chấm
lại xong, và phép thử "bài đang chấm bằng bản cũ". Không cần cột, migration hay câu truy vấn mới trên bảng
nóng. Thêm một cột "phiên bản giới hạn" thì mỗi chỗ đang so phiên bản phải so hai số, và quên một chỗ là
bài cũ lại bị bỏ sót.

Job cũ bị thay chứ không dùng lại: nó có thể vừa soát xong bài cuối cùng, và người vừa sửa đề không xem
được tiến độ job của người khác.

Dòng đề bị khoá `FOR UPDATE` từ đầu transaction, nên một bài nộp vào đúng đề ấy phải đợi tới lúc lưu xong.
Đo trên máy dev ngày 2027-01-01, đề có 1.000 test (mức tối đa), 30 lượt lưu đổi giới hạn: bài đợi lâu nhất
95 ms, trong khi ngân sách của đường nộp bài là 300 ms. Khoá nhẹ hơn (`NO KEY`) thì bài không phải đợi,
nhưng nó lọt được vào giữa lúc hỏi "đề có bài nộp chưa" và lúc commit, rồi chấm theo giới hạn cũ mà không ai
biết.

**Hệ quả chấp nhận.**
- Số phiên bản không còn nghĩa là "nạp bộ test lần thứ mấy". Cột `testdata_versions.note` ghi phiên bản nào
  sinh ra do đổi giới hạn và chép từ đâu.
- Mỗi lần đổi chép tối đa 1.000 dòng `testcases`. Tệp test không bị chép: kho và máy chấm tìm theo hash nội
  dung, nên máy chấm không tải lại gì.
- Nhóm test (`subtasks`) chưa được chép, vì FR-PROB-06 chưa có chỗ nhập nhóm và API từ chối `SUBTASK`. Làm
  FR-PROB-06 thì phải chép cả nhóm.
- Chấm lại vẫn nhường bài nộp trực tiếp và nghỉ khi có kỳ thi, nên bài cũ có thể mang verdict cũ thêm một
  lúc. Trang soạn đề hiện tiến độ và lý do nghỉ.
