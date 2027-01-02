package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnDanhKhongConDauVetIT extends HttpIT {

    private static final String EMAIL = "nguoi-xin-xoa@rieng.test";
    private static final String EMAIL_NGUOI_KHAC = "nguoi-khac@rieng.test";
    private static final String BI_MAT = "bi-mat-hai-lop-cu";

    @Test
    @DisplayName("★ FR-AUTH-07 · ẩn danh hoá xong: quét MỌI bảng, không còn email hay bí mật hai lớp của người ấy")
    void khong_con_o_bang_nao() {
        guiTho("POST", "/api/v1/auth/register", """
                {"handle":"xin-xoa","email":"%s","displayName":"Người xin xoá","password":"%s"}
                """.formatted(EMAIL, MAT_KHAU_DEV), "Content-Type", "application/json");
        assertThat(login(EMAIL, MAT_KHAU_DEV).getStatusCode().value()).isEqualTo(200);
        assertThat(login(" Nguoi-Xin-Xoa@Rieng.test\t", "sai-mat-khau").getStatusCode().value()).isEqualTo(401);
        assertThat(login(EMAIL_NGUOI_KHAC, "sai-mat-khau").getStatusCode().value()).isEqualTo(401);
        long id = jdbc.sql("SELECT id FROM users WHERE handle = 'xin-xoa'").query(Long.class).single();
        jdbc.sql("""
                INSERT INTO user_two_factor (user_id, secret_enc, enabled, confirmed_at)
                VALUES (:id, :biMat, TRUE, now())
                """).param("id", id).param("biMat", BI_MAT).update();
        jdbc.sql("INSERT INTO user_scratch_code (user_id, code_hash) VALUES (:id, :biMat)")
                .param("id", id).param("biMat", BI_MAT).update();
        assertThat(bangChua(EMAIL)).as("trước khi xoá phải thấy, không thì ca này không đo gì")
                .contains("users", "login_attempts");
        assertThat(bangChua(BI_MAT)).contains("user_two_factor", "user_scratch_code");

        assertThat(guiTho("POST", "/api/v1/admin/users/" + id + "/anonymize", null,
                "Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN)).statusCode()).isEqualTo(204);

        assertThat(bangChua(EMAIL)).isEmpty();
        assertThat(bangChua(BI_MAT)).isEmpty();
        assertThat(bangChua(EMAIL_NGUOI_KHAC)).as("lượt thử của người khác giữ nguyên")
                .containsExactly("login_attempts");
        assertThat(jdbc.sql("""
                SELECT (password_hash IS NULL) || ' ' || (email IS NULL) || ' ' || status || ' ' || display_name
                  FROM users WHERE id = :id
                """).param("id", id).query(String.class).single())
                .isEqualTo("true true ANONYMIZED [đã xoá #" + id + "]");
    }

    @Test
    @DisplayName("★ QT-14 · người vừa bị ẩn danh còn token dùng được, sửa hồ sơ → 401, và tên thật không quay lại")
    void khong_viet_lai_duoc_ten() {
        assertThat(guiTho("POST", "/api/v1/admin/users/" + USER_ID + "/anonymize", null,
                "Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN)).statusCode()).isEqualTo(204);

        var sua = guiTho("PATCH", "/api/v1/me", "{\"displayName\":\"Tên thật của tôi\"}",
                "Authorization", bearerDev(), "Content-Type", "application/json");

        assertThat(sua.statusCode()).isEqualTo(401);
        assertThat(sua.body()).contains("auth.token_het_han");
        assertThat(jdbc.sql("SELECT display_name FROM users WHERE id = :id").param("id", USER_ID)
                .query(String.class).single()).isEqualTo("[đã xoá #" + USER_ID + "]");
    }

    private List<String> bangChua(String chuoi) {
        return jdbc.sql("""
                SELECT c.relname FROM pg_class c
                 WHERE c.relnamespace = 'public'::regnamespace AND c.relkind = 'r'
                   AND strpos(lower(CAST(table_to_xml(c.oid::regclass, FALSE, FALSE, '') AS text)), :chuoi) > 0
                 ORDER BY 1
                """).param("chuoi", chuoi).query(String.class).list();
    }
}
