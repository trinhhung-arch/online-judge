package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ThanJsonDocHaiHttpIT extends HttpIT {

    private HttpResponse<String> gui(String phuongThuc, String duong, String token, String than) {
        return token == null ? guiTho(phuongThuc, duong, than, "Content-Type", "application/json")
                : guiTho(phuongThuc, duong, than, "Content-Type", "application/json", "Authorization", token);
    }

    @ParameterizedTest(name = "[{index}] lồng bằng {0}")
    @DisplayName("★ BM-60 · JSON lồng 300 000 tầng gửi vào cửa công khai → 400 ngay, không tràn ngăn xếp, không 500")
    @ValueSource(strings = {"[", "{\"a\":", "{\"dinhDanh\":[", "[{\"a\":["})
    void long_sau(String mo) {
        for (String duong : List.of("/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh")) {
            var res = gui("POST", duong, null, mo.repeat(300_000 / mo.length()));

            assertThat(res.statusCode()).as(duong).isEqualTo(400);
            assertThat(res.body()).contains("request.malformed");
        }
    }

    @Test
    @DisplayName("★ BM-60 · số một triệu chữ số, số mũ khổng lồ, số ngoài khoảng long → 400, không treo CPU")
    void so_khong_lo() {
        String nop = "{\"problemId\":%s,\"languageCode\":\"cpp20\",\"source\":\"x\"}";
        for (String so : List.of("9".repeat(1_000_000), "1e999999999", "-1e999999999", "9223372036854775808",
                "NaN", "Infinity", "0x1", "01", "\"1e5\"")) {
            var res = gui("POST", "/api/v1/submissions", bearerDev(), nop.formatted(so));

            assertThat(res.statusCode()).as(so.substring(0, Math.min(20, so.length()))).isEqualTo(400);
        }
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single()).isZero();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-61 · sai số epsilon viết bằng số mũ cực lớn hoặc cực nhỏ → trả lời ngay bằng 4xx, không khai triển thành hàng tỉ chữ số")
    @ValueSource(strings = {"1e999999999", "1e-999999999", "1e-100000", "0", "-1", "1e2147483647"})
    void epsilon_mu_khong_lo(String epsilon) {
        var res = gui("POST", "/api/v1/problems", bearer(SETTER_ID, "setter", Role.SETTER), """
                {"code":"EPS","title":"t","statementMd":"x","checkerType":"float","checkerEpsilon":%s}
                """.formatted(epsilon));

        assertThat(res.statusCode()).as(res.body()).isBetween(400, 499);
    }

    @Test
    @DisplayName("★ BM-62 · nửa ký tự Unicode (surrogate lẻ), ký tự vô hình, emoji ở mọi trường chữ → không bao giờ 500")
    void unicode_hong() {
        String setter = bearer(SETTER_ID, "setter", Role.SETTER);
        for (String kyTu : List.of("\\ud800", "\\udfff", "\\ud83d", "\\ufeff", "\\uffff", "\\u202e", "\\ud83d\\ude00")) {
            for (var res : List.of(
                    gui("PATCH", "/api/v1/me", bearerDev(), "{\"displayName\":\"a%sb\"}".formatted(kyTu)),
                    gui("POST", "/api/v1/auth/login", null,
                            "{\"dinhDanh\":\"a%sb\",\"password\":\"%1$s%s\"}".formatted(kyTu, MAT_KHAU_DEV)),
                    gui("POST", "/api/v1/problems", setter,
                            "{\"code\":\"UNI\",\"title\":\"%s\",\"statementMd\":\"%1$s\"}".formatted(kyTu)),
                    gui("POST", "/api/v1/submissions", bearerDev(),
                            "{\"problemId\":1,\"languageCode\":\"cpp20\",\"source\":\"%s\"}".formatted(kyTu)))) {
                assertThat(res.statusCode()).as("%s %s → %s", kyTu, res.uri().getPath(), res.body())
                        .isLessThan(500).isNotEqualTo(429);
            }
            quenLuotNopVuaRoi(USER_ID);
            jdbc.sql("DELETE FROM judge_queue").update();
            jdbc.sql("DELETE FROM login_attempts").update();
            jdbc.sql("DELETE FROM problems WHERE id > 1").update();
        }
    }

    @Test
    @DisplayName("★ BM-63 · tên đăng nhập dài 1,9 MB → 401 như mọi tên sai khác, và nhật ký đăng nhập chỉ giữ 64 ký tự")
    void dinh_danh_khong_lo() {
        var res = gui("POST", "/api/v1/auth/login", null,
                "{\"dinhDanh\":\"%s\",\"password\":\"%s\"}".formatted("a".repeat(1_900_000), MAT_KHAU_DEV));

        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(res.body()).contains("identity.sai_thong_tin");
        assertThat(jdbc.sql("SELECT max(length(handle_tried)) FROM login_attempts").query(Integer.class).single())
                .isEqualTo(64);
    }

    @Test
    @DisplayName("★ BM-63 · mật khẩu dài 1,9 MB ở ô đăng nhập → 401, không phải băm cả 1,9 MB hay 500")
    void mat_khau_khong_lo() {
        var res = gui("POST", "/api/v1/auth/login", null,
                "{\"dinhDanh\":\"dev\",\"password\":\"%s\"}".formatted("a".repeat(1_900_000)));

        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(res.body()).contains("identity.sai_thong_tin");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-64 · CF-Connecting-IP lạ đi tới tận câu SQL (IPv4 bọc trong IPv6, địa chỉ rỗng, địa chỉ quảng bá) → đăng nhập sai vẫn là 401, không 500")
    @ValueSource(strings = {"::ffff:203.0.113.7", "::", "0.0.0.0", "255.255.255.255",
            "2001:db8::1", "1:2:3:4:5:6:1.2.3.4"})
    void ip_la_toi_sql(String ip) {
        var res = guiTho("POST", "/api/v1/auth/login", "{\"dinhDanh\":\"khong-co\",\"password\":\"%s\"}".formatted(MAT_KHAU_DEV),
                "Content-Type", "application/json", "CF-Connecting-IP", ip);

        assertThat(res.statusCode()).as(res.body()).isEqualTo(401);
        assertThat(jdbc.sql("SELECT count(*) FROM login_attempts WHERE NOT succeeded").query(Integer.class).single())
                .as("lần thử phải được đếm, dù IP viết kiểu nào").isEqualTo(1);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @DisplayName("★ BM-95 · công tắc hệ thống nhận thân rỗng, sai kiểu hoặc không phải một đối tượng → 400, công tắc giữ nguyên: một lời gọi hỏng của ADMIN không được tắt nhận bài giữa kỳ thi")
    @ValueSource(strings = {"{\"bat\":\"co\"}", "null", "[]", ""})
    void cong_tac_than_hong(String than) {
        var res = gui("POST", "/api/v1/admin/settings/submissions.accepting", bearer(ADMIN_ID, "admin", Role.ADMIN), than);

        assertThat(congTac.bat(dev.oj.platform.settings.SystemSettings.NHAN_BAI_NOP, true)).as("vẫn nhận bài").isTrue();
        assertThat(res.statusCode()).isEqualTo(400);
    }

    @Test
    @DisplayName("★ BM-65 · cùng một khoá xuất hiện hai lần trong thân → server chỉ dùng MỘT giá trị, và nó đi qua đủ mọi phép kiểm")
    void khoa_trung() {
        var res = gui("POST", "/api/v1/submissions", bearerDev(), """
                {"problemId":999999,"problemId":1,"languageCode":"cpp20","languageCode":"CPP; rm -rf","source":"x"}
                """);

        assertThat(res.statusCode()).isEqualTo(400);
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single()).isZero();
    }
}
