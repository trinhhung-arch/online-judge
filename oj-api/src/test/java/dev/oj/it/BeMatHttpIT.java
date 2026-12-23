package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BeMatHttpIT extends HttpIT {

    private static final List<String> TIEU_DE_BAT_BUOC = List.of("Content-Security-Policy",
            "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy", "Permissions-Policy");

    private static final List<String> TIEU_DE_CAM = List.of("Server", "X-Powered-By", "X-AspNet-Version",
            "Set-Cookie", "X-Application-Context", "X-Debug", "Access-Control-Allow-Origin");

    @Test
    @DisplayName("★ BM-50 · MỌI loại phản hồi (200, 202, 400, 401, 403, 404, 405, 413, 415, 429, luồng SSE, tệp tĩnh, cửa nội bộ) đều mang đủ năm header bảo mật, không lộ tên máy chủ, không đặt cookie")
    void moi_phan_hoi_du_header() throws Exception {
        String dev = bearerDev();
        String json = "application/json";
        String nop = "{\"problemId\":1,\"languageCode\":\"cpp20\",\"source\":\"x\"}";
        Map<String, HttpResponse<String>> cac = new LinkedHashMap<>();
        cac.put("200 trang chủ", guiTho("GET", "/", null));
        cac.put("200 script", guiTho("GET", "/js/api.js", null));
        cac.put("200 api công khai", guiTho("GET", "/api/v1/status", null));
        cac.put("200 OPTIONS", guiTho("OPTIONS", "/api/v1/status", null));
        cac.put("202 nộp bài", guiTho("POST", "/api/v1/submissions", nop, "Authorization", dev, "Content-Type", json));
        cac.put("429 nộp dồn", guiTho("POST", "/api/v1/submissions", nop, "Authorization", dev, "Content-Type", json));
        cac.put("400 thân hỏng", guiTho("POST", "/api/v1/auth/login", "{", "Content-Type", json));
        cac.put("401 chưa đăng nhập", guiTho("GET", "/api/v1/me", null));
        cac.put("401 token bịa", guiTho("GET", "/api/v1/me", null, "Authorization", "Bearer a.b.c"));
        cac.put("403 thiếu quyền", guiTho("GET", "/api/v1/admin/users", null, "Authorization", dev));
        cac.put("404 tệp", guiTho("GET", "/khong-co.html", null));
        cac.put("404 api", guiTho("GET", "/api/v1/khong-co", null));
        cac.put("405 sai phương thức", guiTho("DELETE", "/api/v1/status", null));
        cac.put("413 thân quá lớn", guiTho("POST", "/api/v1/auth/login", "a".repeat(3 << 20), "Content-Type", json));
        cac.put("415 sai kiểu", guiTho("POST", "/api/v1/auth/login", "<a/>", "Content-Type", "application/xml"));
        cac.put("401 cửa nội bộ", guiTho("POST", "/internal/judge/claim", "{}", "Content-Type", json));
        cac.put("404 cửa nội bộ qua tunnel", guiTho("POST", "/internal/judge/claim", "{}", "CF-Ray", "1"));

        cac.forEach((ten, res) -> {
            assertThat(res.statusCode()).as(ten).isEqualTo(Integer.parseInt(ten.substring(0, 3)));
            duHeader(ten, res.headers());
        });
        long bai = jdbc.sql("SELECT id FROM submissions").query(Long.class).single();
        duHeader("luồng SSE", headerCuaLuong(bai, dev));
    }

    private HttpHeaders headerCuaLuong(long bai, String token) throws Exception {
        var res = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port
                        + "/api/v1/submissions/" + bai + "/stream")).header("Authorization", token).build(),
                HttpResponse.BodyHandlers.ofInputStream());
        res.body().close();
        assertThat(res.statusCode()).isEqualTo(200);
        return res.headers();
    }

    private static void duHeader(String ten, HttpHeaders h) {
        assertThat(TIEU_DE_BAT_BUOC).as(ten).allMatch(t -> h.allValues(t).size() == 1);
        assertThat(TIEU_DE_CAM).as(ten).noneMatch(t -> h.firstValue(t).isPresent());
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-51 · tệp và cửa không bao giờ được mở ra ngoài (cấu hình, migration, .env, .git, actuator, tài liệu API, bảng điều khiển) → 404, kể cả với ADMIN")
    @ValueSource(strings = {"/application.yml", "/application-dev.yml", "/application.properties", "/logback-spring.xml",
            "/db/migration/V1__nen_tang_users_languages_hosts.sql", "/db/dev-seed/", "/prompts/", "/static/index.html",
            "/BOOT-INF/classes/application.yml", "/dev/oj/OjApiApplication.class",
            "/.env", "/.git/config", "/.git/HEAD", "/docker-compose.yml", "/pom.xml", "/CLAUDE.md", "/js/", "/js", "/vendor/",
            "/css/", "/actuator", "/actuator/health", "/actuator/env", "/actuator/heapdump", "/actuator/prometheus",
            "/actuator/loggers", "/actuator/configprops", "/actuator/mappings", "/h2-console", "/swagger-ui.html",
            "/swagger-ui/index.html", "/v3/api-docs", "/graphql", "/graphiql", "/jolokia", "/console", "/admin", "/debug",
            "/backup.sql", "/dump.rdb", "/phpmyadmin/", "/server-status", "/manager/html", "/api/v1", "/api/v1/", "/api"})
    void tep_va_cua_khong_mo(String duong) {
        for (String token : new String[]{"", bearer(ADMIN_ID, "admin", Role.ADMIN)}) {
            var res = guiTho("GET", duong, null, "Authorization", token.isEmpty() ? "Bearer x.y.z" : token);

            assertThat(res.statusCode()).as(duong).isEqualTo(404);
            assertThat(res.body()).as(duong).contains("\"code\":\"resource.not_found\"");
        }
    }

    @Test
    @DisplayName("★ BM-51 · /META-INF, /WEB-INF (Tomcat tự chặn) và /error gọi thẳng kèm trace=true → JSON trơn, không vết stack, không thông điệp, không nội dung tệp")
    void loi_mac_dinh_khong_lo_gi() {
        for (String duong : List.of("/META-INF/MANIFEST.MF", "/WEB-INF/web.xml",
                "/error?trace=true&message=true&errors=true&exception=true", "/error")) {
            var res = guiTho("GET", duong, null, "Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN));

            assertThat(res.statusCode()).as(duong).isIn(404, 500);
            assertThat(res.body()).as(duong).startsWith("{").doesNotContain("Manifest-Version", "<web-app",
                    "\"trace\"", "\"message\"", "\"exception\"", "\"errors\"");
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-52 · thoát khỏi thư mục tĩnh bằng .., %2e, %2f, %5c, ..;, mã hoá hai lần, UTF-8 thừa → 4xx, không ra nội dung tệp nào")
    @ValueSource(strings = {"/../application.yml", "/js/../../application.yml", "/js/%2e%2e/%2e%2e/application.yml",
            "/js/..%2f..%2fapplication.yml", "/js/..%5c..%5capplication.yml", "/js/..;/..;/application.yml",
            "/js/%252e%252e/%252e%252e/application.yml", "/js/%c0%ae%c0%ae/application.yml",
            "/js/....//....//application.yml", "/vendor/../../application.yml", "//application.yml",
            "/js//..//..//application.yml", "/file:/etc/passwd", "/classpath:application.yml",
            "/js/api.js/../../application.yml", "/js/api.js%00.html", "/%2e%2e%2f%2e%2e%2f%2e%2e%2fetc/passwd",
            "/js/..%c0%af..%c0%afapplication.yml", "/js/%uff0e%uff0e/application.yml"})
    void khong_thoat_khoi_thu_muc_tinh(String duong) throws Exception {
        String res = guiSocket("GET " + duong + " HTTP/1.1");

        assertThat(res).as(duong).startsWith("HTTP/1.1 4");
        assertThat(res).as(duong).doesNotContain("jwt-secret", "datasource", "root:", "OJ_");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-53 · yêu cầu bị chính Tomcat từ chối (trước mọi bộ lọc của ta) → trang lỗi không khoe tên, phiên bản máy chủ hay vết stack")
    @ValueSource(strings = {"GET /%2F HTTP/1.1", "GET /%zz HTTP/1.1", "GET /a\\b HTTP/1.1", "GET /<script> HTTP/1.1",
            "GET /a|b HTTP/1.1", "GET / HTTP/9.9", "GET /", "KHONG CO PHUONG THUC", "GET http://ke-tan-cong.test/ HTTP/1.1",
            "TRACE / HTTP/1.1", "CONNECT ke-tan-cong.test:443 HTTP/1.1", "PROPFIND / HTTP/1.1", "DEBUG / HTTP/1.1"})
    void loi_o_tang_tomcat(String dongDau) throws Exception {
        assertThat(guiSocket(dongDau)).as(dongDau)
                .doesNotContainIgnoringCase("tomcat").doesNotContainIgnoringCase("coyote")
                .doesNotContain("java.lang", "org.apache", "\tat ", "MOC-TRACE-41c2");
    }

    @Test
    @DisplayName("★ BM-54 · trình duyệt mở thẳng một đường API hỏng (Accept: text/html) → vẫn là JSON có mã, không trang lỗi HTML, không chép lại đường dẫn")
    void loi_khong_bao_gio_la_html() {
        String moc = "%3Cimg%20src=x%20onerror=alert(1)%3E";
        for (String duong : List.of("/api/v1/" + moc, "/api/v1/problems/" + moc, "/api/v1/contests/" + moc,
                "/api/v1/submissions/" + moc, "/api/v1/problems?size=" + moc, "/" + moc,
                "/api/v1/problems?cursor=" + moc, "/api/v1/auth/captcha/" + moc)) {
            var res = guiTho("GET", duong, null, "Accept", "text/html,application/xhtml+xml",
                    "Authorization", bearerDev());

            assertThat(res.statusCode()).as(duong).isBetween(400, 499);
            assertThat(res.headers().firstValue("Content-Type")).as(duong).hasValue("application/json");
            assertThat(res.body()).as(duong).startsWith("{\"code\":").doesNotContain("<img", "onerror", "\tat ");
        }
    }

    @Test
    @DisplayName("★ BM-55 · ghi đè phương thức (X-HTTP-Method-Override, _method) → bị bỏ qua: POST không biến thành DELETE")
    void khong_ghi_de_phuong_thuc() {
        String setter = bearer(SETTER_ID, "setter", Role.SETTER);
        for (String ten : List.of("X-HTTP-Method-Override", "X-HTTP-Method", "X-Method-Override")) {
            assertThat(guiTho("POST", "/api/v1/problems/1", "{}", "Authorization", setter, ten, "DELETE",
                    "Content-Type", "application/json").statusCode()).as(ten).isEqualTo(405);
        }
        assertThat(guiTho("POST", "/api/v1/problems/1", "_method=DELETE", "Authorization", setter,
                "Content-Type", "application/x-www-form-urlencoded").statusCode()).isEqualTo(405);
        assertThat(jdbc.sql("SELECT status FROM problems WHERE id = 1").query(String.class).single())
                .isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("BM-55 · X-Forwarded-Host, X-Original-URL, X-Rewrite-URL do người lạ gửi → không đổi đường đi, không được chép vào phản hồi")
    void header_dinh_tuyen_gia() {
        var res = guiTho("GET", "/api/v1/status", null, "X-Forwarded-Host", "ke-tan-cong.test",
                "X-Forwarded-Proto", "gopher", "Forwarded", "host=ke-tan-cong.test",
                "X-Original-URL", "/api/v1/admin/users", "X-Rewrite-URL", "/internal/judge/claim");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"").doesNotContain("ke-tan-cong", "gopher", "handle");
        assertThat(res.headers().map().toString()).doesNotContain("ke-tan-cong");
    }

    private String guiSocket(String dongDau) throws Exception {
        try (var s = new java.net.Socket("localhost", port)) {
            s.setSoTimeout(10_000);
            s.getOutputStream().write((dongDau + "\r\nHost: localhost\r\nX-Moc: MOC-TRACE-41c2\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.ISO_8859_1));
            return new String(s.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
