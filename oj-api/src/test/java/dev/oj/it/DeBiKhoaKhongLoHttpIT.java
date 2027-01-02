package dev.oj.it;

import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;

class DeBiKhoaKhongLoHttpIT extends HttpIT {

    private static final String MA_DE = "A-PLUS-B";
    private static final long KHONG_CO = 999_999L;
    private static final String KHACH = null;

    @Autowired ContestRepository contests;
    @Autowired ContestAuthoringRepository soanKyThi;

    private String trangKyThi;

    private long kyThiSapMo(boolean batBuocDangKy, long chu) {
        Instant batDau = Instant.now().plus(Duration.ofHours(1));
        String slug = "khong-lo-" + System.nanoTime();
        trangKyThi = "/api/v1/contests/" + slug;
        long id = contests.tao(new ContestRepository.ContestMoi(slug, "Thi thử", "ICPC", batDau,
                batDau.plus(Duration.ofHours(3)), null, 20, batBuocDangKy, true, chu));
        soanKyThi.themDe(id, PROBLEM_ID, "A", 100, ADMIN_ID, true);
        return id;
    }

    private void toiGioThi(long contestId) {
        jdbc.sql("UPDATE contests SET starts_at = now() - interval '1 hour' WHERE id = :id")
                .param("id", contestId).update();
    }

    private String setterMoi(String handle) {
        return bearer(nguoi(handle), handle, Role.SETTER);
    }

    private long nguoi(String handle) {
        return jdbc.sql("""
                INSERT INTO users (handle, email, display_name) VALUES (:h, :email, :h)
                RETURNING id
                """).param("h", handle).param("email", handle + "@oj.test")
                .query(Long.class).single();
    }

    private ResponseEntity<Map<String, Object>> gui(HttpMethod phuongThuc, String duongDan,
                                                    String token, Object than) {
        var spec = http.method(phuongThuc).uri(duongDan);
        if (token != null) {
            spec.header("Authorization", token);
        }
        return goi(than == null ? spec : spec.body(than));
    }

    private ResponseEntity<Map<String, Object>> xem(String duongDan, String token) {
        return gui(HttpMethod.GET, duongDan, token, null);
    }

    private ResponseEntity<Map<String, Object>> nop(long problemId, String token) {
        return gui(HttpMethod.POST, "/api/v1/submissions", token, Map.of("problemId", problemId,
                "languageCode", "cpp20", "source", "int main(){}"));
    }

    private void nhuDeKhongCoThat(String ai, String token) {
        giongNhau("xem đề, " + ai, xem("/api/v1/problems/" + MA_DE, token),
                xem("/api/v1/problems/KHONG-CO", token));
        for (String duoi : List.of("/edit", "/testdata")) {
            giongNhau(duoi + ", " + ai, xem("/api/v1/problems/" + PROBLEM_ID + duoi, token),
                    xem("/api/v1/problems/" + KHONG_CO + duoi, token));
        }
        giongNhau("nộp bài, " + ai, nop(PROBLEM_ID, token), nop(KHONG_CO, token));
        assertThat(xem("/api/v1/problems", token)).as("danh sách đề, %s", ai).satisfies(res -> {
            assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(res.getBody().toString()).doesNotContain(MA_DE);
        });
        assertThat(jdbc.sql("SELECT count(*) FROM submissions").query(Integer.class).single())
                .as("bài nộp của %s", ai).isZero();
    }

    private static void giongNhau(String ca, ResponseEntity<Map<String, Object>> deKhoa,
                                  ResponseEntity<Map<String, Object>> deKhongCo) {
        assertThat(deKhoa.getStatusCode().is4xxClientError()).as(ca).isTrue();
        assertThat(deKhoa.getStatusCode()).as(ca).isEqualTo(deKhongCo.getStatusCode());
        assertThat(boTraceId(deKhoa)).as(ca).isEqualTo(boTraceId(deKhongCo));
    }

    private static Map<String, Object> boTraceId(ResponseEntity<Map<String, Object>> res) {
        Map<String, Object> than = new HashMap<>(res.getBody());
        than.remove("traceId");
        return than;
    }

    @Test
    @DisplayName("★ KG-16 · đề đang bị khoá trả lời Y HỆT một đề không có thật ở mọi đường (xem đề, nguồn đề, testdata, nộp bài) và vắng mặt trong danh sách đề: trước giờ mở với khách, thí sinh đã đăng ký, SETTER khác; trong giờ thi với khách và người chưa đăng ký")
    void kg16_de_bi_khoa_nhu_khong_co_that() {
        long id = kyThiSapMo(true, SETTER_ID);
        contests.dangKy(id, USER_ID, Instant.now());
        String setterKhac = setterMoi("setter-khac");

        nhuDeKhongCoThat("khách, chưa mở", KHACH);
        nhuDeKhongCoThat("thí sinh đã đăng ký, chưa mở", bearerDev());
        nhuDeKhongCoThat("SETTER khác, chưa mở", setterKhac);
        for (String token : new String[]{KHACH, bearerDev(), setterKhac}) {
            assertThat(xem(trangKyThi, token).getBody()).containsEntry("cacDe", List.of())
                    .containsEntry("duocSoan", false);
        }

        toiGioThi(id);

        nhuDeKhongCoThat("khách, đang thi", KHACH);
        nhuDeKhongCoThat("SETTER khác chưa đăng ký, đang thi", setterKhac);
        assertThat(xem("/api/v1/problems/" + MA_DE, bearerDev()).getStatusCode())
                .as("đối chứng: thí sinh đã đăng ký thì xem được").isEqualTo(HttpStatus.OK);
    }

    @Test
    @DisplayName("★ KG-17 · kỳ thi không bắt buộc đăng ký: khách chưa đăng nhập xem được đề đúng trong giờ thi, trước giờ mở thì 404; muốn nộp vẫn phải đăng nhập")
    void kg17_khach_o_ky_thi_khong_bat_buoc_dang_ky() {
        long id = kyThiSapMo(false, SETTER_ID);
        nhuDeKhongCoThat("khách, chưa mở", KHACH);

        toiGioThi(id);

        assertThat(xem("/api/v1/problems/" + MA_DE, KHACH).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(nop(PROBLEM_ID, KHACH).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(nop(PROBLEM_ID, bearerDev()).getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(jdbc.sql("SELECT contest_id FROM submissions").query(Long.class).list())
                .containsExactly(id);
    }

    @Test
    @DisplayName("★ KG-18 · chủ kỳ thi không phải người ra đề (ADMIN gắn hộ): thấy mã đề trên trang kỳ thi, nhưng nội dung, nguồn đề và testdata vẫn khoá như với thí sinh; người ra đề thì mở được")
    void kg18_chu_ky_thi_khong_phai_nguoi_ra_de() {
        String chuKyThi = setterMoi("chu-ky-thi");
        long idChu = jdbc.sql("SELECT id FROM users WHERE handle = 'chu-ky-thi'")
                .query(Long.class).single();
        long id = kyThiSapMo(true, idChu);

        assertThat(xem(trangKyThi, chuKyThi).getBody()).containsEntry("duocSoan", true)
                .extracting("cacDe").asInstanceOf(LIST).hasSize(1);
        nhuDeKhongCoThat("chủ kỳ thi, chưa mở", chuKyThi);

        toiGioThi(id);

        nhuDeKhongCoThat("chủ kỳ thi chưa đăng ký, đang thi", chuKyThi);
        assertThat(xem("/api/v1/problems/" + MA_DE, bearer(SETTER_ID, "setter", Role.SETTER))
                .getStatusCode()).as("người ra đề").isEqualTo(HttpStatus.OK);
    }
}
