package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BangXepHangHttpIT extends HttpIT {

    @Autowired ApplicationContext ctx;
    @Autowired StandingsUpdater updater;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private final Instant dongBang = bayGio.minus(Duration.ofHours(1));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private long dangDongBang(Instant ketThuc) {
        long id = du.kyThi("ICPC", batDau, ketThuc, dongBang, false);
        jdbc.sql("UPDATE contests SET created_by = :chu WHERE id = :c")
                .param("chu", SETTER_ID).param("c", id).update();
        du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, dongBang.minusSeconds(60));
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, dongBang.plusSeconds(60));
        updater.capNhat(du.doc(id));
        du.nhipDongBang(500, bayGio).nhip();
        return id;
    }

    private ResponseEntity<Map<String, Object>> xem(Object contestId, String token) {
        var req = http.get().uri("/api/v1/contests/{id}/standings", contestId);
        return goi(token == null ? req : req.header("Authorization", token));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> top(ResponseEntity<Map<String, Object>> res) {
        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (List<Map<String, Object>>) res.getBody().get("top");
    }

    @Test
    @DisplayName("★ DB-23 · đang đóng băng, gọi thẳng API bằng từng vai: khách, thí sinh, SETTER chủ kỳ thi đều chỉ nhận bản chụp; riêng ADMIN nhận bảng thật")
    void db23_ma_tran_vai() {
        long id = dangDongBang(bayGio.plus(Duration.ofHours(1)));
        String tu = du.doc(id).freezeAt().toString();

        for (String token : new String[]{null, bearerDev(),
                bearer(SETTER_ID, "setter", Role.SETTER)}) {
            var res = xem(id, token);
            assertThat(top(res)).singleElement().satisfies(d -> assertThat(d)
                    .containsEntry("tongDiem", 0).containsEntry("soBaiChoSauFreeze", 1));
            assertThat(res.getBody()).containsEntry("dongBang", true).containsEntry("dongBangLuc", tu);
        }
        var admin = xem(id, bearer(ADMIN_ID, "admin", Role.ADMIN));
        assertThat(top(admin)).singleElement().satisfies(d -> assertThat(d)
                .containsEntry("tongDiem", 1).containsEntry("soBaiChoSauFreeze", 0));
        assertThat(admin.getBody()).containsEntry("dongBang", false).containsEntry("dongBangLuc", tu);
    }

    @Test
    @DisplayName("★ BX-31 · JSON của bảng chỉ gồm đúng các trường đã công bố — không email, không vai trò, không id bài nộp; và không ai được lưu đệm (no-store)")
    void bx31_dung_cac_truong() {
        long id = dangDongBang(bayGio.plus(Duration.ofHours(1)));

        var res = xem(id, bearerDev());

        assertThat(res.getBody()).containsOnlyKeys("contestId", "format", "dongBang",
                "dongBangLuc", "top", "cuaToi", "hangCuaToi", "quanhToi");
        assertThat(top(res)).allSatisfy(d -> assertThat(d).containsOnlyKeys("hang", "userId",
                "handle", "displayName", "tongDiem", "penaltyGiay", "soBaiDat",
                "soBaiChoSauFreeze"));
        assertThat(res.getBody().get("cuaToi")).isEqualTo(top(res).getFirst());
        assertThat(res.getHeaders().getCacheControl()).isEqualTo("no-store");
    }

    @ParameterizedTest(name = "id = {0} → {1}")
    @CsvSource({"987654321, 404, contest.khong_tim_thay", "-1, 404, contest.khong_tim_thay",
            "abc, 400, request.invalid_parameter",
            "99999999999999999999, 400, request.invalid_parameter"})
    @DisplayName("BX-32 · id kỳ thi không có thật, âm, không phải số, vượt cỡ số: đúng mã lỗi, không bao giờ 500")
    void bx32_id_hong(String contestId, int trangThai, String ma) {
        var res = xem(contestId, null);

        assertThat(res.getStatusCode().value()).isEqualTo(trangThai);
        assertThat(res.getBody()).containsEntry("code", ma);
    }

    @Test
    @DisplayName("BX-33 / BX-34 · kỳ thi chưa mở: ai xem cũng được bảng trống, không lộ có bao nhiêu đề hay bao nhiêu người đăng ký")
    void bx33_ky_thi_chua_mo() {
        long id = du.kyThi("ICPC", bayGio.plusSeconds(3600), bayGio.plusSeconds(7200), null, true);

        var res = xem(id, bearerDev());

        assertThat(top(res)).isEmpty();
        assertThat(res.getBody().get("cuaToi")).isNull();
        assertThat(res.getBody().get("quanhToi")).isEqualTo(List.of());
        assertThat(res.getBody()).containsEntry("dongBang", false);
    }

    @Test
    @DisplayName("BX-37 · token rác không khoá mất bảng công khai: vẫn 200 như khách, chỉ không có dòng của mình")
    void bx37_token_rac_van_xem_duoc() {
        long id = dangDongBang(bayGio.plus(Duration.ofHours(1)));

        var res = xem(id, "Bearer day-khong-phai-token");

        assertThat(top(res)).hasSize(1);
        assertThat(res.getBody().get("cuaToi")).isNull();
    }

    @Test
    @DisplayName("★ TT-15 · mở luồng của kỳ thi không có thật → 404, và 12 lần hỏng liên tiếp không ăn mất suất luồng nào của người đó")
    void tt15_luong_ky_thi_khong_co_that() throws Exception {
        for (int i = 0; i < 12; i++) {
            assertThat(trangThaiLuong(987_654_321L)).isEqualTo(404);
        }
        long id = dangDongBang(bayGio.plus(Duration.ofHours(1)));

        try (var luong = new LuongSse(duongLuong(id), bearerDev())) {
            assertThat(luong.awaitLineContaining("\"contestId\":" + id)).contains("data:");
        }
    }

    @Test
    @DisplayName("★ TT-17 · đang mở luồng xem bản chụp thì ADMIN công bố: người xem nhận ngay bảng thật, không cần tải lại trang")
    void tt17_cong_bo_day_toi_nguoi_dang_xem() throws Exception {
        long id = dangDongBang(bayGio.minus(Duration.ofMinutes(5)));

        try (var luong = new LuongSse(duongLuong(id), bearerDev())) {
            assertThat(luong.awaitLineContaining("\"dongBang\":true")).contains("\"tongDiem\":0");

            assertThat(goi(http.post().uri("/api/v1/contests/{id}/reveal", id)
                    .header("Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN)))
                    .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

            assertThat(luong.awaitLineContaining("\"dongBang\":false")).contains("\"tongDiem\":1");
        }
    }

    @ParameterizedTest(name = "POST {0}")
    @CsvSource({"/api/v1/contests/{id}/reveal", "/api/v1/contests/{id}/standings/rebuild"})
    @DisplayName("★ DS-20 · công bố và dựng lại: khách → 401 và không đổi gì; ADMIN gọi vào kỳ thi không có thật → 404")
    void ds20_cong_bo_va_dung_lai(String duong) {
        long id = dangDongBang(bayGio.minus(Duration.ofMinutes(5)));

        assertThat(goi(http.post().uri(duong, id)).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(du.doc(id).daCongBo()).isFalse();
        assertThat(jdbc.sql("SELECT count(*) FROM jobs").query(Long.class).single()).isZero();

        assertThat(goi(http.post().uri(duong, 987_654_321L)
                .header("Authorization", bearer(ADMIN_ID, "admin", Role.ADMIN))).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private URI duongLuong(long contestId) {
        return URI.create("http://localhost:" + port + "/api/v1/contests/" + contestId
                + "/standings/stream");
    }

    private int trangThaiLuong(long contestId) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(duongLuong(contestId))
                    .header("Authorization", bearerDev()).header("Accept", "text/event-stream")
                    .build(), HttpResponse.BodyHandlers.ofString()).statusCode();
        }
    }
}
