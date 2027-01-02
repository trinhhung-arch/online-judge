package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VongDoiDeHttpIT extends SoanDeHttpIT {

    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;

    private OffsetDateTime ngayXuatBan(long id) {
        return jdbc.sql("SELECT published_at FROM problems WHERE id = :id").param("id", id)
                .query(OffsetDateTime.class).optional().orElse(null);
    }

    private List<String> danhSach(String token) {
        return maDe(gui(HttpMethod.GET, DE + "?size=50", token, null).getBody());
    }

    @Test
    @DisplayName("★ VD-02 · xuất bản → khách đọc được, có trong danh sách, nhận bài; ngày xuất bản là lúc bấm; audit ghi trạng thái mới")
    void vd02_xuat_ban() {
        long id = taoDe(thanDe("VD-02"));
        coBoTest(id);
        assertThat(ngayXuatBan(id)).isNull();
        Instant truoc = Instant.now();

        doiTrangThai(id, "publish");

        assertThat(ngayXuatBan(id).toInstant()).isBetween(truoc.minusSeconds(1), Instant.now().plusSeconds(1));
        assertThat(moDe("VD-02")).containsEntry("acceptsSubmissions", true);
        assertThat(danhSach(null)).contains("VD-02");
        assertThat(audit()).containsExactly("PROBLEM_CREATED " + id + " " + SETTER_ID,
                "PROBLEM_STATUS_CHANGED " + id + " " + SETTER_ID);
    }

    @Test
    @DisplayName("★ VD-03 · VD-04 · gỡ rồi xuất bản lại → đề rời rồi trở lại danh sách, thôi rồi lại nhận bài, ngày xuất bản đầu tiên không đổi")
    void vd03_go_roi_xuat_ban_lai() {
        long id = deDaXuatBan("VD-03");
        var ngayDau = ngayXuatBan(id);

        doiTrangThai(id, "retire");
        assertThat(danhSach(null)).doesNotContain("VD-03");
        assertThat(moDe("VD-03")).containsEntry("title", "Diện tích hình tròn")
                .containsEntry("acceptsSubmissions", false);
        assertThat(ngayXuatBan(id)).isEqualTo(ngayDau);

        doiTrangThai(id, "publish");
        assertThat(danhSach(null)).contains("VD-03");
        assertThat(moDe("VD-03")).containsEntry("acceptsSubmissions", true);
        assertThat(ngayXuatBan(id)).isEqualTo(ngayDau);
    }

    @ParameterizedTest(name = "{0} + {1} → {2}")
    @CsvSource({"DRAFT, publish, PUBLISHED", "PUBLISHED, publish, PUBLISHED", "RETIRED, publish, PUBLISHED",
            "PUBLISHED, retire, RETIRED", "RETIRED, retire, RETIRED"})
    @DisplayName("★ VD-05 · VD-11 · bảng chuyển trạng thái, kể cả bấm hai lần cùng một nút")
    void vd11_bang_trang_thai(String dau, String viec, String cuoi) {
        long id = deDaXuatBan("VD-11");
        jdbc.sql("UPDATE problems SET status = :s WHERE id = :id").param("s", dau).param("id", id).update();

        doiTrangThai(id, viec);

        assertThat(moSua(id)).containsEntry("status", cuoi);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"DRAFT", "RETIRED"})
    @DisplayName("★ VD-01 · VD-07 · chưa có bộ test → 409 problem.chua_co_testdata dù đề đang ở trạng thái nào, trạng thái giữ nguyên")
    void vd07_chua_co_bo_test(String trangThai) {
        long id = taoDe(thanDe("VD-07"));
        jdbc.sql("UPDATE problems SET status = :s WHERE id = :id").param("s", trangThai).param("id", id).update();

        var res = gui(HttpMethod.POST, DE + "/" + id + "/publish", chuDe(), null);

        assertThat(res.getStatusCode().value()).isEqualTo(409);
        assertThat(res.getBody()).containsEntry("code", "problem.chua_co_testdata");
        assertThat(moSua(id)).containsEntry("status", trangThai);
    }

    @Test
    @DisplayName("★ VD-12 · bản nháp mở bằng mã đề hay tìm trong danh sách → không ai thấy, kể cả chủ đề và ADMIN; câu trả lời giống hệt một mã không có thật")
    void vd12_ban_nhap_khong_ai_thay() {
        coBoTest(taoDe(thanDe("VD-12")));

        for (String token : new String[]{null, bearerDev(), setterKhac(), chuDe(), admin()}) {
            var nhap = gui(HttpMethod.GET, DE + "/VD-12", token, null);
            var khongCo = gui(HttpMethod.GET, DE + "/KHONG-CO", token, null);

            assertThat(nhap.getStatusCode().value()).isEqualTo(404);
            assertThat(boTraceId(nhap.getBody())).isEqualTo(boTraceId(khongCo.getBody()));
            assertThat(danhSach(token)).doesNotContain("VD-12").contains("A-PLUS-B");
        }
    }

    private static Map<String, Object> boTraceId(Map<String, Object> than) {
        than.remove("traceId");
        return than;
    }

    @Test
    @DisplayName("★ VD-10 · bài đã nộp trước lúc gỡ đề vẫn được máy chấm nhận và có kết quả; bài nộp sau đó bị từ chối")
    void vd10_bai_nop_truoc_luc_go() {
        long de = deDaXuatBan("VD-10");
        long bai = ((Number) nop(de).get("submissionId")).longValue();

        doiTrangThai(de, "retire");
        quenLuotNopVuaRoi(USER_ID);
        assertThat(nop(de)).containsEntry("code", "submission.de_da_go_xuong");

        var viec = claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64")).orElseThrow();
        assertThat(viec.submissionId()).isEqualTo(bai);
        recordJudgeResult.record(new JudgeResultDto(bai, viec.attempt(), Verdict.AC, 100, 100, null, 1, 23, 8192,
                null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(), List.of()));

        assertThat(jdbc.sql("SELECT status || ' ' || verdict FROM submissions WHERE id = :id").param("id", bai)
                .query(String.class).single()).isEqualTo("DONE AC");
    }

    private Map<String, Object> nop(long de) {
        return gui(HttpMethod.POST, "/api/v1/submissions", bearerDev(),
                Map.of("problemId", de, "languageCode", "cpp20", "source", "int main(){}")).getBody();
    }

    @Test
    @DisplayName("★ VD-13 · mã đề trên địa chỉ không phân biệt hoa thường; mã sai khuôn → 404 như mã không có thật")
    void vd13_ma_tren_dia_chi() {
        deDaXuatBan("VD-13");

        assertThat(moDe("vd-13")).containsEntry("code", "VD-13");
        for (String ma : List.of("vd-13%20", "v", "x".repeat(33), "vd_13", "%C4%90%E1%BB%80")) {
            var res = guiTho("GET", DE + "/" + ma, null);
            assertThat(res.statusCode()).as(ma).isEqualTo(404);
            assertThat(res.body()).contains("problem.not_found");
        }
    }
}
