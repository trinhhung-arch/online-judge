package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class RaDeHttpIT extends SoanDeHttpIT {

    @Test
    @DisplayName("★ RD-01 · SETTER tạo đề đủ mọi trường → đọc lại đúng từng trường, còn là bản nháp, chủ đề và audit là người gọi")
    void rd01_tao_du_truong() {
        var than = thanDe("RD-01");
        long id = taoDe(than);

        var doc = moSua(id);
        for (String truong : than.keySet()) {
            if (!"checkerEpsilon".equals(truong)) {
                assertThat(doc).as(truong).containsEntry(truong, than.get(truong));
            }
        }
        assertThat(new BigDecimal(doc.get("checkerEpsilon").toString())).isEqualByComparingTo("0.000001");
        assertThat(doc).containsEntry("status", "DRAFT");
        assertThat(jdbc.sql("SELECT owner_id FROM problems WHERE id = :id").param("id", id)
                .query(Long.class).single()).isEqualTo(SETTER_ID);
        assertThat(audit()).containsExactly("PROBLEM_CREATED " + id + " " + SETTER_ID);
    }

    @Test
    @DisplayName("★ RD-02 · chỉ gửi mã, tiêu đề và đề bài → 1000 ms, 256 MB, token, trọn gói, TEST_INDEX, không mở lời giải")
    void rd02_mac_dinh() {
        long id = taoDe(Map.of("code", "RD-02", "title", "Đề", "statementMd", "x"));

        assertThat(moSua(id)).containsEntry("timeLimitMs", 1000).containsEntry("memoryLimitKb", 262_144)
                .containsEntry("checkerType", "token").containsEntry("checkerEpsilon", null)
                .containsEntry("scoringMode", "ALL_OR_NOTHING").containsEntry("feedbackLevel", "TEST_INDEX")
                .containsEntry("allowPublicSolutions", false);
    }

    static Stream<Arguments> truongHong() {
        return Stream.of(arguments("timeLimitMs", 99, "problem.gioi_han_thoi_gian"),
                arguments("timeLimitMs", 30_001, "problem.gioi_han_thoi_gian"),
                arguments("memoryLimitKb", 16_383, "problem.gioi_han_bo_nho"),
                arguments("memoryLimitKb", 1_048_577, "problem.gioi_han_bo_nho"),
                arguments("title", " ", "problem.tieu_de_khong_hop_le"),
                arguments("title", "ề".repeat(201), "problem.tieu_de_khong_hop_le"),
                arguments("statementMd", "", "problem.de_bai_rong"),
                arguments("statementMd", "ề".repeat(200_001), "problem.de_bai_qua_dai"),
                arguments("checkerEpsilon", null, "problem.thieu_epsilon"),
                arguments("checkerEpsilon", 0, "problem.epsilon_khong_duong"),
                arguments("checkerType", "token", "problem.epsilon_thua"),
                arguments("checkerType", "FLOAT", "problem.lua_chon_khong_hop_le"),
                arguments("feedbackLevel", "test_index", "problem.lua_chon_khong_hop_le"),
                arguments("scoringMode", "SUBTASK", "problem.chua_co_nhom_test"));
    }

    @ParameterizedTest(name = "{0} → {2}")
    @MethodSource("truongHong")
    @DisplayName("★ RD-03 … RD-06, SD-04 · một trường ngoài khoảng → 400 đúng mã lỗi, không tạo đề nào và không sửa đề đang có")
    void rd03_truong_hong(String truong, Object giaTri, String ma) {
        long id = taoDe(thanDe("RD-03"));
        String truoc = dong(id);
        int soDe = soDe();
        var hong = thanDe("RD-03-HONG");
        hong.put(truong, giaTri);

        for (var res : List.of(gui(HttpMethod.POST, DE, chuDe(), hong), sua(id, chuDe(), hong))) {
            assertThat(res.getStatusCode().value()).isEqualTo(400);
            assertThat(res.getBody()).containsEntry("code", ma);
        }
        assertThat(soDe()).isEqualTo(soDe);
        assertThat(dong(id)).isEqualTo(truoc);
    }

    @ParameterizedTest(name = "{0} ms, {1} KB → {2}")
    @CsvSource({"100, 16384, true", "30000, 1048576, true", "99, 16384, false", "30001, 16384, false",
            "100, 16383, false", "100, 1048577, false"})
    @DisplayName("★ RD-08 · CHECK trong Postgres giữ đúng khoảng giới hạn mà API công bố, kể cả khi ai đó ghi thẳng bằng SQL")
    void rd08_check_cua_postgres(int ms, int kb, boolean duoc) {
        long id = taoDe(thanDe("RD-08"));
        var ghiThang = jdbc.sql("UPDATE problems SET time_limit_ms = :ms, memory_limit_kb = :kb WHERE id = :id")
                .param("ms", ms).param("kb", kb).param("id", id);

        if (duoc) {
            assertThat(ghiThang.update()).isEqualTo(1);
            assertThat(moSua(id)).containsEntry("timeLimitMs", ms).containsEntry("memoryLimitKb", kb);
        } else {
            assertThatThrownBy(ghiThang::update).isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @ParameterizedTest(name = "\"{0}\": {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '\u0000', value = {"timeLimitMs | \"abc\"", "timeLimitMs | true",
            "timeLimitMs | []", "timeLimitMs | {}", "timeLimitMs | 2147483648", "memoryLimitKb | \"256MB\"",
            "checkerEpsilon | \"0,000001\"", "checkerEpsilon | \"nho\"", "checkerEpsilon | true",
            "allowPublicSolutions | \"co\""})
    @DisplayName("★ RD-16 · trường số nhận chữ, mảng, số vượt khoảng, dấu phẩy thập phân → 400, không 500 và không tạo đề")
    void rd16_sai_kieu(String truong, String giaTri) {
        int soDe = soDe();
        String than = """
                {"code":"RD-16","title":"t","statementMd":"x","checkerType":"float","checkerEpsilon":0.1,"%s":%s}
                """.formatted(truong, giaTri);

        var res = guiTho("POST", DE, than, "Content-Type", "application/json", "Authorization", chuDe());

        assertThat(res.statusCode()).isEqualTo(400);
        assertThat(res.body()).contains("request.malformed");
        assertThat(soDe()).isEqualTo(soDe);
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "statementMd"})
    @DisplayName("★ RD-23 · ký tự NUL trong tiêu đề hay đề bài → 400 ở cả tạo và sửa, không 500; không có đề mới, đề cũ nguyên vẹn")
    void rd23_ky_tu_nul(String truong) {
        long id = taoDe(thanDe("RD-23"));
        String truoc = dong(id);
        int soDe = soDe();
        var than = thanDe("RD-23-NUL");
        than.put(truong, "trước\u0000sau");

        assertThat(gui(HttpMethod.POST, DE, chuDe(), than).getStatusCode().value()).isEqualTo(400);
        assertThat(sua(id, chuDe(), than).getStatusCode().value()).isEqualTo(400);

        assertThat(soDe()).isEqualTo(soDe);
        assertThat(dong(id)).isEqualTo(truoc);
    }

    @ParameterizedTest
    @CsvSource({"A-PLUS-B", "a-plus-b", "A-Plus-b"})
    @DisplayName("★ RD-09 · mã đề đã có, kể cả khác hoa thường → 409 problem.ma_da_ton_tai, không nói đề kia là của ai")
    void rd09_ma_trung(String ma) {
        int soDe = soDe();

        var res = gui(HttpMethod.POST, DE, setterKhac(), thanDe(ma));

        assertThat(res.getStatusCode().value()).isEqualTo(409);
        assertThat(res.getBody()).containsEntry("code", "problem.ma_da_ton_tai").containsEntry("details", null);
        assertThat(soDe()).isEqualTo(soDe);
        assertThat(audit()).isEmpty();
    }

    @Test
    @DisplayName("★ RD-10 · tám người tạo cùng một mã cùng lúc, hoa thường lẫn lộn → đúng một đề, bảy người còn lại nhận 409")
    void rd10_tao_cung_luc() {
        var cho = IntStream.range(0, 8).mapToObj(i -> CompletableFuture.supplyAsync(() ->
                gui(HttpMethod.POST, DE, chuDe(), thanDe(i % 2 == 0 ? "RD-10" : "rd-10"))
                        .getStatusCode().value())).toList();
        var ketQua = cho.stream().map(CompletableFuture::join).toList();

        assertThat(ketQua).filteredOn(ma -> ma == 201).hasSize(1);
        assertThat(ketQua).filteredOn(ma -> ma == 409).hasSize(7);
        assertThat(audit()).hasSize(1);
    }

    @Test
    @DisplayName("★ RD-14 · đề bài giữ nguyên từng ký tự: thụt đầu dòng, tab, \\r\\n, dòng trống cuối, dấu gạch chéo của LaTeX, emoji")
    void rd14_giu_nguyen_noi_dung() {
        String deBai = "    mã thụt 4 dấu cách\r\n\tmột tab\n\n$\\frac{a}{b} \\le 10^{9}$ \\\\ \"nháy\" 😀 é e\u0301\n\n\n";
        var than = thanDe("RD-14");
        than.put("statementMd", deBai);

        long id = taoDe(than);
        assertThat(moSua(id)).containsEntry("statementMd", deBai);

        assertThat(sua(id, chuDe(), moSua(id)).getStatusCode().value()).isEqualTo(204);
        assertThat(moSua(id)).containsEntry("statementMd", deBai);
    }

    @Test
    @DisplayName("★ RD-15 · đề bài đúng 200.000 ký tự tiếng Việt đi lọt qua trần thân request 2 MB")
    void rd15_de_dai_nhat() {
        var than = thanDe("RD-15");
        than.put("statementMd", "ề".repeat(200_000));

        long id = taoDe(than);

        assertThat((String) moSua(id).get("statementMd")).hasSize(200_000);
    }

    @Test
    @DisplayName("★ RD-22 · thân request kèm trạng thái, chủ đề, phiên bản bộ test tự đặt → bị bỏ qua: vẫn là bản nháp của người gọi")
    void rd22_tu_dat_truong_khong_duoc_phep() {
        var than = thanDe("RD-22");
        than.putAll(Map.of("status", "PUBLISHED", "ownerId", ADMIN_ID, "owner_id", ADMIN_ID, "problemId", 1,
                "id", 1, "currentTestdataVersion", 9, "publishedAt", "2020-01-01T00:00:00Z"));

        long id = taoDe(than);
        assertThat(sua(id, chuDe(), than).getStatusCode().value()).isEqualTo(204);

        assertThat(jdbc.sql("""
                SELECT status || ' ' || owner_id || ' ' || current_testdata_version || ' '
                       || (published_at IS NULL)
                  FROM problems WHERE id = :id
                """).param("id", id).query(String.class).single()).isEqualTo("DRAFT 2 0 true");
        assertThat(dong(PROBLEM_ID)).contains("A-PLUS-B");
    }
}
