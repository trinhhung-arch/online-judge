package dev.oj.it;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KyThiDauVaoHongHttpIT extends HttpIT {

    private static final String KY_THI = "/api/v1/contests";

    @Autowired ContestRepository contests;

    private final Instant mai = Instant.now().plus(Duration.ofDays(1));

    private ResponseEntity<Map<String, Object>> gui(HttpMethod phuongThuc, String duongDan,
                                                    String than) {
        var spec = http.method(phuongThuc).uri(URI.create("http://localhost:" + port + duongDan))
                .header("Authorization", bearer(SETTER_ID, "setter", Role.SETTER));
        return goi(than == null ? spec
                : spec.contentType(MediaType.APPLICATION_JSON).body(than));
    }

    private void tuChoi(HttpMethod phuongThuc, String duongDan, String than, HttpStatus trangThai,
                        String ma) {
        var res = gui(phuongThuc, duongDan, than);
        assertThat(res.getStatusCode()).as("%s %s", duongDan, than).isEqualTo(trangThai);
        assertThat(res.getBody()).as("%s %s", duongDan, than).containsEntry("code", ma);
    }

    private String kyThiMoi(String tieuDe, String batDau, String ketThuc, String phutPhat) {
        return """
                {"slug": "dau-vao-hong", "title": "%s", "format": "ICPC", "startsAt": "%s",
                 "endsAt": "%s", "penaltyMinutes": %s}
                """.formatted(tieuDe, batDau, ketThuc, phutPhat);
    }

    private long kyThi() {
        return contests.tao(new ContestRepository.ContestMoi("dau-vao-" + System.nanoTime(),
                "Thi thử", "ICPC", mai, mai.plus(Duration.ofHours(3)), null, 20, true, true,
                SETTER_ID));
    }

    @Test
    @DisplayName("★ AT-22 · thân tạo kỳ thi hỏng: năm quá xa, giờ thiếu múi giờ, số tràn, ký tự NUL trong tiêu đề, thiếu hết trường, sai kiểu, rỗng → 400 có mã, không 500, không có kỳ thi hay audit nào")
    void at22_than_tao_ky_thi_hong() {
        String batDau = mai.toString();
        String ketThuc = mai.plus(Duration.ofHours(3)).toString();

        tuChoi(HttpMethod.POST, KY_THI, kyThiMoi("Thi thử", "+294277-01-01T00:00:00Z",
                "+294277-01-01T03:00:00Z", "20"), HttpStatus.BAD_REQUEST, "request.invalid");
        tuChoi(HttpMethod.POST, KY_THI, kyThiMoi("Thi thử", "2030-01-01T10:00", ketThuc, "20"),
                HttpStatus.BAD_REQUEST, "request.malformed");
        tuChoi(HttpMethod.POST, KY_THI, kyThiMoi("Thi thử", batDau, ketThuc, "99999999999"),
                HttpStatus.BAD_REQUEST, "request.malformed");
        tuChoi(HttpMethod.POST, KY_THI, kyThiMoi("Thi \\u0000 thử", batDau, ketThuc, "20"),
                HttpStatus.BAD_REQUEST, "request.invalid");
        tuChoi(HttpMethod.POST, KY_THI, "{}", HttpStatus.BAD_REQUEST,
                "contest.slug_khong_hop_le");
        for (String than : List.of("[]", "null", "", "{\"slug\":")) {
            tuChoi(HttpMethod.POST, KY_THI, than, HttpStatus.BAD_REQUEST, "request.malformed");
        }

        assertThat(jdbc.sql("SELECT count(*) FROM contests").query(Integer.class).single())
                .isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'CONTEST_CREATED'")
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("★ AT-23 · thân gắn đề hỏng: thiếu hay null problemId, điểm tràn số → 400; id đề âm → 400 như đề không có thật; bỏ trống điểm → 204 và đề mang 100 điểm")
    void at23_than_gan_de_hong() {
        long id = kyThi();
        String ganDe = KY_THI + "/" + id + "/problems";

        for (String than : List.of("{}", "{\"problemId\": null, \"label\": \"A\"}",
                "{\"problemId\": 1, \"label\": \"A\", \"points\": 2147483648}")) {
            tuChoi(HttpMethod.POST, ganDe, than, HttpStatus.BAD_REQUEST, "request.malformed");
        }
        tuChoi(HttpMethod.POST, ganDe, "{\"problemId\": -1, \"label\": \"A\"}",
                HttpStatus.BAD_REQUEST, "contest.de_khong_ton_tai");
        assertThat(contests.deCua(id)).isEmpty();

        assertThat(gui(HttpMethod.POST, ganDe, "{\"problemId\": 1, \"label\": \"A\"}")
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(contests.deCua(id)).singleElement()
                .satisfies(de -> assertThat(de.points()).isEqualTo(100));
    }

    @Test
    @DisplayName("★ DK-10 · id kỳ thi là chữ hay tràn số → 400; id không có thật → 404 contest.khong_tim_thay — ở đăng ký, bảng xếp hạng, gắn đề và gỡ đề")
    void dk10_id_ky_thi_hong() {
        String de = "{\"problemId\": 1, \"label\": \"A\"}";
        for (String id : List.of("abc", "99999999999999999999")) {
            String goc = KY_THI + "/" + id;
            tuChoi(HttpMethod.POST, goc + "/register", null, HttpStatus.BAD_REQUEST,
                    "request.invalid_parameter");
            tuChoi(HttpMethod.GET, goc + "/standings", null, HttpStatus.BAD_REQUEST,
                    "request.invalid_parameter");
            tuChoi(HttpMethod.POST, goc + "/problems", de, HttpStatus.BAD_REQUEST,
                    "request.invalid_parameter");
            tuChoi(HttpMethod.DELETE, goc + "/problems/1", null, HttpStatus.BAD_REQUEST,
                    "request.invalid_parameter");
        }
        for (String id : List.of("999999", "-1")) {
            String goc = KY_THI + "/" + id;
            tuChoi(HttpMethod.POST, goc + "/register", null, HttpStatus.NOT_FOUND,
                    "contest.khong_tim_thay");
            tuChoi(HttpMethod.GET, goc + "/standings", null, HttpStatus.NOT_FOUND,
                    "contest.khong_tim_thay");
            tuChoi(HttpMethod.POST, goc + "/problems", de, HttpStatus.NOT_FOUND,
                    "contest.khong_tim_thay");
            tuChoi(HttpMethod.DELETE, goc + "/problems/1", null, HttpStatus.NOT_FOUND,
                    "contest.khong_tim_thay");
        }
    }

    @Test
    @DisplayName("★ KG-13 · lịch thi qua HTTP: con trỏ rác, con trỏ âm hay tràn số, size âm → 200 chứ không 500; size là chữ → 400")
    void kg13_tham_so_lich_thi() {
        kyThi();
        for (String truyVan : List.of("?cursor=abc&size=-5", "?cursor=-1",
                "?cursor=99999999999999999999", "?size=1000")) {
            assertThat(gui(HttpMethod.GET, KY_THI + truyVan, null).getStatusCode()).as(truyVan)
                    .isEqualTo(HttpStatus.OK);
        }
        tuChoi(HttpMethod.GET, KY_THI + "?size=abc", null, HttpStatus.BAD_REQUEST,
                "request.invalid_parameter");
    }

    @Test
    @DisplayName("★ KG-12 · mở trang kỳ thi bằng mã viết HOA hay viết thường → cùng một kỳ thi; mã lạ → 404 contest.khong_tim_thay")
    void kg12_ma_ky_thi_khong_phan_biet_hoa_thuong() {
        contests.tao(new ContestRepository.ContestMoi("thi-chinh-thuc", "Thi chính thức", "ICPC",
                mai, mai.plus(Duration.ofHours(3)), null, 20, true, true, SETTER_ID));

        for (String ma : List.of("thi-chinh-thuc", "THI-CHINH-THUC", "Thi-Chinh-Thuc")) {
            var res = gui(HttpMethod.GET, KY_THI + "/" + ma, null);
            assertThat(res.getStatusCode()).as(ma).isEqualTo(HttpStatus.OK);
            assertThat(res.getBody()).as(ma).containsEntry("slug", "thi-chinh-thuc");
        }
        tuChoi(HttpMethod.GET, KY_THI + "/khong-co", null, HttpStatus.NOT_FOUND,
                "contest.khong_tim_thay");
    }
}
