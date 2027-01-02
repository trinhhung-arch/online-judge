package dev.oj.it;

import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.port.TestdataRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Một đề số thực đã xuất bản có hai test, và cách mở, lưu, nộp bài vào nó qua HTTP. */
abstract class DeDaXuatBanHttpIT extends HttpIT {

    @Autowired TestdataRepository testdata;
    @Autowired SubmitSolutionUseCase submitSolution;

    long de;

    @BeforeEach
    void deSoThucDaXuatBan() {
        Map<String, Object> than = new HashMap<>(Map.of("code", "SUA-DE", "title", "Hình tròn",
                "statementMd", "In ra diện tích.", "timeLimitMs", 1000, "memoryLimitKb", 262_144,
                "checkerType", "float", "checkerEpsilon", new BigDecimal("0.000001"), "feedbackLevel", "NONE"));
        de = ((Number) goi(http.post().uri("/api/v1/problems").header("Authorization", chuDe()).body(than))
                .getBody().get("problemId")).longValue();
        testdata.taoPhienBan(de, 1, "e".repeat(64), 2, 4, SETTER_ID);
        long mau = testdata.themTestcase(de, 1, 1, true, "a".repeat(64), "b".repeat(64), 1, 1);
        testdata.themNoiDungSample(mau, "VAO-MAU", "RA-MAU");
        testdata.themTestcase(de, 1, 2, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(de, 1);
        goi(http.post().uri("/api/v1/problems/{id}/publish", de).header("Authorization", chuDe()));
    }

    String chuDe() {
        return bearer(SETTER_ID, "setter", Role.SETTER);
    }

    Map<String, Object> banDangLuu(String token) {
        return goi(http.get().uri("/api/v1/problems/{id}/edit", de).header("Authorization", token)).getBody();
    }

    Map<String, Object> voi(String truong, Object giaTri) {
        Map<String, Object> than = banDangLuu(chuDe());
        than.put(truong, giaTri);
        return than;
    }

    ResponseEntity<Map<String, Object>> luu(String token, Map<String, Object> than) {
        return goi(http.put().uri("/api/v1/problems/{id}", de).header("Authorization", token).body(than));
    }

    int phienBanDangDung() {
        return jdbc.sql("""
                SELECT current_testdata_version FROM problems WHERE id = :de
                """).param("de", de).query(Integer.class).single();
    }

    long nopBai() {
        quenLuotNopVuaRoi(USER_ID);
        try (var vai = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
            assertThat(vai).isNotNull();
            return submitSolution.submit(new SubmitSolutionUseCase.Command(
                    de, "cpp20", "int main(){}")).submissionId();
        }
    }
}
