package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KenhTokenHttpIT extends HttpIT {

    private static final String JSON = "application/json";

    @Test
    @DisplayName("★ BM-56 · token chỉ được nhận ở header Authorization: đặt ở query, cookie, header khác → vẫn là khách")
    void token_o_cho_khac() {
        String token = bearerDev().substring("Bearer ".length());
        for (String ten : List.of("access_token", "token", "accessToken", "jwt", "Authorization", "bearer")) {
            laKhach("query " + ten, "/api/v1/me?" + ten + "=" + token);
            laKhach("cookie " + ten, "/api/v1/me", "Cookie", ten + "=" + token);
        }
        for (String ten : List.of("X-Access-Token", "X-Auth-Token", "Proxy-Authorization", "X-Authorization",
                "X-User-Id", "X-Forwarded-User", "X-Internal-Secret")) {
            laKhach("header " + ten, "/api/v1/me", ten, "X-User-Id".equals(ten) ? "3" : "Bearer " + token);
        }
    }

    @ParameterizedTest(name = "[{index}] ''{0}''")
    @DisplayName("★ BM-56 · tiền tố không đúng nguyên văn 'Bearer ' → không nhận")
    @ValueSource(strings = {"bearer ", "BEARER ", "Bearer", "Bearer\t", "Token ", "JWT ", "Basic ", "", "Bearer Bearer "})
    void tien_to_la(String tienTo) {
        String token = bearerDev().substring("Bearer ".length());
        var res = guiTho("GET", "/api/v1/me", null, "Authorization", tienTo + token);

        assertThat(res.statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("★ BM-56 · hai header Authorization trong một request → không ai được lên quyền nhờ header thứ hai")
    void hai_header_authorization() {
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);

        var res = guiTho("GET", "/api/v1/admin/users", null, "Authorization", bearerDev(), "Authorization", admin);

        assertThat(res.statusCode()).isEqualTo(403);
        assertThat(guiTho("GET", "/api/v1/me", null, "Authorization", "Bearer rac", "Authorization", admin)
                .statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("★ BM-57 · refresh token không dùng được làm access token, và access token không dùng được để làm mới phiên")
    void hai_loai_token_khong_lan_nhau() {
        var phien = login("dev", MAT_KHAU_DEV).getBody();

        assertThat(guiTho("GET", "/api/v1/me", null, "Authorization", "Bearer " + phien.get("refreshToken"))
                .statusCode()).isEqualTo(401);
        assertThat(guiTho("POST", "/api/v1/auth/refresh", "{\"refreshToken\":\"" + phien.get("accessToken") + "\"}",
                "Content-Type", JSON).body()).contains("identity.phien_khong_hop_le");
    }

    @Test
    @DisplayName("★ BM-57 · băm của refresh token (thứ nằm trong CSDL và bản sao lưu) không dùng được thay cho token")
    void bam_trong_csdl_khong_dung_lam_token() {
        login("dev", MAT_KHAU_DEV);
        String bam = jdbc.sql("SELECT token_sha256 FROM refresh_tokens").query(String.class).single();

        var res = guiTho("POST", "/api/v1/auth/refresh", "{\"refreshToken\":\"" + bam + "\"}", "Content-Type", JSON);

        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(jdbc.sql("SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL")
                .query(Integer.class).single()).as("đoán bừa không được làm chết phiên thật").isEqualTo(1);
    }

    @Test
    @DisplayName("★ BM-57 · đăng xuất bằng token của người khác chỉ thu hồi đúng phiên ấy; token bịa không chạm phiên nào")
    void dang_xuat_khong_lan_sang_phien_khac() {
        String cuaDev = (String) login("dev", MAT_KHAU_DEV).getBody().get("refreshToken");
        String cuaSetter = (String) login("setter", MAT_KHAU_DEV).getBody().get("refreshToken");

        guiTho("POST", "/api/v1/auth/logout", "{\"refreshToken\":\"" + cuaDev + "x\"}", "Content-Type", JSON);
        assertThat(soPhienSong()).isEqualTo(2);
        guiTho("POST", "/api/v1/auth/logout", "{\"refreshToken\":\"" + cuaDev + "\"}", "Content-Type", JSON);
        assertThat(soPhienSong()).isEqualTo(1);
        assertThat(guiTho("POST", "/api/v1/auth/refresh", "{\"refreshToken\":\"" + cuaSetter + "\"}",
                "Content-Type", JSON).statusCode()).isEqualTo(200);
    }

    @Test
    @DisplayName("★ BM-58 · thêm trường lạ vào thân (role, id, userId, status, verdict, ownerId…) ở hồ sơ, nộp bài, soạn đề, sửa đề, tạo kỳ thi → server không dùng tới")
    void khong_gan_thua_truong() {
        String setter = bearer(SETTER_ID, "setter", Role.SETTER);
        guiTho("PATCH", "/api/v1/me", """
                {"displayName":"Tên mới","role":"ADMIN","status":"DISABLED","id":3,"handle":"admin",
                 "email":"chiem@oj.test","emailVerifiedAt":"2026-01-01T00:00:00Z","passwordHash":"x"}
                """, "Authorization", bearerDev(), "Content-Type", JSON);
        assertThat(mot("""
                SELECT handle || ' ' || email || ' ' || role || ' ' || status || ' ' || (email_verified_at IS NULL)
                  FROM users WHERE id = 1
                """)).isEqualTo("dev dev@oj.test USER ACTIVE true");
        assertThat(mot("SELECT role || ' ' || display_name FROM users WHERE id = 3")).isEqualTo("ADMIN Quản trị viên");

        guiTho("POST", "/api/v1/submissions", """
                {"problemId":1,"languageCode":"cpp20","source":"x","userId":3,"id":777,"status":"DONE",
                 "verdict":"AC","score":100,"contestId":1,"createdAt":"2020-01-01T00:00:00Z"}
                """, "Authorization", bearerDev(), "Content-Type", JSON);
        assertThat(mot("""
                SELECT user_id || ' ' || status || ' ' || (verdict IS NULL) || ' ' || (contest_id IS NULL)
                       || ' ' || (id <> 777) || ' ' || (created_at > now() - interval '1 hour') FROM submissions
                """)).isEqualTo("1 QUEUED true true true true");

        guiTho("POST", "/api/v1/problems", """
                {"code":"GAN-THUA","title":"t","statementMd":"x","ownerId":3,"id":999,"status":"PUBLISHED",
                 "currentTestdataVersion":1,"publishedAt":"2020-01-01T00:00:00Z"}
                """, "Authorization", setter, "Content-Type", JSON);
        assertThat(mot("""
                SELECT owner_id || ' ' || status || ' ' || (id <> 999) || ' ' || (published_at IS NULL)
                  FROM problems WHERE code = 'GAN-THUA'
                """)).isEqualTo("2 DRAFT true true");

        guiTho("PUT", "/api/v1/problems/1", """
                {"code":"A-PLUS-B","title":"t","statementMd":"x","ownerId":1,"status":"RETIRED","id":2}
                """, "Authorization", setter, "Content-Type", JSON);
        assertThat(mot("SELECT owner_id || ' ' || status FROM problems WHERE id = 1")).isEqualTo("2 PUBLISHED");

        guiTho("POST", "/api/v1/contests", """
                {"slug":"gan-thua","title":"t","format":"ICPC","startsAt":"2030-01-01T00:00:00Z",
                 "endsAt":"2030-01-01T02:00:00Z","createdBy":3,"id":999,"unfrozenAt":"2020-01-01T00:00:00Z"}
                """, "Authorization", setter, "Content-Type", JSON);
        assertThat(mot("""
                SELECT created_by || ' ' || (id <> 999) || ' ' || (unfrozen_at IS NULL)
                  FROM contests WHERE slug = 'gan-thua'
                """)).isEqualTo("2 true true");
    }

    @Test
    @DisplayName("★ BM-59 · đăng ký thi hộ: gửi userId của người khác trong thân → chỉ chính người gọi được đăng ký")
    void khong_dang_ky_thi_ho() {
        long kyThi = jdbc.sql("""
                INSERT INTO contests (slug, title, format, starts_at, ends_at, created_by)
                VALUES ('thi-ho', 't', 'ICPC', now() + interval '1 day', now() + interval '2 days', 2) RETURNING id
                """).query(Long.class).single();

        guiTho("POST", "/api/v1/contests/" + kyThi + "/register?userId=3", "{\"userId\":3}",
                "Authorization", bearerDev(), "Content-Type", JSON);

        assertThat(jdbc.sql("SELECT user_id FROM contest_registrations").query(Long.class).list())
                .containsExactly(USER_ID);
    }

    private void laKhach(String ca, String duong, String... tieuDe) {
        var res = guiTho("GET", duong, null, tieuDe);
        assertThat(res.statusCode()).as(ca).isEqualTo(401);
        assertThat(res.body()).as(ca).contains("auth.chua_dang_nhap");
    }

    private String mot(String sql) {
        return jdbc.sql(sql).query(String.class).single();
    }

    private int soPhienSong() {
        return jdbc.sql("SELECT count(*) FROM refresh_tokens WHERE revoked_at IS NULL").query(Integer.class).single();
    }
}
