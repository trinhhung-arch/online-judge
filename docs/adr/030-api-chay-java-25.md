# 030 · API chạy trên Java 25, mã vẫn biên dịch ở mức 21

**Bối cảnh.** `build-order.md` bước 0.2 đòi bật luồng ảo cho `oj-api`. Trên Java 21, luồng ảo chờ
mạng bên trong `synchronized` vẫn giữ luồng hệ điều hành của nó. Tomcat và JavaMail đều có chỗ chờ
như vậy, nên bật luồng ảo trên Java 21 gần như không được lợi gì.

**Quyết định.** `oj-api` chạy bằng Java 25 trên máy Mac (`scripts/khoi-dong-api.sh`) và trong
`ci.yml`. `java.version` trong `pom.xml` giữ 21.

**Lý do.** Từ Java 24 (JEP 491), chờ trong `synchronized` không còn giữ luồng hệ điều hành; 25 là
bản LTS đầu tiên có thay đổi ấy, và Spring Boot 4.2 hỗ trợ tới Java 27. Không phải đổi dòng mã nào.
Tăng `jdk.virtualThreadScheduler.maxPoolSize` trên Java 21 chỉ dời giới hạn đi chỗ khác. Mức biên
dịch ở lại 21 vì `oj-worker` dùng chung `oj-contract` và chạy trong ảnh Temurin 21.

**Hệ quả chấp nhận.**
- Máy Mac phải có `openjdk@25` **trước** khi deploy. Thiếu thì `khoi-dong-api.sh` dừng ngay, trước
  khi đổi bất cứ thứ gì.
- `./mvnw verify` cần JDK 24 trở lên: `KetNoiChamHttpIT` đỏ trên Java 21.
- Worker, `infra/isolate/` và `sandbox-attack.yml` ở lại Java 21.
- Lùi về Java 21 thì tắt luôn luồng ảo, vì trên 21 thư gửi chậm giữ chân các request khác: đặt
  `SPRING_THREADS_VIRTUAL_ENABLED=false` trong `.env`, trả lại dòng `JAVA=` trong script rồi chạy
  `doi-jar`. Đừng gỡ `openjdk@21` khỏi máy Mac cho tới khi bản mới chạy ổn.
