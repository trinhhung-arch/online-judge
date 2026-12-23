package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class TiemSqlHttpIT extends HttpIT {

    private static final List<String> CAU_TIEM = List.of(
            "'", "\"", "\\", "' OR '1'='1", "1 OR 1=1", "1) OR (1=1", "x' OR 1=1 --", "'; DROP TABLE users; --",
            "1; SELECT pg_sleep(20)", "' || pg_sleep(20) || '", "1) UNION SELECT pg_sleep(20) --",
            "' UNION SELECT password_hash FROM users --", "' AND 1=CAST((SELECT password_hash FROM users LIMIT 1) AS int) --",
            "$1", ":tim", "?", "$$x$$", "{ts '2020-01-01'}", "%", "/* */");

    private static final List<String> CUA_GET = List.of(
            "/api/v1/problems?tag=", "/api/v1/problems?cursor=", "/api/v1/problems?daGiai=", "/api/v1/problems?size=",
            "/api/v1/problems/", "/api/v1/contests?cursor=", "/api/v1/contests?size=", "/api/v1/contests/",
            "/api/v1/submissions?cursor=", "/api/v1/submissions?limit=", "/api/v1/submissions?problemId=",
            "/api/v1/submissions?verdict=", "/api/v1/submissions?languageId=", "/api/v1/submissions/",
            "/api/v1/jobs?cursor=", "/api/v1/jobs?size=", "/api/v1/jobs/", "/api/v1/problems/1/testdata?version=",
            "/api/v1/admin/users?tim=", "/api/v1/admin/users?cursor=", "/api/v1/admin/users?size=",
            "/api/v1/admin/audit-log?actorId=", "/api/v1/admin/audit-log?action=", "/api/v1/admin/audit-log?tu=",
            "/api/v1/admin/audit-log?den=", "/api/v1/admin/audit-log?cursor=", "/api/v1/admin/audit-log?size=");

    private static final Pattern LO_CSDL = Pattern.compile(
            "(?i)postgres|psql|sqlstate|syntax error|bad sql|jdbc|relation \"|column \"|\\$2a\\$12\\$");

    @Test
    @DisplayName("★ BM-46 · 20 câu tiêm × 27 tham số GET, bằng quyền cao nhất → không 500, không chờ pg_sleep, không câu lỗi CSDL, không bảng nào mất")
    void tham_so_get() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        int bang = soBang();
        for (String cua : CUA_GET) {
            quenGioiHanApi();
            for (String cau : CAU_TIEM) {
                an_toan(cua + cau, guiTho("GET", cua + URLEncoder.encode(cau, StandardCharsets.UTF_8)
                        .replace("+", "%20"), null, "Authorization", admin));
            }
        }
        assertThat(soBang()).isEqualTo(bang);
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single()).isEqualTo(3);
    }

    @Test
    @DisplayName("★ BM-46 · câu tiêm luôn-đúng ở ô tìm người dùng và ô thẻ của đề → danh sách rỗng, không phải toàn bộ bảng")
    void cau_luon_dung_khong_mo_bang() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        for (String cau : List.of("' OR '1'='1", "x' OR 1=1 --", "%", "%%", "_", "\\", "\\%", "' OR handle LIKE '%")) {
            String ma = URLEncoder.encode(cau, StandardCharsets.UTF_8).replace("+", "%20");
            for (String cua : List.of("/api/v1/admin/users?tim=", "/api/v1/problems?tag=")) {
                var res = guiTho("GET", cua + ma, null, "Authorization", admin);

                assertThat(res.statusCode()).as(cua + cau).isEqualTo(200);
                assertThat(res.body()).as(cua + cau).contains("\"items\":[]");
            }
        }
    }

    @Test
    @DisplayName("★ BM-47 · 20 câu tiêm vào mọi trường chữ của thân JSON (đăng nhập, đăng ký, hồ sơ, nộp bài, soạn đề, tạo kỳ thi) → không 500, không chờ pg_sleep")
    void truong_than_json() {
        String setter = bearer(SETTER_ID, "setter", Role.SETTER);
        int bang = soBang();
        for (String cau : CAU_TIEM) {
            quenGioiHanApi();
            String c = cau.replace("\\", "\\\\").replace("\"", "\\\"");
            for (String[] g : new String[][]{
                    {"POST", "/api/v1/auth/login", "{\"dinhDanh\":\"%s\",\"password\":\"" + MAT_KHAU_DEV + "\"}"},
                    {"POST", "/api/v1/auth/refresh", "{\"refreshToken\":\"%s\"}"},
                    {"POST", "/api/v1/auth/logout", "{\"refreshToken\":\"%s\"}"},
                    {"POST", "/api/v1/auth/register", "{\"handle\":\"%s\",\"email\":\"a@b.co\",\"displayName\":\"t\",\"password\":\"" + MAT_KHAU_DEV + "\"}"},
                    {"POST", "/api/v1/auth/register", "{\"handle\":\"tiem-sql\",\"email\":\"%s\",\"displayName\":\"t\",\"password\":\"" + MAT_KHAU_DEV + "\"}"},
                    {"PATCH", "/api/v1/me", "{\"displayName\":\"%s\"}"},
                    {"POST", "/api/v1/submissions", "{\"problemId\":1,\"languageCode\":\"%s\",\"source\":\"x\"}"},
                    {"POST", "/api/v1/problems", "{\"code\":\"%s\",\"title\":\"t\",\"statementMd\":\"x\"}"},
                    {"POST", "/api/v1/problems", "{\"code\":\"TIEM-SQL\",\"title\":\"%s\",\"statementMd\":\"%1$s\"}"},
                    {"POST", "/api/v1/contests", "{\"slug\":\"%s\",\"title\":\"t\",\"format\":\"ICPC\",\"startsAt\":\"2030-01-01T00:00:00Z\",\"endsAt\":\"2030-01-01T02:00:00Z\"}"},
                    {"POST", "/api/v1/contests/1/problems", "{\"problemId\":1,\"label\":\"%s\",\"points\":100}"}}) {
                an_toan(g[1] + " " + cau, guiTho(g[0], g[1], g[2].formatted(c),
                        "Content-Type", "application/json", "Authorization", setter));
                jdbc.sql("DELETE FROM login_lockouts").update();
                jdbc.sql("DELETE FROM login_attempts").update();
            }
            jdbc.sql("DELETE FROM problems WHERE id > 1").update();
        }
        assertThat(soBang()).isEqualTo(bang);
        assertThat(jdbc.sql("""
                SELECT handle || ' ' || role || ' ' || status FROM users ORDER BY id
                """).query(String.class).list()).containsExactly(
                "dev USER ACTIVE", "setter SETTER ACTIVE", "admin ADMIN ACTIVE");
    }

    private static void an_toan(String ca, HttpResponse<String> res) {
        assertThat(res.statusCode()).as("%s → %s", ca, res.body()).isLessThan(500).isNotEqualTo(429);
        assertThat(LO_CSDL.matcher(res.body()).find()).as("%s → %s", ca, res.body()).isFalse();
    }

    private void quenGioiHanApi() {
        redis.delete(redis.keys("oj:ratelimit:*"));
    }

    private int soBang() {
        return jdbc.sql("SELECT count(*) FROM information_schema.tables WHERE table_schema = 'public'")
                .query(Integer.class).single();
    }
}
