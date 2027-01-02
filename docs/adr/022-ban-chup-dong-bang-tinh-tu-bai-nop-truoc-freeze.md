# 022 · Bản chụp đóng băng tính lại từ bài nộp trước `freeze_at`, đánh dấu đã chụp bằng một cột

**Bối cảnh.** `FreezeStandingsScheduler` (nhịp 5 giây) chép bảng thật sang bảng đóng băng **lúc
chụp**, nên kết quả của bài nộp sau `freeze_at` mà kịp chấm và vào bảng trước nhịp chụp thì lọt
vào bản chụp (DB-05). "Đã chụp" được suy ra từ việc bảng đóng băng có dòng: bảng còn trống lúc
`freeze_at` bị chụp lại mỗi nhịp, tới khi bài sau giờ đóng băng làm bảng có dòng (DB-06).

**Quyết định.** Cột mới `contests.frozen_captured_at` (V18; dữ liệu cũ lấy từ `captured_at`) là
dấu đã chụp, ghi trong cùng transaction với bản chụp. Bản chụp không chép bảng thật nữa: nó đọc
mọi bài đã chấm của kỳ thi, chỉ áp các bài có `created_at < freeze_at`, bằng đúng
`ContestFormat.apDung` mà bảng thật dùng, rồi ghi tổng và từng đề.

**Lý do.** Lọc theo giờ nộp là định nghĩa của đóng băng; chụp sớm hay muộn vài giây không còn
đổi kết quả. Cấm bộ cập nhật áp bài sau `freeze_at` cho tới lúc chụp thì rẻ hơn, nhưng vẫn sót:
`id` không tăng đúng theo `created_at` khi hai bài nộp sát nhau, và bài đã chấm mà bảng thật
chưa kịp áp thì vắng khỏi bản chụp.

**Hệ quả chấp nhận.** Mỗi kỳ thi có đóng băng tốn một lượt quét bài đã chấm lúc chụp (cỡ một lượt
đối soát). Bài nộp trước `freeze_at` nhưng chưa có verdict lúc chụp vẫn không có trong bản chụp,
như trước. Bản chụp chỉ gồm người có bài nộp trước giờ đóng băng.

**Bổ sung 2027-01-01 — nộp trước `freeze_at` mà chấm xong sau lúc chụp thì được chụp bù.** Hệ quả trên
không còn được chấp nhận: người nộp sát giờ hiện "đạt 0, chờ 0" với mọi người tới tận lúc công bố, trông
như bài bị mất; mà ẩn rồi hiện lại một bài khác của họ thì bài ấy lại tự hiện ra (027).
- Ghi xong một lô vào bảng thật, `StandingsUpdater` chụp lại dòng của đúng những người có bài trong lô
  được nộp trước `freeze_at` và chấm xong sau `frozen_captured_at`. Phép tính vẫn lọc theo giờ nộp, nên
  kết quả của bài nộp sau giờ đóng băng không lọt vào bản chụp.
- Giờ chấm đóng dấu trước khi giao dịch ghi xong, nên mốc so sánh lùi một `standings-grace`. Chụp thừa
  chỉ ra lại đúng dòng cũ.
- Không chụp lại mọi người trong lô: dựng lại bảng đi qua toàn bộ bài của kỳ thi. Đo với 1.000 người,
  6.000 bài thì cách ấy làm dựng lại một kỳ thi chưa công bố mất 48 giây, kỳ thi đã công bố chỉ 10 giây.
- Bài trước giờ đóng băng được chấm lại, rồi bảng được dựng lại trước khi công bố, thì bản chụp cũng
  theo verdict mới.
