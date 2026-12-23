package dev.oj.it;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.read.ListAppender;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.JwtService;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BaoMatHttpIT extends HttpIT {

    private static final String KE_XAU = "https://ke-xau.example";

    private final ListAppender<ILoggingEvent> nghe = new ListAppender<>();

    @org.springframework.beans.factory.annotation.Autowired
    AppProperties app;

    @org.springframework.beans.factory.annotation.Value("${oj.request-body-max}")
    org.springframework.util.unit.DataSize tranThan;

    @BeforeEach
    void ganTai() {
        nghe.start();
        goc().addAppender(nghe);
    }

    @AfterEach
    void goTai() {
        goc().detachAppender(nghe);
    }

    @Test
    @DisplayName("★ BM-1 · languageCode chứa xuống dòng + một dòng log tự bịa → 400, và không dòng log nào bị tách đôi")
    void ma_ngon_ngu_khong_chen_duoc_dong_log() {
        String giaMao = "cpp20\n00:00:00.000 ERROR [no-trace] dev.oj.GIA_MAO : admin da xoa het bai nop";

        var res = goi(http.post().uri("/api/v1/submissions")
                .header("Authorization", "Bearer " + tokenCua("dev"))
                .body(Map.of("problemId", PROBLEM_ID, "languageCode", giaMao,
                        "source", "int main(){}")));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody()).as("bị chặn ở cửa nhận request, trước khi tới use-case")
                .containsEntry("code", "request.invalid")
                .extractingByKey("details").asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsKey("languageCode");
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single())
                .isZero();
        assertThat(nghe.list).isNotEmpty().allSatisfy(e -> assertThat(dongLog(e))
                .as("mỗi sự kiện log phải ra đúng MỘT dòng — dòng thứ hai là dòng người lạ viết")
                .containsOnlyOnce("\n")
                .doesNotContain("\nGIA_MAO", "\n00:00:00.000"));
    }

    @Test
    @DisplayName("★ BM-1 · gốc rễ: mọi thông điệp có xuống dòng đều bị ép thành một dòng — kể cả từ chỗ chưa ai nghĩ tới")
    void mau_log_ep_moi_thong_diep_thanh_mot_dong() {
        LoggerFactory.getLogger("dev.oj.thu").warn("trước\r\n12:00:00.000 ERROR [x] gia : sau\rcuối");

        assertThat(nghe.list).singleElement().satisfies(e -> assertThat(dongLog(e))
                .containsOnlyOnce("\n")
                .endsWith("trước ⏎ 12:00:00.000 ERROR [x] gia : sau ⏎ cuối" + System.lineSeparator()));
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-69 · ký tự điều khiển giấu trong URL (ESC xoá màn hình, NEL, U+2028) → không ký tự nào sống tới dòng log mà người trực mở bằng terminal")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"/%1B%5B2J%1B%5B1;1Hgia", "/a%C2%85gia", "/a%E2%80%A8gia"})
    void url_khong_dua_ky_tu_dieu_khien_vao_log(String duong) {
        assertThat(guiTho("GET", duong, null, "Authorization", bearerDev()).statusCode()).isBetween(400, 499);

        assertThat(nghe.list).allSatisfy(e -> assertThat(dongLog(e).stripTrailing())
                .doesNotContainPattern("[\\p{Cntrl}\\x{85}\\x{2028}\\x{2029}]"));
    }

    @Test
    @DisplayName("★ BM-8 · đăng ký kèm \"role\":\"ADMIN\" và các trường lạ → tài khoản vẫn là USER, ACTIVE")
    void dang_ky_khong_tu_gan_vai_tro() {
        String matKhau = "mk-" + java.util.UUID.randomUUID();
        var dangKy = goi(http.post().uri("/api/v1/auth/register")
                .body(Map.of("handle", "tu-phong-admin", "email", "tu-phong@oj.test",
                        "displayName", "Tự phong", "password", matKhau,
                        "role", "ADMIN", "status", "ACTIVE", "emailVerifiedAt", "2026-01-01T00:00:00Z",
                        "id", 1)));
        assertThat(dangKy.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        assertThat(jdbc.sql("""
                SELECT role || ' ' || status || ' ' || (email_verified_at IS NULL) || ' ' || (id <> 1)
                  FROM users WHERE handle = 'tu-phong-admin'
                """).query(String.class).single()).isEqualTo("USER ACTIVE true true");
        assertThat(login("tu-phong-admin", matKhau).getBody())
                .containsEntry("role", "USER");
    }

    @Test
    @DisplayName("★ BM-6 · trang lạ gọi API bằng trình duyệt của người dùng: không có header CORS nào cho phép đọc kết quả")
    void khong_mo_cors_cho_nguon_la() {
        var tienKiem = http.method(HttpMethod.OPTIONS).uri("/api/v1/submissions")
                .header("Origin", KE_XAU)
                .header("Access-Control-Request-Method", "POST")
                .header("Access-Control-Request-Headers", "authorization, content-type")
                .exchange((req, r) -> r.getHeaders(), false);
        var thatSu = http.get().uri("/api/v1/me")
                .header("Origin", KE_XAU)
                .header("Authorization", "Bearer " + tokenCua("dev"))
                .exchange((req, r) -> r.getHeaders(), false);

        for (var headers : List.of(tienKiem, thatSu)) {
            assertThat(headers.getFirst("Access-Control-Allow-Origin"))
                    .as("thêm cấu hình CORS là việc phải quyết có chủ ý").isNull();
            assertThat(headers.getFirst("Access-Control-Allow-Credentials")).isNull();
        }
    }

    @Test
    @DisplayName("★ BM-9 · thân JSON 8 MB khai Content-Length → 413 trước khi đọc một byte; thân chunked vượt trần → 413 khi chạm trần")
    void than_json_qua_lon_bi_chan_som() throws Exception {
        int tran = (int) tranThan.toBytes();
        var coDoDai = gui(HttpRequest.BodyPublishers.ofByteArray(thanNopBai(8 << 20)));
        byte[] chunked = thanNopBai(tran + (64 << 10));
        var khongDoDai = gui(HttpRequest.BodyPublishers.ofInputStream(() ->
                new java.io.ByteArrayInputStream(chunked)));

        for (var res : List.of(coDoDai, khongDoDai)) {
            assertThat(res.statusCode()).as("thân: %s", res.body()).isEqualTo(413);
            assertThat(res.body()).contains("\"code\":\"request.body_too_large\"");
        }
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single())
                .isZero();
    }

    @Test
    @DisplayName("BM-9 · thân dưới trần vẫn tới được use-case — mã nguồn 70 KB nhận đúng lỗi 64 KB, không phải 413")
    void than_duoi_tran_van_toi_use_case() throws Exception {
        var res = gui(HttpRequest.BodyPublishers.ofByteArray(thanNopBai(70 << 10)));

        assertThat(res.statusCode()).isEqualTo(400);
        assertThat(res.body()).contains("submission.source_too_large");
    }

    @Test
    @DisplayName("★ gói tải lên quá trần: USER → 413, khách → 401 ở mọi đường, trước khi ghi một byte xuống đĩa; khai hay không khai độ dài đều vậy")
    void goi_tai_len_lon_chi_danh_cho_nguoi_ra_de() throws Exception {
        byte[] goi = goiTaiLen((int) tranThan.toBytes() + (64 << 10));
        for (String token : new String[]{null, bearerDev()}) {
            for (String duong : List.of("/api/v1/problems/1/testdata", "/api/v1/submissions", "/")) {
                for (var than : List.of(HttpRequest.BodyPublishers.ofByteArray(goi),
                        HttpRequest.BodyPublishers.ofInputStream(
                                () -> new java.io.ByteArrayInputStream(goi)))) {
                    var res = gui(duong, token, "Multipart/Form-Data; boundary=x", than);

                    assertThat(res.statusCode()).as("%s · token %s · dài %d", duong,
                            token == null ? "không" : "USER", than.contentLength())
                            .isEqualTo(token == null ? 401 : 413);
                    assertThat(res.body()).contains(token == null
                            ? "\"code\":\"auth.chua_dang_nhap\"" : "\"code\":\"request.body_too_large\"");
                }
            }
        }
    }

    @Test
    @DisplayName("★ người ra đề vẫn nạp được gói lớn hơn trần chung — gói tới được use-case")
    void nguoi_ra_de_nap_duoc_goi_lon() throws Exception {
        var res = gui("/api/v1/problems/999999/testdata", bearer(SETTER_ID, "setter", Role.SETTER),
                "multipart/form-data; boundary=x", HttpRequest.BodyPublishers.ofByteArray(
                        goiTaiLen((int) tranThan.toBytes() + (64 << 10))));

        assertThat(res.statusCode()).as("thân: %s", res.body()).isEqualTo(404);
        assertThat(res.body()).as("404 của use-case, không phải của bộ lọc hay của Spring")
                .contains("\"code\":\"problem.");
    }

    @Test
    @DisplayName("★ người ra đề nạp gói lớn đúng lúc phiên hết hạn → 401 token_het_han để trang tự làm mới rồi gửi lại, không phải 413")
    void goi_lon_voi_phien_het_han_van_la_401() throws Exception {
        String hetHan = "Bearer " + new JwtService(app, Clock.offset(Clock.systemUTC(), Duration.ofHours(-1)))
                .phat(new CurrentUser(SETTER_ID, "setter", Role.SETTER));

        var res = gui("/api/v1/problems/1/testdata", hetHan, "multipart/form-data; boundary=x",
                HttpRequest.BodyPublishers.ofByteArray(
                        goiTaiLen((int) tranThan.toBytes() + (64 << 10))));

        assertThat(res.statusCode()).as("thân: %s", res.body()).isEqualTo(401);
        assertThat(res.body()).contains("\"code\":\"auth.token_het_han\"");
    }

    @Test
    @DisplayName("★ yêu cầu sai của người gọi trả đúng 4xx và một dòng WARN — không 500, không vết stack ở mức ERROR")
    void yeu_cau_sai_tra_dung_4xx() throws Exception {
        var trong = HttpRequest.BodyPublishers.ofString("<a/>");

        assertThat(gui("/api/v1/auth/login", null, "application/xml", trong).statusCode())
                .isEqualTo(415);
        assertThat(gui("/api/v1/status", null, "application/json", trong).statusCode())
                .isEqualTo(405);
        assertThat(gui("/index.html", null, "application/json", trong).statusCode())
                .isEqualTo(405);
        assertThat(gui("/api/v1/problems/1/testdata", bearer(SETTER_ID, "setter", Role.SETTER),
                "multipart/form-data", trong).statusCode()).as("thiếu boundary").isEqualTo(400);
        assertThat(nghe.list).filteredOn(e -> e.getLoggerName().endsWith("GlobalExceptionHandler"))
                .hasSize(4).allMatch(e -> e.getLevel() == Level.WARN && e.getThrowableProxy() == null);
    }

    private HttpResponse<String> gui(HttpRequest.BodyPublisher noiDung) throws Exception {
        return gui("/api/v1/submissions", "Bearer " + tokenCua("dev"), "application/json", noiDung);
    }

    private HttpResponse<String> gui(String duong, String token, String loai,
                                     HttpRequest.BodyPublisher noiDung) throws Exception {
        var yeuCau = HttpRequest.newBuilder(URI.create("http://localhost:" + port + duong))
                .header("Content-Type", loai).POST(noiDung);
        if (token != null) {
            yeuCau.header("Authorization", token);
        }
        return HttpClient.newHttpClient().send(yeuCau.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static byte[] goiTaiLen(int soByte) {
        return ("--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"goi.zip\"\r\n\r\n"
                + "a".repeat(soByte) + "\r\n--x--\r\n").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] thanNopBai(int soByteNguon) {
        return ("{\"problemId\":1,\"languageCode\":\"cpp20\",\"source\":\""
                + "a".repeat(soByteNguon) + "\"}").getBytes(StandardCharsets.UTF_8);
    }

    private static Logger goc() {
        return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    @SuppressWarnings("unchecked")
    private static String dongLog(ILoggingEvent e) {
        var console = (ConsoleAppender<ILoggingEvent>) goc().getAppender("CONSOLE");
        assertThat(console).as("logback-spring.xml phải có appender CONSOLE").isNotNull();
        return new String(console.getEncoder().encode(e), StandardCharsets.UTF_8);
    }
}
