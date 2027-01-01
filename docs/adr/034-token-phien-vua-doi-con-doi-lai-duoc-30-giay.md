# 034 · Token phiên vừa đổi còn đổi lại được trong 30 giây

**Bối cảnh.** Mỗi lượt làm mới phiên đổi refresh token cũ lấy token mới, và một token đã đổi mà còn được
gửi lại là dấu hiệu có hai bản sao: mọi phiên của người ấy bị thu hồi (FR-AUTH-02). Nhưng máy chủ đổi xong
trước khi câu trả lời về tới trang. Rời trang hay mất mạng đúng lúc ấy thì trình duyệt chỉ còn token cũ, và
lần gửi sau của chính chủ phiên trông giống hệt một bản sao.

**Quyết định.** Chủ dự án chốt 2026-12-26. Token đã đổi được đổi lại khi đủ hai điều kiện:
- nó được đổi chưa quá `oj.auth.refresh-reuse-grace` (30 giây, cũng là trần);
- token thay thế nó còn sống, tức là chưa ai dùng và chưa bị thu hồi.

Khi ấy token thay thế bị bỏ và trang nhận một cặp khác. Token cũ lẫn token bị bỏ đều được ghi là đã đổi lấy
cặp này. Ngoài hai điều kiện trên, luật cũ giữ nguyên. Lệnh đăng xuất mang token đã đổi thì thu hồi token
thay thế nó, để ân hạn không mở lại phiên vừa đăng xuất.

Trang ghi dấu vào phiên đã lưu (`expiresIn: 0`) ngay trước khi gửi yêu cầu đổi. Trang nào mở sau đó mà còn
thấy dấu thì đổi tiếp ngay khi mở, vì trang chỉ gọi đường công khai (đề bài, kỳ thi) không tự làm mới phiên:
để tới lần gọi cần đăng nhập kế tiếp thì 30 giây thường đã hết.

**Lý do.** Một mình trang không chữa được: lúc câu trả lời về thì trang đã đóng. Bỏ token thay thế, chứ không để
hai token cùng sống, vì như vậy mỗi phiên vẫn chỉ có một token dùng được: nếu có kẻ cầm bản sao thì bên dùng
sau, dù là chủ hay kẻ trộm, vẫn làm lộ ra. 30 giây tính từ lượt đổi đầu tiên, gửi lại không kéo dài thêm. Cả
hai vế của phép so đều lấy giờ của Postgres, nên API và CSDL lệch giờ nhau cũng không làm ân hạn dài ra.

**Hệ quả chấp nhận.**
- Kẻ có bản sao của token cũ và gửi nó trong 30 giây sau khi chủ phiên vừa đổi thì vào được, cho tới lần làm
  mới kế tiếp của chủ phiên. Lúc ấy mọi phiên bị thu hồi như trước.
- Mất mạng quá 30 giây hoặc đóng trình duyệt đúng lúc đang làm mới thì lần gửi sau vẫn bị coi là lộ, và người
  dùng phải đăng nhập lại.
- Hai lượt cùng gửi một token thì cả hai được phiên, nhưng chỉ token phát sau cùng dùng được về sau.
  `api.js` xếp hàng các tab bằng `navigator.locks`, nên cảnh này chỉ gặp ở trình duyệt không có nó.
