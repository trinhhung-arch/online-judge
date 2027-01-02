# Đặc tả yêu cầu chức năng (FR) — Online Judge v1.0
### Viết sao cho không mâu thuẫn với NFR

**Bộ ba tài liệu:** `build-order.md` (thứ tự viết code) · `nfrplan.md` (chất lượng) · **tài liệu này** (chức năng)
**Nguyên tắc chi phối:** mỗi FR phải khai báo rõ nó bị NFR nào ràng buộc. FR nào không sống được cùng NFR thì **sửa cách viết hoặc loại bỏ ngay tại bàn giấy**, không để phát hiện ở tuần 11.

---

## PHẦN 0 — Vì sao FR và NFR mâu thuẫn nhau, và mâu thuẫn ở đâu

Mâu thuẫn FR↔NFR gần như không bao giờ đến từ việc ai đó viết sai. Nó đến từ việc **FR được viết bằng ngôn ngữ của người dùng, còn NFR được viết bằng ngôn ngữ của hệ thống** — và hai bên không đọc của nhau.

Ví dụ kinh điển của chính dự án này:

> **FR viết theo bản năng:** *"Người dùng nộp bài và hệ thống trả về kết quả chấm."*
> **NFR bị phá:** toàn bộ kiến trúc `accept ≠ process` — thứ mà plan gốc coi là quyết định quan trọng nhất của M1.

Câu FR trên nghe hoàn toàn vô hại. Nhưng chữ "**trả về**" ép người lập trình viết một request đồng bộ: nộp bài → chờ worker chấm → trả verdict. Hệ quả dây chuyền: worker chậm thì cả site đơ · không thể tắt worker để bảo trì · 500 người nộp cùng lúc là 500 HTTP connection treo · SLO P2 (submit < 300ms) không thể đạt · R1 (không mất bài) sụp đổ vì bài chỉ tồn tại trong bộ nhớ của request đang chờ.

Một chữ trong FR phá năm chỉ số NFR. Đó là lý do tài liệu này tồn tại.

**Cách viết đúng:**

> **FR-SUB-02:** *Hệ thống ghi nhận bài nộp và trả về `submissionId` cùng trạng thái `QUEUED` trong ≤ 300ms. Kết quả chấm được cập nhật sau đó và đẩy tới người dùng qua kênh realtime.*

Cùng một nhu cầu của người dùng, nhưng bây giờ FR **mô tả hành vi quan sát được** thay vì ngầm quy định cách cài đặt.

---

## PHẦN 1 — Năm quy tắc viết FR để không phá NFR

Đây là phần quan trọng nhất tài liệu. Mọi FR mới trong tương lai phải qua được 5 câu hỏi này.

### Quy tắc 1 — FR mô tả hành vi quan sát được, không mô tả cách làm

| ❌ Viết sai | ✅ Viết đúng | NFR được cứu |
|---|---|---|
| "Hệ thống gọi worker chấm rồi trả kết quả" | "Hệ thống nhận bài, trả `submissionId` ≤300ms; kết quả cập nhật sau" | P2, R1, S1 |
| "Hệ thống lưu leaderboard vào Redis" | "Bảng xếp hạng cập nhật trong ≤2s sau khi có verdict mới" | P8, A (Redis chết vẫn chạy) |
| "Worker hỏi server xem có bài nào không mỗi 500ms" | "Bài nộp được nhận chấm trong ≤100ms kể từ khi vào hàng đợi" | P3 |

> Dấu hiệu nhận biết FR viết sai: nó chứa tên công nghệ, hoặc chứa động từ mô tả việc hệ thống làm với chính nó. FR chỉ được nói về những gì **người dùng nhìn thấy**.

### Quy tắc 2 — Không có FR nào được phép "xem tất cả"

Mọi FR trả về danh sách **bắt buộc** có phân trang, và phải ghi rõ giới hạn ngay trong FR.

- ❌ "Người dùng xem lịch sử các bài nộp của mình"
- ✅ "Người dùng xem lịch sử bài nộp của mình, **phân trang cursor-based, tối đa 50 bản ghi/trang**, lọc được theo đề / verdict / ngôn ngữ"

Cứu **S3** (`submissions` 1M+ dòng không degrade) và **P1** (API p95 < 200ms). Một trang "xem tất cả" trên bảng 1 triệu dòng là một câu query không có `LIMIT` — và nó sẽ tồn tại mãi mãi trong code nếu FR cho phép nó ra đời.

### Quy tắc 3 — Mọi FR hiển thị dữ liệu phải khai báo *ai xem được* và *khi nào*

Đây là quy tắc chống rò rỉ testdata (SEC3) và chống gian lận trong contest. Ma trận dưới đây là **một phần của đặc tả**, không phải phụ lục:

| Dữ liệu | GUEST | USER | Tác giả bài nộp | SETTER (đề của mình) | ADMIN |
|---|---|---|---|---|---|
| Đề đã xuất bản | ✅ | ✅ | ✅ | ✅ | ✅ |
| Đề trong contest chưa mở | ❌ | ❌ | ❌ | ✅ | ✅ |
| Testcase **sample** (public) | ✅ | ✅ | ✅ | ✅ | ✅ |
| **Nội dung testcase ẩn** | ❌ | ❌ | **❌** | ✅ | ✅ |
| Verdict bài nộp của mình | — | — | ✅ | ✅ | ✅ |
| **Số thứ tự test bị fail** | — | — | tuỳ `feedback_level` | ✅ | ✅ |
| Log compiler (CE) | — | — | ✅ | ✅ | ✅ |
| Source người khác — ngoài contest | ❌ | tuỳ cấu hình đề | — | ✅ | ✅ |
| Source người khác — **trong contest** | ❌ | **❌** | — | **❌** | ✅ |
| Bảng xếp hạng chưa freeze | ✅ | ✅ | ✅ | ✅ | ✅ |
| Bảng xếp hạng đã freeze | ❄️ | ❄️ | ❄️ | ❄️ | ✅ đầy đủ |
| AI review | — | — | ✅ (ngoài contest) | ❌ | ✅ |
| `audit_log` | ❌ | ❌ | ❌ | ❌ | ✅ |

> ⚠️ Ô quan trọng nhất bảng này: **tác giả bài nộp KHÔNG được xem nội dung testcase ẩn** — kể cả testcase mà chính bài của họ vừa fail. Lý do ở mục 3.1.
>
> **v1.0 chặt hơn bảng này** (chốt 2026-11-11): một bài nộp chỉ tác giả và ADMIN đọc được. Các ô ✅ của SETTER ở dòng "số thứ tự test bị fail", "log compiler", "source người khác — ngoài contest", và ô "tuỳ cấu hình đề" của USER, **chưa có** — không có endpoint liệt kê bài nộp theo đề, cũng không có endpoint đọc source. Mở chúng là một FR mới, phải chặn trong giờ thi.

### Quy tắc 4 — Mọi FR ghi dữ liệu phải khai báo hệ quả khi bị lặp lại

Hệ thống dùng RabbitMQ at-least-once, có reaper, có retry. Nghĩa là **mọi thao tác ghi chắc chắn sẽ có lúc chạy hai lần**. FR phải nói rõ lần thứ hai xảy ra chuyện gì.

| FR | Lặp lại lần 2 thì sao |
|---|---|
| Ghi kết quả chấm | Bị từ chối bởi optimistic lock — verdict cũ giữ nguyên |
| Nộp bài (double-click) | Tạo 2 bài nộp riêng biệt, nhưng rate limit chặn bài thứ 2 |
| Gọi AI review cùng submission | Trả review đã lưu, **không gọi LLM lần nữa, không trừ quota** |
| Rejudge một submission | Tạo `attempt` mới, verdict cũ vẫn lưu trong lịch sử |

Cứu **R2** (0 bài bị chấm 2 lần) và **AI2** (chi phí LLM).

### Quy tắc 5 — Mọi FR chạy lâu là job nền có tiến độ, không phải một request

Ngưỡng: **bất cứ thao tác nào có thể vượt 5 giây**. Ba cái trong hệ thống này:

- Rejudge hàng loạt (có thể là 10.000 bài)
- Upload và validate ZIP đề bài (có thể 200MB)
- Rebuild leaderboard từ Postgres

Cả ba đều phải: trả về `jobId` ngay · có endpoint xem tiến độ · **chạy được tiếp sau khi restart** · và với rejudge thì **ưu tiên thấp hơn bài nộp trực tiếp** (xem mâu thuẫn #2). Trang đang theo dõi một job mà mất mạng, gặp 429 hay máy chủ lỗi thì báo rồi tự hỏi lại, tới khi job xong (2026-12-26).

---

## PHẦN 2 — Danh sách FR theo module

Ký hiệu cột **Ràng buộc NFR**: mã chỉ số trong `nfrplan.md` Phần 1. Cột **Mốc** khớp với plan gốc.

### 2.1 — FR-AUTH · Danh tính và phân quyền  *(M4, tuần 7 — Người A)*

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên |
|---|---|---|---|
| FR-AUTH-01 | Đăng ký bằng email + mật khẩu. Mật khẩu ≥ 8 ký tự, băm BCrypt cost 12. **Giới hạn 10 tài khoản/giờ/IP** (đếm cả lượt hỏng) + **Cloudflare Turnstile** — token phải được giải trên chính tên miền của ta (`hostname` của siteverify ∈ `OJ_TURNSTILE_HOSTNAMES`, từ 2026-09-24). Dấu cách thừa quanh tên đăng nhập được bỏ trước khi gửi (2026-12-30). Form có mật khẩu hay mã một lần khai `method="post"`, nên không có gì nằm trên đường dẫn kể cả khi script của trang chưa tải xong (2026-12-30) | SEC2, A (chống tạo hàng loạt) | Must |
| FR-AUTH-02 | Đăng nhập trả JWT (15 phút) + refresh token (7 ngày). **Không dùng session in-memory**. Trang chỉ xoá phiên khi máy chủ từ chối refresh token (401); quá tải, máy chủ lỗi hay mất mạng thì giữ phiên và báo đúng lý do (2026-12-23). Chỉ refresh token đã đổi lấy token mới mà còn được gửi lại mới bị coi là lộ và làm chết mọi phiên; token chết vì đổi mật khẩu, đăng xuất hay đổi vai trò thì chỉ báo hết phiên (2026-12-24). Token **vừa đổi chưa quá 30 giây** mà token mới chưa ai dùng thì được cặp khác, vì câu trả lời trước có thể chưa về tới trang; trang mở sau đó đổi tiếp ngay khi mở (2026-12-26, ADR 034) | S2, S1 | Must |
| FR-AUTH-03 | Đăng xuất — thu hồi refresh token; lệnh mang token đã đổi thì thu hồi token thay thế nó (2026-12-26) | — | Must |
| FR-AUTH-04 | Đổi mật khẩu (yêu cầu mật khẩu cũ), thu hồi mọi refresh token. **10 lần thử mật khẩu / 15 phút / tài khoản**, chung bộ đếm với bật và tắt 2FA (2026-12-22). Phiên phát đúng lúc đang đổi cũng bị thu hồi, và lượt đăng nhập bằng mật khẩu cũ còn dở thì bị từ chối (2026-12-24) | SEC2 | Must |
| FR-AUTH-05 | Xem và sửa hồ sơ: tên hiển thị, ngôn ngữ ưa dùng. Đề chưa từng soạn thì trang đề chọn sẵn ngôn ngữ ưa dùng (2026-12-30). Danh sách ngôn ngữ chưa tải được thì lưu hồ sơ không làm mất ngôn ngữ đang chọn (2026-12-30) | — | Must |
| FR-AUTH-06 | Ba vai trò USER / SETTER / ADMIN. **Kiểm quyền ở tầng use-case** | SEC2, M-ArchUnit | Must |
| FR-AUTH-07 | ADMIN vô hiệu hoá tài khoản — **không xoá cứng**, dữ liệu bài nộp giữ nguyên. Phiên làm mới bị thu hồi ngay, nhưng access token đang cầm vẫn dùng được tới khi hết hạn — **tối đa `oj.auth.access-ttl` (15 phút), chấp nhận** (2026-11-14): JWT không trạng thái, không tra DB mỗi request. Riêng token ADMIN thì mỗi request đều hỏi lại kho: bị hạ vai trò, vô hiệu hoá hay ẩn danh là mất quyền ngay (2027-01-02, ADR 017). Ẩn danh hoá: bảng xếp hạng giữ dòng và hạng, không trả `handle` (mục 3.5) | R1, audit | Must |
| FR-AUTH-08 | Giới hạn 5 lần đăng nhập **sai**/phút/IP (IPv6 đếm theo dải /64, từ 2026-09-24), khoá tạm 15 phút. Thêm: **≤ 4 phép băm BCrypt song song** (vượt thì 429, không xếp hàng) và **2 giây giữa hai lượt đăng nhập THÀNH CÔNG của cùng một tài khoản** | SEC2, P1/P2 (chống làm nghẽn CPU) | Must |
| FR-AUTH-09 | **Xác minh email** — mã 6 chữ số, hạn 30 phút, 5 lần thử. **Mức mềm: chưa xác minh KHÔNG chặn đăng nhập/nộp bài/dự thi** | A (SMTP không nằm trên đường nào quan trọng) | **Done (v1.1)** — V13, ADR 016 |
| FR-AUTH-09b | Quên mật khẩu qua email | — | **Won't** — giờ đã có kênh đã xác minh để dựa vào, nhưng nó là một cửa chiếm tài khoản nếu làm ẩu. Việc riêng, đặc tả riêng |
| FR-AUTH-10 | Xác thực hai lớp TOTP (RFC 6238) + 10 mã dự phòng dùng một lần. **Bắt buộc với ADMIN**: chưa bật thì không dùng được quyền ADMIN. **10 mã sai liên tiếp / tài khoản → khoá bước 2FA 15 phút** (V15, 2026-09-24). Bật cũng như tắt đều phải nhập mật khẩu hiện tại (2026-12-22). **Bật xong thì thu hồi mọi refresh token**, kể cả của phiên đang dùng — phiên có từ trước chưa từng qua bước mã; access token đã phát còn sống tối đa 15 phút, như FR-AUTH-07 (2026-12-22) | SEC2, SEC3 (ADMIN đọc được testdata mọi đề) | Must |

> **FR-AUTH-01 chọn Turnstile chứ không chọn xác minh email, và đó là hai mục tiêu khác nhau.** Mục tiêu ở đây là chặn **bot tạo tài khoản hàng loạt**. Xác minh email gần như không làm được việc đó: dịch vụ mail dùng-một-lần có hàng nghìn tên miền, một script lấy hộp thư tạm mất vài trăm mili-giây — nó chặn người lười, không chặn bot có chủ đích. Turnstile thì chặn đúng thứ ấy, không cần SMTP, và hệ thống đằng nào cũng đứng sau Cloudflare.
>
> Xác minh email vẫn đáng làm, nhưng cho mục tiêu **có một kênh liên lạc đã xác minh** — quên mật khẩu, báo kết quả kỳ thi. Đó là FR-AUTH-09.
>
> **Cập nhật 2026-09-20 — FR-AUTH-09 đã làm, ở mức mềm (V13, ADR 016).** Hai câu trên vẫn đúng từng chữ, và chính chúng quyết định *mức* chặn: vì mục tiêu không phải chống bot, nhãn `users.email_verified_at` **không chặn gì cả** — chưa xác minh thì vẫn đăng nhập, vẫn nộp bài, vẫn dự thi.
>
> Đó không phải sự nửa vời mà là điều kiện để nhận thêm SMTP vào hệ thống. Lý do hoãn ban đầu — *"thêm một điểm hỏng"* — vẫn đúng; mức mềm không xoá điểm hỏng ấy mà làm cho nó không nằm trên đường nào quan trọng. Nhà cung cấp thư chết thì hôm ấy không ai xác minh được, và **không ai mất quyền vào hệ thống**. Chặn đăng nhập thì một sự cố của họ trở thành sự cố truy cập của ta, đúng vào ngày contest.
>
> **Hai hàng rào này KHÔNG thay thế nhau.** Tắt xác minh email không hạ mức chống bot đi chút nào; tắt Turnstile thì có. Ai định bỏ một trong hai vì "đã có cái kia" là đang bỏ một hàng rào mà không được gì.
>
> Hai chi tiết của thiết kế: captcha kiểm **sau** rate limit theo IP (đặt trước thì một đợt dội 1 000 request biến thành 1 000 lượt gọi ra Cloudflare — ta tự khuếch đại đòn tấn công), và **trước** phần kiểm định dạng lẫn BCrypt. Cloudflare không trả lời thì **từ chối**, cùng lập trường với rate limit đăng ký: cho qua nghĩa là một bot chỉ cần làm nghẽn đường ra internet là vô hiệu hoá cả hàng rào.

> **FR-AUTH-08 nới rộng vì một phép đo, không vì lo xa.** Bản đầu chỉ khoá các lượt **sai**. Nhưng BCrypt cost 12 tốn ~250ms CPU *mỗi lần*, kể cả khi mật khẩu đúng — nên một bot có 1 000 tài khoản hợp lệ chỉ cần đăng nhập **đúng** liên tục là làm nghẽn cả máy, và nó không phải đoán gì vì chính nó đặt mật khẩu lúc đăng ký. Đo trên máy chấm chuẩn ngày 2026-09-05: **17,5 lượt/giây là trần của cả máy**, và lúc ấy chấm bài đứng.
>
> Hai hàng rào mới mua hai thứ khác nhau, và đừng nhầm chúng với nhau. **Trần 4 phép băm song song** là thứ duy nhất chặn được CPU: nó từ chối ngay (429) thay vì xếp hàng, vì xếp hàng nghĩa là giữ luồng Tomcat và kéo mọi endpoint khác chết theo. Đo sau khi sửa: dội 300 lượt đăng nhập cùng lúc, `GET /problems` vẫn 5–6ms. **Giãn nhịp 2 giây** thì *không* cứu CPU — BCrypt đã chạy xong mới biết đăng nhập đúng — nó chỉ chặn phần sau, tức là số dòng `refresh_tokens` sinh ra.
>
> Giãn nhịp chỉ áp cho lượt **thành công**, cố ý: áp cho lượt sai thì bất kỳ ai cũng khoá được người khác ra ngoài bằng cách gõ sai mật khẩu của họ — đúng thứ mà FR-AUTH-08 tính theo IP để tránh.

> **FR-AUTH-10 bắt buộc với ADMIN vì ADMIN đọc được testdata mọi đề.** Một mật khẩu ADMIN bị lộ không phải là mất một tài khoản, mà là mất **tính công bằng** — thứ đứng đầu danh sách không thể thoả hiệp của dự án. DMOJ đặt `DMOJ_REQUIRE_STAFF_2FA = True` mặc định vì cùng lý do.
>
> Ràng buộc quan trọng nhất của thiết kế: **đường bật 2FA phải nằm DƯỚI cổng mà nó mở**. Endpoint `/api/v1/me/2fa` mang `@RequiresRole` mức USER, nên một ADMIN chưa bật 2FA vẫn đăng nhập được, vẫn vào trang hồ sơ được, và vẫn bật được — chỉ quyền ADMIN là chưa dùng được. Đòi ADMIN ở chính endpoint ấy là khoá người quản trị ra ngoài vĩnh viễn, vì không còn ai đủ quyền để gỡ.
>
> **"Quyền ADMIN" nghĩa là MỌI quyền ADMIN, không chỉ các endpoint mang nhãn ADMIN** (sửa 2026-09-23, ADR 017). Bản đầu chỉ chặn ở use-case khai `@RequiresRole(ADMIN)`, nên ADMIN chưa bật 2FA vẫn tải được testdata mọi đề, đọc được source mọi người, xem được đề trước giờ thi và bảng xếp hạng lúc đóng băng — qua các câu `isAdmin()` nằm trong use-case mức SETTER/USER. Giờ ADMIN chưa bật 2FA được đối xử như **SETTER** ở mọi nơi cho tới khi bật; endpoint mang nhãn ADMIN vẫn trả `403 auth.can_hai_lop` để giao diện nói đúng việc phải làm.
>
> Mã dự phòng băm bằng **SHA-256 chứ không BCrypt**: chúng do `SecureRandom` sinh (50 bit), không nằm trong từ điển nào nên làm chậm phép băm không mua thêm gì — mà nhập một mã sai thì server phải duyệt cả 10 mã, tức là 2,5 giây CPU với BCrypt. Cùng lý do `refresh_tokens` lưu SHA-256 của token.

> **Quyết định FR-AUTH-02 là NFR trá hình.** "Đăng nhập" nghe như FR thuần, nhưng chọn JWT hay session quyết định API có scale ngang được không (S1, S2). Đây là lý do FR và NFR phải viết cùng nhau chứ không phải hai người viết hai lần.

### 2.2 — FR-PROB · Quản lý đề bài  *(M1 cơ bản, M4 đầy đủ — A và B)*

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên |
|---|---|---|---|
| FR-PROB-01 | SETTER tạo đề: mã đề, tiêu đề, mô tả Markdown + LaTeX (đoạn giữa hai dấu `$` hoặc `$$` giữ nguyên như người ra đề viết, Markdown không đụng vào — 2026-12-30), giới hạn thời gian, giới hạn bộ nhớ. Hai người cùng sửa một đề thì người lưu sau bị từ chối (409) và chữ vừa gõ còn nguyên trên trang; trang soạn đề hỏi trước khi bỏ chữ chưa lưu, và chỉ xuất bản khi mọi thay đổi đã lưu (2027-01-01) | — | Must |
| FR-PROB-02 | Mô tả đề render server-side, **cache theo hash nội dung** | P1 | Must |
| FR-PROB-03 | Upload testdata qua ZIP (`problem.yaml` + `tests/`). Giới hạn: **≤ 200MB, ≤ 1000 test, tỉ lệ nén ≤ 100:1**. Tệp test được lưu theo kiểu Linux: bỏ BOM ở đầu tệp và `\r` ở cuối dòng, có báo trong tiến độ việc nạp; gói có tệp UTF-16 bị từ chối, nêu tên tệp (2027-01-01) | SEC2 (zip bomb), R (disk) | Must |
| FR-PROB-04 | Đánh dấu từng testcase là **sample** (công khai) hoặc **hidden**, bằng `samples: [1, 2]` trong `problem.yaml`. Test được đánh số theo thứ tự chữ cái của tên tệp. Chỉ nhận số nguyên viết thường: `010`, `1.9`, `1:30` bị từ chối, vì trước đó chúng bị hiểu thành test 8, 1, 90. Số nào chỉ hai tệp khác nhau tuỳ đếm theo chữ cái hay theo giá trị số (`tests/1` … `tests/10`) thì gói cũng bị từ chối, phải đặt tên `01`, `02`, … rồi nạp lại (2026-12-23) | SEC3 | Must |
| FR-PROB-05 | Chọn checker: `exact` · `token` · `float epsilon`. Epsilon phải lớn hơn 0 và nhỏ hơn 1: từ 1 trở lên thì in toàn số 0 cũng được tính là đúng (2027-01-01) | — | Must |
| FR-PROB-06 | Chia subtask/batch, điểm theo nhóm, phụ thuộc giữa nhóm | — | Should |
| FR-PROB-07 | **Đặt `feedback_level` cho đề**: `NONE` / `TEST_INDEX` / `SAMPLE_DETAIL` — xem mâu thuẫn #1. Ở `NONE`, bài `RE` cũng không nói tín hiệu nào (SIGSEGV, SIGFPE…) — tín hiệu là thứ chương trình tự chọn được (2026-11-15, BM-3) — và luồng trực tiếp không gửi tiến độ: lô cuối dừng ở đúng test sai đầu tiên, nên con số "đã chạy N test" chính là số thứ tự đang phải giấu (2026-12-22). **v1.0:** `SAMPLE_DETAIL` chưa có phần input/expected/actual nên đang hiển thị y như `TEST_INDEX`; làm đủ cần mang output thật về qua `oj-contract` | **SEC3** | **Must** |
| FR-PROB-08 | Xuất bản / gỡ đề. Đề chưa xuất bản chỉ tác giả và ADMIN thấy. Đề đã gỡ vẫn đọc được nhưng **không nhận bài nộp mới**, trừ khi nằm trong kỳ thi đang chạy; từ lúc kỳ thi dùng đề bắt đầu tới khi bảng xếp hạng chốt thì chưa gỡ được (2026-12-24). Ở trang soạn đề mở từ một kỳ thi, lưu hay xuất bản đều đưa đề vào kỳ thi đó trước, nên đề kín tới giờ mở (2027-01-01) | SEC (Quy tắc 3) | Must |
| FR-PROB-09 | Danh sách đề: lọc theo tag / độ khó / đã giải, **phân trang 50/trang** | P1, S3 | Must |
| FR-PROB-10 | **Sửa testdata khi đã có bài nộp** → hệ thống cảnh báo, bắt buộc tạo job rejudge, ghi `audit_log`. Mọi lượt chấm, kể cả chấm lại, chạy bằng phiên bản testdata của đề **lúc worker nhận bài**, không phải lúc nộp (2026-12-23, ADR 029); `judge_runs` giữ phiên bản của từng lượt để đối chiếu. Bài đang nằm trong hàng đợi lúc job đi qua cũng không bị bỏ sót: còn chờ thì đổi ngay sang phiên bản hiện tại và giữ nguyên ưu tiên; đang được chấm bằng phiên bản cũ thì job tạm nghỉ, chờ nó có kết quả rồi chấm lại (2026-12-22). Job sinh ra do đổi testdata chỉ lấy bài chưa theo phiên bản hiện tại và chạy tới khi không còn bài nào: đổi testdata lần nữa giữa chừng không phải chấm lại bằng tay, bài nộp sau khi đổi không bị chấm thừa (2026-12-24, ADR 032). Đổi giới hạn thời gian, bộ nhớ, bộ so sánh hay epsilon cũng theo đúng đường ấy: đề sang một phiên bản mới mang nguyên bộ test đang dùng, và bài đã nộp được chấm lại (2027-01-01, ADR 036) | R (toàn vẹn), Quy tắc 5 | Must |
| FR-PROB-11 | **Cấm sửa đề từ lúc contest dùng nó bắt đầu tới khi bảng xếp hạng chốt** — sớm nhất 5 phút sau giờ kết thúc, lâu hơn nếu còn bài chưa chấm xong (2026-12-23, ADR 029; trước đó chỉ cấm tới giờ kết thúc). Với testdata thì kiểm hai lần, lúc nhận gói và ngay trước khi kích hoạt: kỳ thi khai mạc trong lúc đang nạp thì việc nạp hỏng và đề giữ bộ test cũ (2026-12-22) | Tính công bằng | Must |
| FR-PROB-12 | Tải về testdata — chỉ SETTER của đề đó và ADMIN | SEC3 | Should |

> **FR-PROB-06 chưa dùng được** (2026-12-22): phần chấm theo nhóm đã có, nhưng chưa có chỗ nhập nhóm test. Vì thế API từ chối `SUBTASK` (400) và trang soạn đề bỏ lựa chọn này.

> **FR-PROB-03** (2027-01-02): ở trang soạn đề, mở đề khác thì ô chọn gói test trống lại, để gói đã chọn cho đề trước không nạp nhầm vào đề sau.

### 2.3 — FR-SUB · Nộp bài và chấm bài  *(M1 — lõi của toàn dự án)*

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên |
|---|---|---|---|
| FR-SUB-01 | Nộp bài: chọn ngôn ngữ, dán hoặc upload source **≤ 64KB**. Chọn tệp thì mã hiện ở khung soạn để xem lại rồi mới nộp; tệp phải là văn bản UTF-8, và trang hỏi trước khi thay mã đang có (2026-12-24). Khung soạn có số dòng, tô màu, Tab và Enter thụt 4 dấu cách; không dựng được thì trang lùi về ô chữ thường, vẫn nộp được (2026-12-30). Mất kết nối lúc nộp thì trang nói bài có thể đã được nhận và nhắc xem "Bài nộp của tôi" trước khi nộp lại (2026-12-30). Máy chủ hỏng đúng lúc nộp thì trang nói bài có thể chưa được nhận và cũng nhắc như vậy, kho dữ liệu chết thì câu ấy hiện sau khoảng 10 giây; mã quá 64KB thì trang nói ngay, không gửi đi (2027-01-02) | AI2 (giới hạn prompt), SEC | Must |
| FR-SUB-02 | **Hệ thống trả `submissionId` + trạng thái `QUEUED` trong ≤300ms. Verdict đến sau.** | **P2, R1, S1** | **Must** |
| FR-SUB-03 | Vòng trạng thái `QUEUED → JUDGING → DONE`. Bài ở `JUDGING` mà worker **im lặng quá 120s** tự về `QUEUED` — tối đa 2 lần; lần thứ 3 thì nhận `IE` thay vì quay vòng mãi (V16, ADR 019). Mỗi lô tiến độ gia hạn 120s, nên bài chấm lâu mà worker còn sống không bị thu hồi (ADR 026). Slot trống nhận bài trực tiếp trước bài chấm lại; trong cùng loại thì ưu tiên người đang có ít bài được chấm hơn, bằng nhau thì ai nộp trước được trước (2026-12-24, ADR 031) | R1, R3, P6 | Must |
| FR-SUB-04 | Bảy verdict: `AC` `WA` `TLE` `MLE` `RE` `CE` `IE` | — | Must |
| FR-SUB-05 | Theo dõi tiến độ realtime qua SSE, **có fallback REST polling khi mất kết nối**. Tối đa 10 luồng trực tiếp / người, tính chung với bảng xếp hạng; quá thì trang tự hỏi lại định kỳ (2026-12-22). Sự kiện của một lượt chấm cũ đến trễ thì luồng bỏ qua, không hiện đè lên lượt mới hơn (2026-12-22). Hết phiên trong lúc chờ thì trang nói rõ và mời đăng nhập lại; tải kết quả hỏng thì trang tự tải lại (2026-12-24). Luồng còn mở thì trang vẫn hỏi lại mỗi 30 giây, phòng khi tin "chấm xong" không tới; bài bị ẩn trong lúc chờ thì trang nói ra và thôi hỏi (2026-12-30) | U, A (tunnel ngắt) | Must |
| FR-SUB-06 | Trang chi tiết bài nộp hiển thị **đủ lý do cho cả 7 verdict** (bảng 6.2 nfrplan), và luôn ghi rõ bài có tính vào kỳ thi hay chỉ là bài luyện tập: nộp sau giờ kết thúc là bài luyện tập (2026-12-24). Log biên dịch tô nổi dòng báo lỗi; TLE vì chương trình ngồi chờ, như gọi sleep, thì nói đúng như vậy thay vì khuyên tối ưu (2026-12-30). Bài bị dừng vì hết bộ nhớ luôn báo `MLE`, kể cả khi máy chấm đang bận nên thời gian cũng vừa quá hạn (2027-01-02) | U3 | Must |
| FR-SUB-07 | Lịch sử bài nộp của mình: **cursor-based, ≤50/trang**, lọc theo đề/verdict/ngôn ngữ | P1, S3 | Must |
| FR-SUB-08 | **Rate limit 1 bài/10s/user** — là quy tắc nghiệp vụ, hiển thị đếm ngược trên UI. Thêm: mỗi người có tối đa **5 bài chưa chấm xong** cùng lúc, nộp vào kỳ thi đang chạy thì **10**. Chạm trần thì bài mới không được nhận, trang nói rõ lý do, và có một bài chấm xong là nộp lại được ngay. Bài đang chấm lại không tính (2026-12-27, ADR 035). Máy chủ không nhận lượt nộp thì trang nói lý do ngay cạnh nút nộp (2026-12-27) | SEC2, P4 | Must |
| FR-SUB-09 | **Không ai được xoá bài nộp.** ADMIN chỉ ẩn được, có ghi `audit_log`. Bài bị ẩn **không được tính điểm** trên bảng xếp hạng; ẩn hay hiện lại một bài trong kỳ thi thì dòng của người đó (bảng thật và bản chụp đóng băng) được tính lại ngay, kể cả khi bảng đã chốt (khi đó tính theo verdict lúc chốt, 2026-12-26); ẩn rồi hiện lại không làm mất điểm (ADR 027) | R1, audit | Must |
| FR-SUB-10 | Giữ nháp code trong trình duyệt, khôi phục khi mở lại. Mở lại đề thì chọn sẵn ngôn ngữ dùng gần nhất; ngôn ngữ ấy chưa có nháp thì mở nháp đang có. Trình duyệt không lưu được nháp thì trang nói rõ (2026-12-24) | U | Should |
| FR-SUB-11 | Hiển thị thời gian chạy **làm tròn 10ms**, kèm chú thích máy chấm chuẩn. Bộ nhớ **làm tròn lên tới MB** (không bao giờ thấp hơn số đo); số đo thô giữ trong DB (2026-11-15, BM-2) | P7, C (ARM/x86) | Must |
| FR-SUB-12 | Bài `IE` được tự động chấm lại tối đa 2 lần trước khi báo lỗi cho người dùng | R3 | Must |

> **FR-SUB-10** (2026-12-23): mỗi đề giữ riêng một nháp cho từng ngôn ngữ. Nháp lưu sau khi ngừng gõ 0,8 giây,
> và lưu ngay khi đổi ngôn ngữ hoặc rời trang.
> (2026-12-24) Nháp gắn với người đang đăng nhập: người dùng sau trên cùng trình duyệt không thấy nháp của người
> trước, và **đăng xuất là xoá nháp** của người đó. Phiên tự hết hạn thì nháp còn nguyên. Nháp gõ lúc chưa đăng nhập
> thuộc về người đăng nhập đầu tiên mở đề ấy. Bấm Back sau khi đăng xuất hay đổi người thì trang tải lại, không hiện
> lại nội dung của người trước.

### 2.4 — FR-CON · Kỳ thi  *(M5, tuần 10–12 — Người A)*

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên |
|---|---|---|---|
| FR-CON-01 | Tạo contest: tên, thời gian bắt đầu/kết thúc, thể thức (`ICPC`/`IOI`), danh sách đề. Phút phạt từ 0 tới `oj.contest.penalty-minutes-max` (1440). Dài tối đa `oj.contest.max-duration` (7 ngày, `contest.qua_dai`) — kỳ thi đang chạy thì mọi job chấm lại phải nghỉ. Một đề không được nằm trong hai kỳ thi chồng khung giờ (`contest.de_trung_khung_gio`). Bản nháp có sẵn đưa thẳng vào kỳ thi được, không cần xuất bản trước. Đề chưa từng ra kho chung là **đề riêng**: gỡ khỏi kỳ thi cuối cùng của nó thì nó về bản nháp; đề mượn từ kho thì trở lại kho (2027-01-01) | M4-nfr (thêm thể thức = 1 file) | Must |
| FR-CON-02 | Đăng ký tham gia trước giờ bắt đầu. Khách mở kỳ thi cần đăng ký thì trang mời đăng nhập, xong đưa về đúng kỳ thi đó; nút Đăng nhập ở đầu mọi trang cũng đưa về trang đang xem (2026-12-26) | — | Must |
| FR-CON-03 | **Đề của contest chỉ truy cập được trong khung giờ** — kiểm ở tầng use-case, không phải ẩn nút. Trước giờ bắt đầu, trang kỳ thi ghi "Kỳ thi chưa bắt đầu" kèm giờ mở đề, và **tự hiện đề trong vòng 5 giây sau giờ đó** theo giờ máy chủ, không cần tải lại trang (2026-12-24); hết giờ cũng tự chuyển sang "Đã kết thúc" như vậy. Trong giờ thi, ai chưa đăng nhập hoặc chưa đăng ký thì trang kỳ thi nói rõ vì sao không mở được đề; trang đề vẫn chỉ trả lời "không tìm thấy" (2026-12-26). Token quá 15 phút không bị coi là khách: máy chủ trả 401 `auth.token_het_han` để trang đổi phiên rồi hiện đề (2026-12-30). Đề còn được dùng ở một kỳ thi sau thì kỳ thi đang chạy quyết định ai mở được đề; nó kết thúc là đề khoá lại tới giờ của kỳ sau (2026-12-23). Chủ đề và chủ kỳ thi chỉ xem trước được khi còn là SETTER (2027-01-02) | SEC (Quy tắc 3) | Must |
| FR-CON-04 | Bảng xếp hạng cập nhật **≤2s** sau verdict mới. Chỉ người có ít nhất một bài đã chấm mới có dòng — đăng ký mà không nộp thì không có điểm, không có dòng. Hiển thị **top 50 + vùng quanh mình** (2 dòng mỗi phía, `oj.contest.neighborhood-size`; hạng của mình lấy từ cùng câu), không tải toàn bộ. Sau giờ kết thúc vẫn cập nhật tới khi hết bài chờ chấm (ADR 021). Bài của người ra đề và ADMIN nộp trong giờ thi là bài luyện tập, không lên bảng. Cập nhật trực tiếp cần đăng nhập (trần luồng ở FR-SUB-05), đứt thì trang tự nối lại; khách và người chưa mở được luồng xem bảng qua REST, trang hỏi lại mỗi 10 giây (2026-12-23) | **P8, P1** | Must |
| FR-CON-05 | Đóng băng bảng xếp hạng N phút cuối; ADMIN vẫn xem được bản đầy đủ. Bản đóng băng chỉ gồm bài nộp trước `freeze_at`, chụp đúng một lần kể cả khi bảng đang trống; bài nộp trước giờ ấy mà chấm xong sau lúc chụp thì được chụp bù ngay (ADR 022). Trang ghi rõ bảng đóng băng từ lúc nào, và nhắc ADMIN rằng mình đang thấy kết quả thật. Cột "Chờ" đếm lúc đọc số bài nộp sau `freeze_at`, không đếm bài đã ẩn; người chỉ nộp sau giờ đóng băng vẫn hiện với 0 điểm | — | Must |
| FR-CON-06 | `ICPCFormat`: penalty time tính theo phút, làm tròn xuống từng đề — chỉ `WA`/`TLE`/`MLE`/`RE` tính là lần sai, `CE` và `IE` không bị phạt · `IOIFormat`: điểm subtask, lấy lần cao nhất, quy đổi theo `points` của đề: ⌊score × points / max_score⌋ (ADR 023) | — | Must |
| FR-CON-07 | Sau khi contest kết thúc: mở đề ra ngoài, **mở lại AI review**, công bố bảng xếp hạng đầy đủ — tự động lúc bảng chốt nếu bật `revealAfterEnd` (mặc định), tắt thì chờ ADMIN công bố | AI (công bằng) | Must |
| FR-CON-08 | ADMIN chạy job **rebuild bảng xếp hạng từ Postgres** — job nền có tiến độ: `POST /api/v1/contests/{id}/standings/rebuild` → 202 kèm `jobId`, theo dõi ở `GET /api/v1/jobs/{jobId}`. Chỉ chạy được sau giờ kết thúc (409 `contest.chua_ket_thuc`), mỗi kỳ thi một job đang sống (409 `job.dang_chay`). Dựng lại xoá luôn dấu đã chốt, nên bảng được chốt lại từ đầu; kỳ thi hẹn tự công bố mà chưa công bố thì được công bố ở lượt chốt đó (2026-12-23). Kỳ thi còn bài chưa chấm lại bằng phiên bản testdata hiện tại thì job tạm nghỉ, giữ nguyên bảng cũ và tự dựng khi chấm lại xong, nên bảng không trộn hai bộ test (2026-12-24, ADR 032). Trên trang kỳ thi đã kết thúc, ADMIN có nút "Dựng lại bảng xếp hạng": hỏi lại trước khi xoá, hiện tiến độ (2026-12-27) | Quy tắc 5, A (Redis chết) | Must |
| FR-CON-09 | Job đối soát dữ liệu denormalize + metric `drift` + alert. So điểm, phạt, số bài đạt và giờ ghi điểm cuối của từng người, tới đúng bài mà bảng đã tính, nên bài đang chờ không bị báo lệch. Bảng đã chốt, hoặc đứng im khi có bài chấm xong quá `oj.contest.standings-grace` mà chưa lên bảng, thì so với mọi bài đã chấm (2026-12-23). Bảng chỉ chốt khi không còn bài chờ chấm lẫn việc chấm lại nào của các đề trong kỳ thi, và ngay trước khi chốt thì đối chiếu cả bảng, ai lệch thì tính lại, nên chấm lại xong trước lúc chốt là vào bảng. Chấm lại sau lúc chốt thì bảng giữ kết quả cũ, ADMIN muốn đổi thì dựng lại (FR-CON-08). `drift` tính riêng từng kỳ thi trong `oj.contest.drift-check-window` (2026-12-27, ADR 021) | R | Must |
| FR-CON-10 | Virtual participation | — | **Should** — ứng viên đầu tiên bị cắt nếu thiếu thời gian. ❌ **đã cắt thật**: M5 chốt ở FR-CON-01→09 |

> **FR-CON-01 — ai được soạn kỳ thi** (bổ sung 2026-09-23, `bao-mat-plan.md` Lỗ 10). Chỉ **chủ kỳ thi** (người tạo) hoặc ADMIN gắn, gỡ, đổi nhãn đề hay soạn đề riêng trong kỳ thi đó; và chỉ gắn được **đề của chính mình** (ADMIN: mọi đề). Lý do: gắn một đề vào kỳ thi là giấu nó khỏi kho (FR-CON-03), khoá chủ đề không sửa được (FR-PROB-11) và làm nó không bao giờ xoá được — ba việc làm trên tài sản của người khác. Kỳ thi nhiều người ra đề thì ADMIN ghép, hoặc chủ kỳ thi soạn đề ngay trong kỳ thi (V10). Người không được soạn nhận **404**, không 403; đề của người khác và id không có thật nhận **cùng một câu**. Chủ kỳ thi gỡ một đề riêng do ADMIN gắn hộ thì đề đó cũng về bản nháp, dù họ không phải chủ đề (2027-01-01).

> **FR-CON-04** (2026-12-27): tên hiển thị được phép trùng nhau, nên bảng ghi kèm tên đăng nhập khi hai tên khác
> nhau. Tên dài gõ liền thì ngắt dòng trong ô, không đẩy các cột điểm ra khỏi khung.

> **FR-CON-04, FR-SUB-05** (2026-12-30): Redis không trả lời thì luồng trực tiếp đóng trong vài giây, không báo lỗi, và
> trang hỏi lại định kỳ. Luồng im quá 45 giây (mất ba nhịp giữ kết nối) thì trang coi là đứt, ghi "Mất kết nối, đang nối
> lại…" và tự nối lại. Mọi trang chờ một lần đọc dữ liệu tối đa 30 giây; nộp bài và các lệnh ghi khác không bị cắt. Tên
> hiển thị nằm trong khung riêng: ký tự đảo chiều chữ hay dấu chồng dấu trong tên không làm đọc sai tên đăng nhập đi kèm.

> **FR-CON-04, FR-SUB-05** (2027-01-02): một người xem ngừng nhận dữ liệu thì chỉ luồng của họ đứng, nhịp giữ kết nối
> của mọi người khác vẫn chạy. Bảng vừa chốt thì người đang xem luôn được báo một lần, phòng khi tin của bài cuối đã mất.

### 2.5 — FR-AI · AI Code Reviewer  *(tuần 14–15 nếu chọn phương án C)*

> ## ⚠️ TOÀN BỘ MỤC NÀY CHƯA ĐƯỢC LÀM
>
> Package `dev.oj.ai` **không tồn tại**. Không có `ai_reviews`, không có `ai_quota_usage`,
> không có endpoint nào. Kiểm lại bất cứ lúc nào:
> `ls oj-api/src/main/java/dev/oj/` — hiện có 4 module nghiệp vụ, không có `ai`.
>
> **Ba mảnh đã tồn tại sẵn, và chúng là móc chờ chứ không phải tính năng:**
> - `SystemSettings.AI_REVIEW` (`platform/settings/SystemSettings.java`) — hằng số cho kill
>   switch (FR-AI-09), đã có từ M6
> - `oj.ai.daily-quota: 5` trong `application.yml` — con số đã chốt, chưa ai đọc nó
> - `oj.ai.timeout: 30s` — cũng vậy. Ba dòng cấu hình không đọc bởi mã nào là ba dòng
>   **không** được coi là bằng chứng tính năng tồn tại.
>
> Cột **Ưu tiên** dưới đây là ưu tiên *khi làm*, không phải trạng thái. Đừng đọc "Must" thành
> "đã có".

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên | Trạng thái |
|---|---|---|---|---|
| FR-AI-01 | Nút "Nhận góp ý AI" trên trang chi tiết bài nộp — **do người dùng bấm, không tự động** | **AI2** | Must | ❌ chưa làm |
| FR-AI-02 | **Chỉ khả dụng ngoài thời gian contest.** Kiểm ở tầng use-case theo `contest.status` | Tính công bằng | Must | ❌ chưa làm |
| FR-AI-03 | Quota 5 review/ngày/user, UI hiển thị số lượt còn lại | AI2 | Must | ❌ chưa làm |
| FR-AI-04 | Review trả về dạng Markdown, hiển thị dần qua SSE | U, AI1 | Should | ❌ chưa làm |
| FR-AI-05 | **Nội dung review: nhận xét độ phức tạp, phong cách, gợi ý hướng sửa. KHÔNG đưa mã giải hoàn chỉnh** | Giá trị sư phạm | Must | ❌ chưa làm |
| FR-AI-06 | Review được lưu; xem lại **không gọi LLM, không trừ quota** | AI2, Quy tắc 4 | Must | ❌ chưa làm |
| FR-AI-07 | Nút 👍/👎 cho mỗi review | M (cải thiện prompt) | Should | ❌ chưa làm |
| FR-AI-08 | Khi LLM lỗi: hiện "tạm không khả dụng", **không trừ quota, verdict không ảnh hưởng** | AI1, A | Must | ❌ chưa làm |
| FR-AI-09 | ADMIN có **kill switch** tắt toàn bộ AI review tức thì | AI2, A | Must | ❌ chưa làm |

### 2.6 — FR-ADM · Quản trị và vận hành  *(M6, tuần 11–12)*

| ID | Yêu cầu | Ràng buộc NFR | Ưu tiên |
|---|---|---|---|
| FR-ADM-01 | **Rejudge hàng loạt** — job nền, có tiến độ, dừng/tiếp được, **ưu tiên thấp hơn bài nộp trực tiếp** | **P4, P6**, Quy tắc 5 | Must |
| FR-ADM-02 | Xem `audit_log`, lọc theo người thực hiện / hành động / thời gian, phân trang | SEC, S3 | Must |
| FR-ADM-03 | Quản lý người dùng: đổi vai trò, vô hiệu hoá | SEC | Must |
| FR-ADM-04 | Dashboard vận hành: độ dài hàng đợi · thời gian chờ · số worker sống · số bài đã chấm và tỉ lệ IE, cả hai đếm từ lúc API khởi động (2027-01-02) · drift, kèm đường dẫn tới từng kỳ thi đang lệch (2026-12-27) · chi phí LLM | P, R3, AI2 | Must |
| FR-ADM-05 | **Trang trạng thái công khai**: "hiện có N bài đang chờ, thời gian chờ ước tính Xs", kèm mục "Máy chấm" ghi những chỗ khác với máy tính của thí sinh (2026-12-24). Một máy chấm được đếm là online khi nó đã xin bài trong 2 phút gần nhất, hoặc đang giữ một bài; không còn máy nào thì trang nói rõ và bỏ trống thời gian chờ ước tính (2027-01-01) | U, A | Should |
| FR-ADM-06 | Bật/tắt nhận bài nộp mới (chế độ bảo trì) — bài đang chấm vẫn chấm xong. Trang đề mở lúc bảo trì khoá nút nộp, hỏi lại mỗi 10 giây và tự mở nút khi hết bảo trì (2026-12-26) | A, R1 | Must |

---

## PHẦN 3 — Mười hai mâu thuẫn FR ↔ NFR đã phát hiện và cách giải quyết

Đây là phần bạn nên đọc kỹ nhất. Mỗi mục có cấu trúc: *cách viết bản năng → NFR bị phá → cách viết lại*.

### 3.1 — Hiển thị test bị sai ↔ SEC3 (không rò rỉ testdata) ⚠️ NGHIÊM TRỌNG NHẤT

**FR bản năng:** *"Khi bài sai, hiển thị input, expected output và actual output của test bị sai để người dùng biết sửa."*

**NFR bị phá:** SEC3 — 0 đường rò rỉ testdata.

**Vì sao:** đây không phải rủi ro lý thuyết mà là **một thuật toán rút trích**. Người dùng nộp một chương trình cố tình in sai ở test 1 → nhận được nội dung test 1. Nộp tiếp chương trình đúng ở test 1, sai ở test 2 → nhận test 2. Lặp lại N lần là có **toàn bộ bộ test**. Sau đó nộp một chương trình chỉ chứa bảng tra cứu đáp án — AC tuyệt đối mọi bài.

**Cách viết lại — FR-PROB-07, ba mức phản hồi cấu hình theo từng đề:**

| Mức | Người dùng thấy | Dùng khi |
|---|---|---|
| `NONE` | Chỉ verdict (`WA`), không nói test nào | Contest thể thức ICPC |
| `TEST_INDEX` | "Sai ở test 7/50" — **chỉ số thứ tự, không có nội dung** | Mặc định cho luyện tập |
| `SAMPLE_DETAIL` | Đầy đủ input/expected/actual **nhưng chỉ với testcase đã đánh dấu sample** (v1.0 chưa làm, xem FR-PROB-07) | Bài dành cho người mới |

> Quy tắc tuyệt đối: **nội dung testcase ẩn không bao giờ rời khỏi worker.** Không qua API, không qua log, không qua thông báo lỗi, không qua prompt LLM.
>
> Điều này sửa lại dòng "WA" trong bảng 6.2 của `nfrplan.md` — bản đó viết *"(nếu đề cho phép) input/expected/actual"* còn quá lỏng. `feedback_level` là cách nói chính xác của cùng ý đó.

### 3.2 — Rejudge hàng loạt ↔ P4/P6 (throughput và thời gian chờ)

**FR bản năng:** *"ADMIN chấm lại toàn bộ bài nộp của một đề."*

**NFR bị phá:** P6 (p95 chờ < 5s) và trong trường hợp xấu là R1.

**Vì sao:** một đề phổ biến có 10.000 bài nộp. Đẩy hết vào cùng hàng đợi với bài nộp trực tiếp → với throughput 5 bài/s, hàng đợi tắc **33 phút**. Người dùng nộp bài trong khoảng đó chờ nửa tiếng. Nếu đúng lúc contest thì hỏng contest.

**Cách viết lại — FR-ADM-01:**
- **Hai hàng đợi riêng**: `judge.live` (ưu tiên cao) và `judge.rejudge` (ưu tiên thấp). Worker luôn hút cạn `live` trước.
- Rejudge **giới hạn tốc độ**: tối đa 30% năng lực chấm, tính cả bài đang chờ lẫn bài đang chấm, tự động giảm về 0 khi `queue_wait` của live vượt 5s.
- Job có tiến độ, dừng/tiếp được, **sống sót qua restart**.
- **Cấm chạy rejudge khi có contest đang diễn ra** — kiểm ở tầng use-case.
- Verdict cũ **không bị ghi đè mà lưu thành `attempt` mới**, để đối chiếu khi rejudge cho kết quả khác.

### 3.3 — "Kết quả chấm trả về ngay" ↔ P2 + accept≠process

Đã phân tích ở Phần 0. **FR-SUB-02** là cách viết đúng. Nhắc lại ở đây vì đây là mâu thuẫn có sức phá hoại lớn nhất và cũng dễ tái phạm nhất — bất cứ ai viết lại FR mà không đọc tài liệu này đều sẽ viết "trả về kết quả".

### 3.4 — Bảng xếp hạng realtime ↔ P1 (API < 200ms) với 1000 thí sinh

**FR bản năng:** *"Bảng xếp hạng hiển thị thứ hạng của tất cả thí sinh, cập nhật realtime."*

**NFR bị phá:** P1 và P8. Một contest 1000 người × 10 đề = 10.000 ô điểm. Render toàn bộ mỗi lần có verdict mới, cho 1000 người đang mở trang, là ~10 triệu ô/giây.

**Cách viết lại — FR-CON-04:**
- Hiển thị **top 50 + 5 dòng quanh vị trí của chính mình** (Redis `ZRANGE` + `ZRANK`, cả hai O(log n))
- Cập nhật **theo lô mỗi 2 giây**, không phải mỗi verdict — đúng bằng SLO P8
- Phân trang khi muốn xem sâu hơn
- Đóng băng theo FR-CON-05 làm giảm tải hẳn ở giai đoạn cao điểm nhất

### 3.5 — Xoá tài khoản ↔ R1 (không mất dữ liệu) và tính toàn vẹn bảng xếp hạng

**FR bản năng:** *"Người dùng có quyền xoá tài khoản của mình."*

**NFR bị phá:** R1, `audit_log` append-only, và tính đúng đắn của mọi bảng xếp hạng lịch sử — xoá cứng một người từng đứng hạng 3 làm sai vĩnh viễn bảng xếp hạng contest đó.

**— FR-AUTH-07:** **ẩn danh hoá, không xoá.** Tên hiển thị → `[đã xoá #1234]`, email và mật khẩu bị xoá thật, cùng bí mật hai lớp, mã dự phòng và các lượt đăng nhập đã gõ bằng email ấy (2026-12-24); token người ấy còn cầm không sửa được hồ sơ nữa, nên tên thật không quay lại (2027-01-02); bài nộp và thứ hạng giữ nguyên. Ghi vào `audit_log`. Bảng xếp hạng giữ dòng nhưng **không trả `handle`** của người đã ẩn danh hoá (2026-11-14) — `handle` vẫn nằm trong `users`, và cache bảng có thể còn giữ tên cũ tối đa 60 giây.
### 3.6 — Hiển thị thời gian chạy chính xác ↔ P7 (độ lệch <5%) và C (ARM vs x86)

**FR bản năng:** *"Hiển thị thời gian chạy của bài nộp, ví dụ 0.023s."*

**NFR bị phá:** P7. Độ lệch đo lường là ±5% — nghĩa là chữ số hàng mili giây **là nhiễu, không phải thông tin**. Hiển thị nó tạo ra một trò chơi giả: người dùng nộp lại 10 lần để "tối ưu" từ 23ms xuống 21ms, trong khi thực tế họ chỉ đang lấy mẫu ngẫu nhiên. Tệ hơn: tốn 10 lượt chấm cho 0 giá trị.

**Cách viết lại — FR-SUB-11:** làm tròn đến **10ms**, kèm chú thích *"đo trên máy chấm chuẩn, sai số ±5%"*. Bảng xếp hạng theo tốc độ (nếu có) chỉ xếp theo bậc, không theo giá trị tuyệt đối.

### 3.7 — AI review "cho mọi bài nộp" ↔ AI2 (chi phí) và tính công bằng

Đã xử lý ở `nfrplan.md` Phần 10. FR tương ứng: **FR-AI-01** (bấm nút, không tự động) + **FR-AI-02** (tắt trong contest) + **FR-AI-03** (quota). Ba FR này là hình chiếu trực tiếp của ba NFR.

Bổ sung một mâu thuẫn chưa nhắc: **FR-AI-05 — AI không được đưa mã giải hoàn chỉnh.** Nếu AI viết luôn lời giải đúng, tính năng này biến từ công cụ học thành công cụ gian lận, và toàn bộ dữ liệu "đã giải bao nhiêu bài" của hệ thống mất ý nghĩa. Đây là ràng buộc **nghiệp vụ**, phải nằm trong prompt và có test kiểm chứng.

### 3.8 — Upload ZIP đề bài ↔ SEC2 và giới hạn đĩa

**FR bản năng:** *"SETTER upload testdata bằng file ZIP."*

**NFR bị phá:** SEC2 (zip bomb: file 1MB giải nén thành 100GB), R (đầy đĩa trên máy host — mà đây là laptop cá nhân), và Quy tắc 5 (upload 200MB không thể là request đồng bộ).

**Cách viết lại — FR-PROB-03** với giới hạn **nằm trong đặc tả, không phải trong config ẩn**: ≤200MB nén · ≤2GB sau giải nén · tỉ lệ nén ≤100:1 · ≤1000 testcase · chặn đường dẫn tuyệt đối và `..` bằng **danh sách cho phép** · validate `problem.yaml` trước khi ghi bất cứ file nào · câu lỗi trích tối đa 64 ký tự của tên tệp hay khoá bị từ chối, ký tự điều khiển thành `?` · chạy như job nền có tiến độ.

> **Về symlink** — bản trước liệt kê "chặn symlink" cùng với `..` và đường dẫn tuyệt đối.
> Ba thứ đó chống cùng một mối nguy: *ghi ra ngoài thư mục đích*. `ZipTestdataValidator`
> **không bao giờ ghi ra hệ thống tệp** — mọi nội dung đi thẳng vào kho content-addressed
> dưới khoá sha256 — nên một entry symlink chỉ là một file có nội dung là chuỗi đường dẫn,
> và nó được lưu như một chuỗi vô hại. Mối nguy bị loại **theo cấu trúc**, và vì thế
> **không có phép kiểm symlink nào, cũng không có test nào cho nó**.
>
> ⚠️ Điều kiện của lập luận ấy là *không ghi ra đĩa*. Ai đổi lớp này sang giải nén ra thư
> mục tạm sẽ làm mối nguy sống lại mà **không một test nào đỏ** — lúc đó phải thêm phép
> kiểm symlink thật. Xem javadoc `ZipTestdataValidator` mục "Vì sao KHÔNG có phép kiểm
> symlink" và `docs/bao-mat-plan.md` Tầng 2.

### 3.9 — Xem source người khác ↔ tính công bằng contest

**FR bản năng:** *"Người dùng xem được bài giải đã AC của người khác để học hỏi."*

**NFR bị phá:** tính công bằng — trong contest thì đây là gian lận trực tiếp.

**Cách viết lại:** ba trạng thái theo ma trận Quy tắc 3 — **trong contest: cấm tuyệt đối** · ngoài contest, đề thường: tuỳ cấu hình của đề, mặc định **tắt** · sau khi contest kết thúc: mở theo cấu hình. Kiểm ở tầng use-case, vì một API trực tiếp bỏ qua UI là chuyện 5 phút.

### 3.10 — SSE cho mọi trang ↔ 1000 kết nối đồng thời + giới hạn tunnel

**FR bản năng:** *"Mọi trang cập nhật realtime."*

**NFR bị phá:** A (Cloudflare Tunnel giới hạn thời gian sống kết nối), và tài nguyên host.

**Cách viết lại:** SSE **chỉ trên hai trang** — chi tiết bài nộp (FR-SUB-05) và bảng xếp hạng contest (FR-CON-04). Mọi trang khác dùng REST thường. **Fallback polling bắt buộc** ở cả hai, vì kết nối *sẽ* đứt.

### 3.11 — "Nộp bài không giới hạn" ↔ P4 và SEC2

**FR bản năng:** *"Người dùng nộp bài bao nhiêu lần tuỳ ý."*

**NFR bị phá:** P4 — một người viết script nộp 1000 lần/phút là chiếm trọn năng lực chấm của cả hệ thống.

**Cách viết lại — FR-SUB-08:** rate limit **là quy tắc nghiệp vụ được công bố**, không phải cơ chế kỹ thuật ẩn: 1 bài/10s/user, UI hiển thị đếm ngược. Người dùng hiểu và chấp nhận; một giới hạn ẩn thì bị coi là lỗi. Nộp đúng nhịp vẫn dồn được hàng dài khi bài nào cũng chấm lâu, nên có thêm trần bài chưa chấm xong: 5 mỗi người, trong kỳ thi 10 (2026-12-27, ADR 035).

### 3.12 — Sửa đề sau khi đã có bài nộp ↔ tính toàn vẹn dữ liệu

**FR bản năng:** *"SETTER sửa đề và testdata bất cứ lúc nào."*

**NFR bị phá:** tính toàn vẹn — bài AC hôm qua có thể phải là WA hôm nay, nhưng bảng xếp hạng vẫn ghi AC.

**Cách viết lại — FR-PROB-10 và FR-PROB-11:** sửa mô tả đề thì tự do · **sửa testdata hoặc giới hạn thì bắt buộc sinh job rejudge**, có cảnh báo rõ số bài bị ảnh hưởng, ghi `audit_log` · **cấm hoàn toàn từ lúc contest dùng đề bắt đầu tới khi bảng xếp hạng chốt**.

---

## PHẦN 4 — Ma trận truy vết FR ↔ NFR

Đọc theo cột để trả lời "NFR này được bảo vệ bởi những FR nào", đọc theo hàng để trả lời "FR này bị ràng buộc bởi gì".

| Nhóm FR | P | S | SEC | R | U | A | M | C | AI |
|---|---|---|---|---|---|---|---|---|---|
| FR-AUTH | · | **●** | **●** | ● | · | · | · | · | · |
| FR-PROB | ● | ● | **●** | ● | ● | · | ● | ● | · |
| FR-SUB | **●** | **●** | **●** | **●** | **●** | ● | · | ● | · |
| FR-CON | **●** | ● | **●** | ● | ● | ● | ● | · | ● |
| FR-AI | ● | · | **●** | ● | ● | ● | ● | · | **●** |
| FR-ADM | **●** | ● | ● | **●** | ● | **●** | ● | · | ● |

**●** = có ràng buộc · **● đậm** = ràng buộc quyết định, sai là phải viết lại kiến trúc

**Ba ô đáng chú ý:**
- **FR-SUB × R** — nhóm FR lõi gánh yêu cầu độ tin cậy nặng nhất. Đây là lý do plan gốc bắt làm chung M1, không chia đôi.
- **FR-PROB × SEC** — mọi đường rò rỉ testdata đều bắt nguồn từ một FR trong nhóm này.
- **FR-ADM × A** — FR quản trị quyết định hệ thống có vận hành được lúc 2 giờ sáng giữa contest hay không.

---

## PHẦN 5 — FR bị loại vì mâu thuẫn NFR

Danh sách này quan trọng ngang danh sách FR được nhận. Mỗi dòng là một cuộc tranh luận không phải mở lại.

| FR bị loại | NFR mâu thuẫn | Lý do |
|---|---|---|
| **Custom checker do người dùng viết** | SEC1 | Chạy code tuỳ ý của người dùng **với quyền của hệ thống chấm** — phá vỡ toàn bộ mô hình sandbox. Plan gốc đã loại, giữ nguyên |
| **Bài tương tác (interactive)** | P7, SEC1 | Cần hai chiều stdin/stdout đồng thời trong sandbox, và làm việc đo CPU time trở nên không đáng tin |
| **Chống đạo văn (MOSS)** | M, thời gian | Là một dự án riêng, không phải một tính năng |
| **Xem toàn bộ bảng xếp hạng không phân trang** | P1, S3 | Xem mâu thuẫn #4 |
| **Xoá cứng tài khoản / bài nộp** | R1, audit | Xem mâu thuẫn #5 và #12 |
| **Hiển thị nội dung testcase ẩn cho tác giả bài nộp** | SEC3 | Xem mâu thuẫn #1 — đây là cái dễ bị nhân nhượng nhất, đừng nhân nhượng |
| **AI review tự động cho mọi bài** | AI2 | Xem mâu thuẫn #7 |
| **Thông báo email khi có kết quả** | A, M | Cần SMTP + hàng đợi email + xử lý bounce. SSE đã giải quyết đúng nhu cầu đó |
| **OAuth (Google/GitHub)** | M, thời gian | Plan gốc đã loại. ~~2FA~~ từng đứng chung dòng này — **đã nhận lại** thành FR-AUTH-10 (Must, V11), vì ADMIN đọc được testdata mọi đề nên một mật khẩu ADMIN bị lộ là mất tính công bằng. Xem ghi chú dưới bảng 2.1 |
| **Đa ngôn ngữ giao diện (i18n)** | M, thời gian | Plan gốc đã loại |
| **Rating Elo** | M | Cần dữ liệu nhiều contest mới có ý nghĩa. v1.1 |

---

## PHẦN 6 — Gắn FR vào mốc, và cảnh báo về khối lượng

| Mốc | Tuần | FR bắt buộc xong | Ghi chú |
|---|---|---|---|
| **M1** | 1–2 | FR-SUB-02, 03, 04 · FR-PROB-01 (tối giản) | **Lõi. Không có FR nào khác được chen vào đây** |
| M2 | 3–4 | (không có FR mới — toàn bộ là NFR sandbox) | Đây là mốc thuần chất lượng |
| M3 | 5–6 | FR-SUB-05, 06 · FR-PROB-05, 06 | Realtime + checker + đa ngôn ngữ |
| M4 | 7–9 | FR-AUTH-01→08, 10 · FR-PROB-02, 03, 04, 07, 08, 09 · FR-SUB-01, 07, 08, 10, 11 | **Mốc nặng nhất — 20 FR** |
| M5 | 10–12 | FR-CON-01→09 | FR-CON-10 là cái cắt đầu tiên |
| M6 | 10–12 | FR-ADM-01→06 · FR-SUB-09, 12 · FR-PROB-10, 11, 12 | |
| — | 14–15 | FR-AI-01→09 | Chỉ khi chọn phương án C ở `nfrplan.md` 10.7 |

> ⚠️ **Cảnh báo khối lượng:** M4 gánh 20 FR trong 3 tuần. Plan gốc ước lượng M4 là **82h** (tổng task 4.1–4.9), **chưa tính** FR-PROB-07 (`feedback_level`), FR-SUB-11, và phần SSE-qua-Redis mà `nfrplan.md` 3.2 bổ sung. Thực tế gần **95h** — với ~100h công của cả team trong 3 tuần thì kín lịch, không còn khoảng trống.
>
> Nếu tuần 8 thấy chậm, thứ tự cắt: **FR-PROB-12 → FR-SUB-10 → FR-PROB-06 (subtask) → FR-CON-10**. Tuyệt đối không cắt FR-PROB-07 — nó là biện pháp chống rò rỉ testdata, không phải tính năng.

---

## PHẦN 7 — Quy trình cho mọi FR mới trong tương lai

Khi một trong hai bạn (hoặc giảng viên hướng dẫn) đề xuất một tính năng mới, chạy qua sáu câu hỏi này **trước khi** ghi vào board:

1. **FR này có mô tả cách làm không?** Nếu có tên công nghệ hoặc động từ nội bộ → viết lại theo Quy tắc 1.
2. **Nó có trả về danh sách không?** Nếu có → phân trang, ghi giới hạn vào chính FR.
3. **Nó hiển thị dữ liệu gì, cho ai, khi nào?** Điền vào ma trận Quy tắc 3. Nếu có ô nào liên quan testdata → dừng lại, xem lại mâu thuẫn #1.
4. **Chạy hai lần thì sao?** Nếu chưa trả lời được → chưa xong đặc tả.
5. **Có thể vượt 5 giây không?** Nếu có → job nền, và phải trả lời được nó cạnh tranh tài nguyên với bài nộp trực tiếp thế nào.
6. **Nó chạm vào contest đang diễn ra không?** Nếu có → mặc định **cấm**, rồi mới bàn ngoại lệ.

Sáu câu này mất 10 phút. Mười hai mâu thuẫn ở Phần 3 đều sẽ bị bắt bởi ít nhất một trong sáu câu.

---

## Một câu cuối

Ba tài liệu của dự án này trả lời ba câu hỏi khác nhau: plan gốc trả lời *khi nào làm gì*, `nfrplan.md` trả lời *tốt đến mức nào*, tài liệu này trả lời *làm được những gì*.

Nhưng điều quan trọng nhất nằm ở chỗ giao nhau, và nó gọn trong một câu:

**Trong một Online Judge, phần lớn các tính năng nghe hợp lý nhất lại chính là các tính năng phá hoại hệ thống — vì thứ hệ thống này bán là sự công bằng, mà công bằng thì bị phá bởi những thứ trông rất giống lòng tốt.**

"Cho người dùng xem test họ làm sai" · "cho họ nộp bao nhiêu lần tuỳ thích" · "cho AI giải thích chỗ sai" · "cho họ xem bài giải của người khác" — cả bốn đều là thiện ý, và cả bốn đều nằm trong Phần 3 của tài liệu này.

---

## Phụ lục — Hai chỗ cần sửa trong `nfrplan.md` — ✅ **CẢ HAI ĐÃ XONG**

Rà soát chéo từng phát hiện hai điểm không khớp. Kiểm lại ngày 2026-09-20: **cả hai đã được
sửa trong `nfrplan.md`**, nên bảng dưới đây là hồ sơ, không phải việc cần làm.

| Vấn đề | Chi tiết | Xử lý | Trạng thái |
|---|---|---|---|
| **U3 thiếu trong bảng SLO** | `nfrplan.md` mục 6.1 định nghĩa U3 ("mọi verdict giải thích được") nhưng bảng SLO Phần 1 chỉ có U1, U2 | Thêm dòng `U3 · Verdict giải thích được · 7/7 loại · — · usability test` vào bảng Phần 1 | ✅ đã có ở `nfrplan.md` Phần 1 |
| **Bảng 6.2 nói về WA quá lỏng** | Bản đó viết *"(nếu đề cho phép) input/expected/actual của test đó"* — cách diễn đạt này mở đường cho rò rỉ testdata | Thay bằng tham chiếu tới `feedback_level` (FR-PROB-07) và mâu thuẫn #1 của tài liệu này | ✅ `nfrplan.md` 6.2 nay dẫn `feedback_level` và ghi rõ *"nội dung testcase ẩn không bao giờ rời khỏi worker"* |

Ngoài ra lưu ý ký hiệu: **M1–M4 trong `nfrplan.md` là mã chỉ số Maintainability**, còn **M1–M6 trong plan gốc là mốc dự án**. Hai hệ trùng ký tự. Trong tài liệu này, mã NFR Maintainability được viết là `M4-nfr` để tránh nhầm.
