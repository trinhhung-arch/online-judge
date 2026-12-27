package dev.oj.it;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.problems.application.port.ProblemAuthoringRepository;
import dev.oj.problems.application.port.TestdataStore;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.ProblemStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.io.ByteArrayInputStream;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class QuyenRaDeHttpIT extends SoanDeHttpIT {

    private static final String KIEU_TEP = "multipart/form-data; boundary=x";

    private enum Cua {
        SUA("PUT", "", 204), MO_SUA("GET", "/edit", 200), XUAT_BAN("POST", "/publish", 204),
        GO("POST", "/retire", 204), TAI_BO_TEST("GET", "/testdata", 200),
        NAP_BO_TEST("POST", "/testdata", 202), XOA("DELETE", "", 204);

        private final String phuongThuc;
        private final String duoi;
        private final int thanhCong;

        Cua(String phuongThuc, String duoi, int thanhCong) {
            this.phuongThuc = phuongThuc;
            this.duoi = duoi;
            this.thanhCong = thanhCong;
        }
    }

    @Autowired TestdataStore kho;
    @Autowired ProblemAuthoringRepository khoSoan;

    @BeforeEach
    void goiTrongKho() {
        kho.luu(MANIFEST, new ByteArrayInputStream("goi-1".getBytes()), 5);
    }

    private HttpResponse<String> qua(Cua cua, long id, String token) {
        String than = switch (cua) {
            case SUA -> """
                    {"title": "Đã đổi", "statementMd": "Đã đổi", "timeLimitMs": 2000, "memoryLimitKb": 262144,
                     "checkerType": "token", "feedbackLevel": "NONE", "allowPublicSolutions": false}
                    """;
            case NAP_BO_TEST -> tep("goi moi");
            default -> null;
        };
        return guiTho(cua.phuongThuc, DE + "/" + id + cua.duoi, than,
                tieuDe(cua == Cua.NAP_BO_TEST ? KIEU_TEP : "application/json", token));
    }

    private static String[] tieuDe(String kieu, String token) {
        var tieuDe = new ArrayList<>(List.of("Content-Type", kieu));
        if (token != null) {
            tieuDe.addAll(List.of("Authorization", token));
        }
        return tieuDe.toArray(String[]::new);
    }

    private static String tep(String noiDung) {
        return "--x\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.zip\"\r\n\r\n"
                + noiDung + "\r\n--x--\r\n";
    }

    private String hienTrang(long id) {
        return dong(id) + jdbc.sql("""
                SELECT concat_ws('|', (SELECT count(*) FROM problems), (SELECT count(*) FROM testdata_versions),
                                 (SELECT count(*) FROM jobs), (SELECT count(*) FROM audit_log))
                """).query(String.class).single();
    }

    private static String boTraceId(HttpResponse<String> res) {
        return res.statusCode() + res.body().replaceAll("\"traceId\":\"[^\"]*\"", "");
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Cua.class)
    @DisplayName("★ QD-01 · QD-02 · QD-03 · khách 401, USER 403, SETTER không phải chủ đề nhận đúng câu trả lời của một id không có thật; đề, bộ test, job và audit nguyên vẹn")
    void qd01_khong_phai_chu_de(Cua cua) {
        long id = deDaXuatBan("QD-01");
        String truoc = hienTrang(id);

        var khach = qua(cua, id, null);
        assertThat(khach.statusCode()).isEqualTo(401);
        assertThat(khach.body()).contains("auth.chua_dang_nhap");
        var user = qua(cua, id, bearerDev());
        assertThat(user.statusCode()).isEqualTo(403);
        assertThat(user.body()).contains("auth.thieu_quyen");
        var setterKhac = qua(cua, id, setterKhac());
        assertThat(setterKhac.statusCode()).isEqualTo(404);
        assertThat(boTraceId(setterKhac)).contains("problem.not_found")
                .isEqualTo(boTraceId(qua(cua, 999_999, setterKhac())));

        assertThat(hienTrang(id)).isEqualTo(truoc);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Cua.class)
    @DisplayName("★ QD-04 · QD-05 · cùng những cửa ấy: chủ đề và ADMIN đều vào được, và audit ghi đúng người đã bấm")
    void qd04_chu_de_va_admin(Cua cua) {
        long cuaChuDe = deDaXuatBan("QD-04-A");
        long choAdmin = deDaXuatBan("QD-04-B");

        assertThat(qua(cua, cuaChuDe, chuDe()).statusCode()).isEqualTo(cua.thanhCong);
        assertThat(qua(cua, choAdmin, admin()).statusCode()).isEqualTo(cua.thanhCong);

        if (cua == Cua.NAP_BO_TEST) {
            assertThat(jdbc.sql("SELECT created_by FROM jobs ORDER BY id").query(Long.class).list())
                    .containsExactly(SETTER_ID, ADMIN_ID);
        } else if (cua != Cua.MO_SUA) {
            var dong = audit();
            assertThat(dong.get(dong.size() - 2)).endsWith(" " + cuaChuDe + " " + SETTER_ID);
            assertThat(dong.getLast()).endsWith(" " + choAdmin + " " + ADMIN_ID);
        }
    }

    @ParameterizedTest(name = "?version={0} → {1}")
    @CsvSource({"1, 200", "'', 200", "2, 404", "0, 404", "-1, 404", "abc, 400", "2147483648, 400"})
    @DisplayName("★ QD-07 · tải bộ test theo phiên bản: phiên bản không có thật → 404, không phải số → 400, bỏ trống → bản hiện hành")
    void qd07_phien_ban_bo_test(String phienBan, int ma) {
        long id = deDaXuatBan("QD-07");

        assertThat(guiTho("GET", DE + "/" + id + "/testdata?version=" + phienBan, null,
                "Authorization", chuDe()).statusCode()).isEqualTo(ma);
    }

    @Test
    @DisplayName("★ QD-08 · tải bộ test: đúng từng byte của phiên bản được hỏi, tên tệp theo hash, audit ghi phiên bản")
    void qd08_tai_dung_phien_ban() {
        long id = deDaXuatBan("QD-08");
        String shaHai = "f".repeat(64);
        kho.luu(shaHai, new ByteArrayInputStream("goi-2".getBytes()), 5);
        testdata.taoPhienBan(id, 2, shaHai, 1, 2, SETTER_ID);
        testdata.kichHoatPhienBan(id, 2);

        var hienHanh = guiTho("GET", DE + "/" + id + "/testdata", null, "Authorization", chuDe());
        var banCu = guiTho("GET", DE + "/" + id + "/testdata?version=1", null, "Authorization", chuDe());

        assertThat(hienHanh.body()).isEqualTo("goi-2");
        assertThat(banCu.body()).isEqualTo("goi-1");
        assertThat(banCu.headers().firstValue("Content-Disposition"))
                .contains("attachment; filename=\"testdata-eeeeeeeeeeee.zip\"");
        assertThat(jdbc.sql("""
                SELECT detail ->> 'version' FROM audit_log
                 WHERE action = 'PROBLEM_TESTDATA_DOWNLOADED' ORDER BY id
                """).query(String.class).list()).containsExactly("hiện hành", "1");
    }

    @Test
    @DisplayName("★ QD-09 · nạp bộ test mà tệp rỗng, thiếu phần tệp, hoặc gửi JSON → 400, 400, 415; không có job nào được tạo")
    void qd09_nap_sai_cach() {
        long id = taoDe(thanDe("QD-09"));
        String duong = DE + "/" + id + "/testdata";

        var rong = guiTho("POST", duong, tep(""), tieuDe(KIEU_TEP, chuDe()));
        var thieu = guiTho("POST", duong, tep("x").replace("name=\"file\"", "name=\"khac\""), tieuDe(KIEU_TEP, chuDe()));
        var json = guiTho("POST", duong, "{}", tieuDe("application/json", chuDe()));

        assertThat(rong.statusCode()).isEqualTo(400);
        assertThat(rong.body()).contains("problem.thieu_file");
        assertThat(thieu.statusCode()).isEqualTo(400);
        assertThat(json.statusCode()).isEqualTo(415);
        assertThat(jdbc.sql("SELECT count(*) FROM jobs").query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("★ QD-11 · tạo đề: khách 401, USER 403, không có đề nào được tạo; SETTER và ADMIN tạo được, mỗi người là chủ đề của mình")
    void qd11_ai_tao_duoc_de() {
        int truoc = soDe();
        assertThat(ketQuaTao("QD-11", null)).isEqualTo("401 auth.chua_dang_nhap");
        assertThat(ketQuaTao("QD-11", bearerDev())).isEqualTo("403 auth.thieu_quyen");
        assertThat(soDe()).isEqualTo(truoc);

        assertThat(ketQuaTao("QD-11-A", setterKhac())).startsWith("201");
        assertThat(ketQuaTao("QD-11-B", admin())).startsWith("201");
        assertThat(jdbc.sql("SELECT owner_id FROM problems WHERE code LIKE 'QD-11%' ORDER BY code")
                .query(Long.class).list()).containsExactly(USER_ID, ADMIN_ID);
    }

    private String ketQuaTao(String code, String token) {
        var res = gui(HttpMethod.POST, DE, token, thanDe(code));
        return res.getStatusCode().value() + " " + res.getBody().get("code");
    }

    @Test
    @DisplayName("★ QD-12 · gọi thẳng câu sửa và câu đổi trạng thái với người không sở hữu → câu SQL tự từ chối, đề nguyên vẹn; đúng chủ đề thì được")
    void qd12_cau_sql_tu_chan() {
        long id = deDaXuatBan("QD-12");
        String truoc = dong(id);
        var banSua = new ProblemAuthoringRepository.ProblemEdit("Đã đổi", "x", "0".repeat(64), 1000, 262_144,
                CheckerType.TOKEN, null, ScoringMode.ALL_OR_NOTHING, FeedbackLevel.NONE, false);

        assertThat(khoSoan.capNhat(id, banSua, USER_ID, false)).isFalse();
        assertThat(khoSoan.doiTrangThai(id, ProblemStatus.RETIRED, USER_ID, false, Instant.now())).isFalse();
        assertThat(khoSoan.findForAuthorById(id, USER_ID, false)).isEmpty();
        assertThat(dong(id)).isEqualTo(truoc);

        assertThat(khoSoan.capNhat(id, banSua, SETTER_ID, false)).isTrue();
        assertThat(khoSoan.doiTrangThai(id, ProblemStatus.RETIRED, SETTER_ID, false, Instant.now())).isTrue();
    }

    @Test
    @DisplayName("★ BT-04 · nạp gói thứ hai khi gói thứ nhất của đề ấy còn chờ → 409 job.dang_chay, không thêm job; đề khác vẫn nạp được")
    void bt04_nap_hai_goi_lien_tiep() {
        long id = taoDe(thanDe("BT-04-A"));
        long deKhac = taoDe(thanDe("BT-04-B"));

        assertThat(qua(Cua.NAP_BO_TEST, id, chuDe()).statusCode()).isEqualTo(202);
        var lanHai = qua(Cua.NAP_BO_TEST, id, admin());

        assertThat(lanHai.statusCode()).isEqualTo(409);
        assertThat(lanHai.body()).contains("job.dang_chay");
        assertThat(qua(Cua.NAP_BO_TEST, deKhac, chuDe()).statusCode()).isEqualTo(202);
        assertThat(jdbc.sql("SELECT params ->> 'problemId' FROM jobs ORDER BY id").query(Long.class).list())
                .containsExactly(id, deKhac);
    }
}
