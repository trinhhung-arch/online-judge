# 033 · Lúc chạy bài nộp, `/box` chỉ đọc

**Bối cảnh.** `isolate` mặc định gắn `/box` ghi được. Bước biên dịch cần điều đó để `g++` ghi ra
`prog`. Bước chạy thì không: input vào bằng stdin, output ra bằng ống (ADR 010), và worker không
đọc lại tệp nào trong `/box` sau khi chương trình chạy xong.

**Quyết định.** `IsolateCommand.run` thêm `--dir=/box=./box`. Luật này thay luật mặc định của
`isolate` và không có `rw`, nên kernel từ chối mọi lệnh tạo, sửa, xoá trong `/box` (`EROFS`).
Bước biên dịch giữ nguyên.

**Lý do.** `/box` là chỗ duy nhất trên máy chấm mà mã của người lạ ghi được và `isolate` phải dọn
trước bài sau. Không ghi được thì không có gì để dọn: bài sau không phụ thuộc vào bài trước.

**Hệ quả chấp nhận.**
- Bài in kết quả ra `output.txt` thay vì stdout vẫn nhận WA như trước. Bài in đúng ra stdout nhưng
  ghi thêm một tệp nháp mà không kiểm tra lỗi mở tệp thì trước đây AC, nay nhận RE: Python ném
  `OSError`, C dùng con trỏ `NULL`. `ofstream` thì im lặng bỏ qua, vẫn AC.
- Chỗ duy nhất còn ghi được lúc chạy là `/dev/shm`: tmpfs riêng của từng lượt chạy, tính vào trần bộ
  nhớ của bài, mất khi lượt chạy kết thúc.
- Thêm ngôn ngữ cần ghi tệp lúc chạy thì cho nó ghi vào `/dev/shm`, không mở lại `/box`.
- Test tấn công 9 và 13 đổi câu kiểm: trong `/box` không tạo được symlink hay tệp nào. Phần thử
  symlink của ca 9 chuyển sang `/dev/shm`.
