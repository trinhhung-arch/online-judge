package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class SuaDeHttpIT extends SoanDeHttpIT {

    private static Map<String, Object> banKhac(String code) {
        var than = thanDe(code);
        than.putAll(Map.of("title", "Chu vi hình tròn", "statementMd", "Cho $r$. In ra **chu vi**.",
                "timeLimitMs", 700, "memoryLimitKb", 65_536, "checkerEpsilon", new BigDecimal("0.0001"),
                "feedbackLevel", "SAMPLE_DETAIL", "allowPublicSolutions", false));
        return than;
    }

    private void suaXong(long id, String token, Map<String, Object> than) {
        assertThat(sua(id, token, than).getStatusCode().value()).isEqualTo(204);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"DRAFT", "PUBLISHED", "RETIRED"})
    @DisplayName("★ SD-01 · SD-08 · sửa được ở cả ba trạng thái: mọi trường gửi lên được lưu, còn mã đề, chủ đề, trạng thái, ngày xuất bản và phiên bản bộ test giữ nguyên")
    void sd01_sua_du_truong(String trangThai) {
        long id = deDaXuatBan("SD-01");
        jdbc.sql("UPDATE problems SET status = :s WHERE id = :id").param("s", trangThai).param("id", id).update();
        String khongDoi = phanKhongDoi(id);

        var than = banKhac("SD-01");
        suaXong(id, chuDe(), than);

        var sau = moSua(id);
        for (String truong : than.keySet()) {
            if (!"checkerEpsilon".equals(truong)) {
                assertThat(sau).as(truong).containsEntry(truong, than.get(truong));
            }
        }
        assertThat(new BigDecimal(sau.get("checkerEpsilon").toString())).isEqualByComparingTo("0.0001");
        assertThat(sau).containsEntry("status", trangThai);
        assertThat(phanKhongDoi(id)).isEqualTo(khongDoi);
    }

    private String phanKhongDoi(long id) {
        return jdbc.sql("""
                SELECT concat_ws('|', code, owner_id, status, published_at, current_testdata_version,
                                 output_limit_kb, created_at)
                  FROM problems WHERE id = :id
                """).param("id", id).query(String.class).single();
    }

    @Test
    @DisplayName("★ SD-02 · gửi mã đề khác lúc sửa → mã đề không đổi, địa chỉ cũ của đề vẫn mở được")
    void sd02_ma_de_khong_doi() {
        long id = deDaXuatBan("SD-02");

        suaXong(id, chuDe(), banKhac("SD-02-MOI"));

        assertThat(moDe("SD-02")).containsEntry("title", "Chu vi hình tròn");
        assertThat(moDe("SD-02-MOI")).containsEntry("code", "problem.not_found");
    }

    @Test
    @DisplayName("★ SD-07 · sửa đề bài của đề đang mở → người đọc thấy ngay bản mới, không còn mẩu nào của bản cũ")
    void sd07_noi_dung_moi_ngay() {
        long id = deDaXuatBan("SD-07");
        assertThat((String) moDe("SD-07").get("statementHtml")).contains("<strong>diện tích</strong>");

        suaXong(id, chuDe(), banKhac("SD-07"));

        assertThat((String) moDe("SD-07").get("statementHtml"))
                .contains("<strong>chu vi</strong>").doesNotContain("diện tích");
        assertThat(moDe("SD-07")).containsEntry("statement", "Cho $r$. In ra **chu vi**.");
    }

    @Test
    @DisplayName("★ SD-09 · ADMIN sửa đề của người khác → chủ đề vẫn là chủ đề, audit ghi tên ADMIN")
    void sd09_admin_sua_ho() {
        long id = taoDe(thanDe("SD-09"));

        suaXong(id, admin(), banKhac("SD-09"));

        assertThat(jdbc.sql("SELECT owner_id FROM problems WHERE id = :id").param("id", id)
                .query(Long.class).single()).isEqualTo(SETTER_ID);
        assertThat(audit()).containsExactly("PROBLEM_CREATED " + id + " " + SETTER_ID,
                "PROBLEM_UPDATED " + id + " " + ADMIN_ID);
        assertThat(moSua(id)).containsEntry("title", "Chu vi hình tròn");
    }

    @ParameterizedTest(name = "id = {0} → {1}")
    @CsvSource({"0, 404", "-1, 404", "999999, 404", "9223372036854775807, 404", "9223372036854775808, 400",
            "abc, 400", "1.5, 400"})
    @DisplayName("★ SD-11 · sửa một id không có thật → 404; id không phải số nguyên → 400; không bao giờ 500")
    void sd11_id_la(String id, int ma) {
        assertThat(gui(HttpMethod.PUT, DE + "/" + id, chuDe(), thanDe("SD-11")).getStatusCode().value())
                .isEqualTo(ma);
        assertThat(gui(HttpMethod.GET, DE + "/" + id + "/edit", chuDe(), null).getStatusCode().value())
                .isEqualTo(ma);
    }

    @Test
    @DisplayName("★ SS-07 · đổi từ float sang token thì epsilon mất theo; đổi lại float mà không gửi epsilon → 400 và đề giữ nguyên")
    void ss07_doi_kieu_checker() {
        long id = taoDe(thanDe("SS-07"));
        var token = banKhac("SS-07");
        token.put("checkerType", "token");
        token.put("checkerEpsilon", null);
        suaXong(id, chuDe(), token);
        assertThat(moSua(id)).containsEntry("checkerType", "token").containsEntry("checkerEpsilon", null);

        String truoc = dong(id);
        var thieu = banKhac("SS-07");
        thieu.put("checkerEpsilon", null);
        assertThat(sua(id, chuDe(), thieu).getBody()).containsEntry("code", "problem.thieu_epsilon");
        assertThat(dong(id)).isEqualTo(truoc);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0.000001", "1e-9", "\"0.000001\"", "\"1E-9\"", "0.001", "0.000000001"})
    @DisplayName("★ SS-05 · epsilon viết dạng thập phân, dạng mũ hay dạng chữ → lưu rồi đọc lại đúng giá trị, lưu lại lần nữa cũng không đổi")
    void ss05_giu_dung_gia_tri(String epsilon) {
        String than = """
                {"code":"SS-05","title":"t","statementMd":"x","checkerType":"float","checkerEpsilon":%s}
                """.formatted(epsilon);
        assertThat(guiTho("POST", DE, than, "Content-Type", "application/json", "Authorization", chuDe())
                .statusCode()).isEqualTo(201);
        long id = jdbc.sql("SELECT id FROM problems WHERE code = 'SS-05'").query(Long.class).single();

        suaXong(id, chuDe(), moSua(id));

        assertThat(jdbc.sql("SELECT checker_epsilon FROM problems WHERE id = :id").param("id", id)
                .query(BigDecimal.class).single()).isEqualByComparingTo(epsilon.replace("\"", ""));
    }

    @Test
    @DisplayName("★ HN-02 · hai bản khác nhau được lưu cùng lúc → đề là trọn vẹn một trong hai bản, không trộn trường của bản này với bản kia")
    void hn02_luu_cung_luc() {
        long id = taoDe(thanDe("HN-02"));
        suaXong(id, chuDe(), thanDe("HN-02"));
        var banMot = phanSuaDuoc(id);
        suaXong(id, chuDe(), banKhac("HN-02"));
        var banHai = phanSuaDuoc(id);
        assertThat(banMot).hasSameSizeAs(thanDe("HN-02")).isNotEqualTo(banHai);

        for (int lan = 0; lan < 10; lan++) {
            var mot = CompletableFuture.runAsync(() -> suaXong(id, chuDe(), thanDe("HN-02")));
            var hai = CompletableFuture.runAsync(() -> suaXong(id, admin(), banKhac("HN-02")));
            CompletableFuture.allOf(mot, hai).join();

            assertThat(phanSuaDuoc(id)).isIn(banMot, banHai);
        }
    }

    private Map<String, Object> phanSuaDuoc(long id) {
        var de = moSua(id);
        de.keySet().retainAll(thanDe("HN-02").keySet());
        return de;
    }

    @Test
    @DisplayName("★ HN-03 · HN-04 · đề được gỡ và đổi bộ test trong lúc người khác đang mở bản cũ để sửa → lưu bản sửa không kéo trạng thái hay bộ test lùi lại")
    void hn03_luu_ban_cu_khong_keo_lui_trang_thai() {
        long id = deDaXuatBan("HN-03");
        var dangMo = moSua(id);
        testdata.taoPhienBan(id, 2, "f".repeat(64), 1, 2, SETTER_ID);
        testdata.themTestcase(id, 2, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(id, 2);
        doiTrangThai(id, "retire");

        dangMo.put("title", "Sửa lỗi chính tả");
        suaXong(id, admin(), dangMo);

        assertThat(jdbc.sql("""
                SELECT status || ' ' || current_testdata_version || ' ' || title FROM problems WHERE id = :id
                """).param("id", id).query(String.class).single()).isEqualTo("RETIRED 2 Sửa lỗi chính tả");
    }

    @Test
    @DisplayName("SD-13 · mỗi lần sửa thì updated_at tiến lên")
    void sd13_updated_at() {
        long id = taoDe(thanDe("SD-13"));
        var truoc = capNhatLuc(id);

        suaXong(id, chuDe(), banKhac("SD-13"));

        assertThat(capNhatLuc(id)).isAfter(truoc);
    }

    private OffsetDateTime capNhatLuc(long id) {
        return jdbc.sql("SELECT updated_at FROM problems WHERE id = :id").param("id", id)
                .query(OffsetDateTime.class).single();
    }
}
