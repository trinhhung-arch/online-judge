package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class MatQuyenAdminHttpIT extends HttpIT {

    private static final String DUNG_ADMIN_KHAC = "/api/v1/admin/users/" + USER_ID + "/role";

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            bị hạ vai trò  | /role      | {"vaiTro":"USER"}
            bị vô hiệu hoá | /active    | {"hoatDong":false}
            bị ẩn danh hoá | /anonymize | {}
            """)
    @DisplayName("★ BM-120 · ADMIN vừa mất quyền mà token còn hạn → 401 ngay ở request kế tiếp, không kịp dựng một ADMIN khác")
    void mat_quyen_la_mat_ngay(String viec, String duong, String than) {
        jdbc.sql("UPDATE users SET role = 'ADMIN' WHERE id = :id").param("id", SETTER_ID).update();
        jdbc.sql("""
                INSERT INTO user_two_factor (user_id, secret_enc, enabled, confirmed_at)
                VALUES (:id, 'fixture-khong-can-giai-ma', TRUE, now())
                """).param("id", SETTER_ID).update();
        String token = bearer(SETTER_ID, "setter", Role.ADMIN);
        assertThat(gui("GET", "/api/v1/admin/users", token, null)).as("trước đó token này còn quyền").startsWith("200 ");

        assertThat(gui("POST", "/api/v1/admin/users/" + SETTER_ID + duong,
                bearer(ADMIN_ID, "admin", Role.ADMIN), than)).startsWith("204 ");

        assertThat(gui("POST", DUNG_ADMIN_KHAC, token, "{\"vaiTro\":\"ADMIN\"}"))
                .startsWith("401 ").contains("auth.token_het_han");
        assertThat(jdbc.sql("SELECT role FROM users WHERE id = :id").param("id", USER_ID)
                .query(String.class).single()).isEqualTo("USER");
    }

    private String gui(String phuongThuc, String duong, String token, String than) {
        var res = guiTho(phuongThuc, duong, than, "Authorization", token, "Content-Type", "application/json");
        return res.statusCode() + " " + res.body();
    }
}
