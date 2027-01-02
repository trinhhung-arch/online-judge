# 004 · Worker PULL, server không PUSH

**Bối cảnh.** Cần giao việc cho N worker chạy trên nhiều máy khác nhau.

**Quyết định.** Worker gọi `POST /internal/judge/claim` để xin việc. Server **không** giữ danh
sách worker, không heartbeat, không service discovery.

**Lý do.** S2 = *"worker mới join không cần sửa config API: 0 thao tác"*. Bật thêm worker là nó
tự vào việc. `FOR UPDATE SKIP LOCKED` lo phần không-giao-trùng mà không cần khoá phân tán nào.
Đây cũng là thứ làm bài test scalability tuần 12 (Mac + hai WSL) không tốn đồng nào.

**Hệ quả chấp nhận.** Có độ trễ giao việc bằng một nhịp poll cho tới khi RabbitMQ vào ở M6.
Server không giữ danh sách worker nên chỉ biết máy nào còn sống qua chính việc nó xin bài: mỗi lần
`claim`, API ghi `judge_hosts.last_seen_at`, tối đa 30 giây một lần và ngoài giao dịch nhận việc. Máy
im lặng quá 2 phút mà không giữ bài nào thì không còn được đếm. (Sửa 2027-01-01: trước đó số này lấy
từ phép đo tốc độ 15 phút một lần.)
