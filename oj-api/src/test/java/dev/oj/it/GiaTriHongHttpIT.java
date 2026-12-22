package dev.oj.it;

import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;

class GiaTriHongHttpIT extends HttpIT {

    private static final String NUL = "a\\u0000b";

    @Test
    @DisplayName("★ ký tự NUL trong thân hoặc trên đường dẫn → 400, kể cả khi người gọi chưa đăng nhập")
    void ky_tu_nul() {
        String dev = bearer(USER_ID, "dev", Role.USER);

        la400(gui(HttpMethod.POST, "/api/v1/auth/login", null,
                "{\"dinhDanh\":\"" + NUL + "\",\"password\":\"matkhau-bat-ky\"}"), "request.invalid");
        la400(gui(HttpMethod.POST, "/api/v1/auth/register", null,
                "{\"handle\":\"nguoi-nul\",\"email\":\"nul@oj.test\",\"displayName\":\"" + NUL
                        + "\",\"password\":\"matkhau-bat-ky\"}"), "request.invalid");
        la400(gui(HttpMethod.GET, "/api/v1/problems?tag=a%00b", null, null), "request.invalid");
        la400(gui(HttpMethod.POST, "/api/v1/submissions", dev,
                "{\"problemId\":" + PROBLEM_ID + ",\"languageCode\":\"cpp20\",\"source\":\"" + NUL
                        + "\"}"), "request.invalid");
    }

    @Test
    @DisplayName("★ số hoặc thời điểm vượt khoảng Postgres lưu được → 400")
    void ngoai_khoang() {
        la400(gui(HttpMethod.GET, "/api/v1/submissions?languageId=2147483647",
                bearer(USER_ID, "dev", Role.USER), null), "request.invalid");
        la400(gui(HttpMethod.GET, "/api/v1/admin/audit-log?tu=%2B999999999-12-31T23:59:59Z",
                bearer(ADMIN_ID, "admin", Role.ADMIN), null), "request.invalid");
    }

    @Test
    @DisplayName("★ NH-05 · thân bài nộp hỏng → 400, không ghi gì và không tiêu lượt 10 giây của người nộp")
    void than_bai_nop_hong() {
        String dev = bearer(USER_ID, "dev", Role.USER);
        String nop = "/api/v1/submissions";

        la400(gui(HttpMethod.POST, nop, dev, "{\"problemId\":1,\"languageCode\":"),
                "request.malformed");
        la400(gui(HttpMethod.POST, nop, dev,
                "{\"problemId\":\"abc\",\"languageCode\":\"cpp20\",\"source\":\"x\"}"),
                "request.malformed");
        for (String than : new String[]{
                "{\"problemId\":0,\"languageCode\":\"cpp20\",\"source\":\"x\"}",
                "{\"problemId\":1,\"languageCode\":\"\",\"source\":\"x\"}",
                "{\"problemId\":1,\"languageCode\":\"cpp20\",\"source\":\"\"}",
                "{\"problemId\":1}"}) {
            la400(gui(HttpMethod.POST, nop, dev, than), "request.invalid");
        }
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single())
                .isZero();

        assertThat(goi(gui(HttpMethod.POST, nop, dev,
                "{\"problemId\":1,\"languageCode\":\"cpp20\",\"source\":\"int main(){}\"}"))
                .getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    @DisplayName("★ LS-06 · lọc lịch sử theo verdict không tồn tại → 400, không 500")
    void loc_theo_verdict_la() {
        la400(gui(HttpMethod.GET, "/api/v1/submissions?verdict=XYZ",
                bearer(USER_ID, "dev", Role.USER), null), "request.invalid_parameter");
    }

    @Test
    @DisplayName("★ soạn đề với lựa chọn lạ hoặc thiếu hẳn phần đề → 400, không 500")
    void soan_de_lua_chon_la() {
        for (String truong : new String[]{"checkerType", "scoringMode", "feedbackLevel"}) {
            for (String giaTri : new String[]{"KHONG_CO", ""}) {
                la400(gui(HttpMethod.POST, "/api/v1/problems", null,
                        "{\"code\":\"HONG\",\"" + truong + "\":\"" + giaTri + "\"}"),
                        "problem.lua_chon_khong_hop_le");
            }
        }
        la400(gui(HttpMethod.POST, "/api/v1/contests/1/problems/new", null, "{}"), "request.invalid");
        la400(gui(HttpMethod.POST, "/api/v1/contests/1/problems/new", null, "{\"de\":null}"),
                "request.invalid");
    }

    private RestClient.RequestHeadersSpec<?> gui(HttpMethod phuongThuc, String duongDan, String token,
                                                 String thanJson) {
        var spec = http.method(phuongThuc).uri(URI.create("http://localhost:" + port + duongDan));
        if (token != null) {
            spec.header("Authorization", token);
        }
        return thanJson == null ? spec : spec.contentType(MediaType.APPLICATION_JSON).body(thanJson);
    }

    private void la400(RestClient.RequestHeadersSpec<?> spec, String ma) {
        var res = goi(spec);
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody()).containsEntry("code", ma);
    }
}
