# 028 · Đổi ảnh MinIO sang Silo (pgsty/silo)

**Bối cảnh.** `docker-compose.yml` và `MinioTestdataStoreIT` ghim
`quay.io/minio/minio:RELEASE.2024-10-13T13-34-11Z@sha256:9535594a…`. Đo 2026-12-22: cả
`quay.io/minio/minio` lẫn `docker.io/minio/minio` trả 401 cho mọi tag — MinIO đã gỡ ảnh công
khai (IBM xác nhận) và đóng kho mã tháng 4/2026. Máy Mac host chỉ còn chạy nhờ ảnh đã kéo sẵn;
mất nó (đổi máy, đặt lại Docker, dọn ảnh lúc container tắt) là không dựng lại được kho, tức
không có testdata để chấm. Bản đang ghim còn dính 11 CVE không được vá, trong đó
CVE-2026-40344 / CVE-2026-41145 cho ghi đè đối tượng chỉ cần biết **tên** khoá truy cập (mặc
định `ojminio`), mà rà soát N1 đo được container worker chạm tới cổng 9000. Worker so lại mã
băm khi tải nên hậu quả là bài chấm hỏng, không phải chấm sai — nhưng vẫn là mất công bằng.

**Quyết định.** Đổi cả hai chỗ ghim sang
`docker.io/pgsty/silo:RELEASE.2026-12-16T00-00-00Z@sha256:e4c99e23…`. Silo là nhánh cộng đồng
của MinIO (AGPL-3.0, Pigsty / Vonng), phạm vi chỉ vá lỗi và lỗ hổng. Giữ nguyên tên service
`minio`, volume `minio-data`, cổng 9000/9001, các biến `MINIO_*`, healthcheck `mc ready local`,
và dạng khoá đối tượng — nên `MinioTestdataStore`, `scripts/sao-luu-testdata.sh` và API không
đổi một dòng.

**Lý do.** Silo đọc thẳng volume `xl-single` cũ, không phải export/import từng đối tượng; có cả
arm64 (Mac) lẫn amd64 (CI, máy dev); ảnh chứa sẵn `sh` + `mc` nên script sao lưu dùng lại
nguyên. Đã vá cả 11 CVE. Dựng từ mã MinIO gốc không giải quyết được vì bản mã mở cuối cùng
cũng không có bản vá hai lỗ ghi đè; thay bằng máy chủ S3 khác thì phải chuyển toàn bộ testdata
và viết lại script sao lưu.

**Hệ quả chấp nhận.**
- **Một người duy trì chính**, và ảnh trên Docker Hub cũng có thể biến mất như MinIO — nên ghim
  cả phiên bản lẫn digest, và lưu ảnh ra file khi deploy ([`chuyen-sang-silo.md`](../chuyen-sang-silo.md)).
- Quay lại ảnh MinIO cũ đòi trả cả bản sao volume chụp lúc MinIO đã dừng, vì Silo có thể ghi
  metadata mới vào `.minio.sys` sau khi đổi.
- CI vẫn bỏ 4 ca `minio-that` (`-DexcludedGroups=minio-that`) — ngoài phạm vi thay đổi này; nay
  ảnh đã kéo lại được nên máy có ảnh Silo chạy được cả 4 ca.
