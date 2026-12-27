package dev.oj.problems.domain;

import dev.oj.contract.CheckerType;
import dev.oj.platform.error.DomainException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProblemRulesTest {

    private static final int BO_NHO = 262_144;

    @ParameterizedTest(name = "{0} ms")
    @ValueSource(ints = {100, 101, 1000, 29_999, 30_000})
    @DisplayName("★ RD-03 · thời gian từ 100 tới 30.000 ms, kể cả hai đầu → được")
    void rd03_thoi_gian_trong_khoang(int ms) {
        assertThatCode(() -> ProblemRules.kiemTraGioiHan(ms, BO_NHO)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} ms")
    @ValueSource(ints = {99, 30_001, 0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE})
    @DisplayName("★ RD-03 · thời gian ngoài khoảng → problem.gioi_han_thoi_gian")
    void rd03_thoi_gian_ngoai_khoang(int ms) {
        biTuChoi(() -> ProblemRules.kiemTraGioiHan(ms, BO_NHO), "problem.gioi_han_thoi_gian");
    }

    @ParameterizedTest(name = "{0} KB")
    @ValueSource(ints = {16_384, 16_385, 262_144, 1_048_575, 1_048_576})
    @DisplayName("★ RD-04 · bộ nhớ từ 16 MB tới 1 GB, kể cả hai đầu → được")
    void rd04_bo_nho_trong_khoang(int kb) {
        assertThatCode(() -> ProblemRules.kiemTraGioiHan(1000, kb)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} KB")
    @ValueSource(ints = {16_383, 1_048_577, 0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE})
    @DisplayName("★ RD-04 · bộ nhớ ngoài khoảng → problem.gioi_han_bo_nho")
    void rd04_bo_nho_ngoai_khoang(int kb) {
        biTuChoi(() -> ProblemRules.kiemTraGioiHan(1000, kb), "problem.gioi_han_bo_nho");
    }

    @Test
    @DisplayName("★ RD-05 · tiêu đề 1 và 200 ký tự được; 201 ký tự → problem.tieu_de_khong_hop_le")
    void rd05_do_dai_tieu_de() {
        ProblemRules.kiemTraTieuDe("A");
        ProblemRules.kiemTraTieuDe("ề".repeat(200));

        biTuChoi(() -> ProblemRules.kiemTraTieuDe("ề".repeat(201)), "problem.tieu_de_khong_hop_le");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "\t\n", "\u2003"})
    @DisplayName("★ RD-05 · tiêu đề không có hoặc chỉ gồm khoảng trắng → problem.tieu_de_khong_hop_le")
    void rd05_tieu_de_rong(String tieuDe) {
        biTuChoi(() -> ProblemRules.kiemTraTieuDe(tieuDe), "problem.tieu_de_khong_hop_le");
    }

    @Test
    @DisplayName("★ RD-06 · đề bài 1 và 200.000 ký tự được; thêm một ký tự → problem.de_bai_qua_dai")
    void rd06_do_dai_de_bai() {
        ProblemRules.kiemTraDeBai("x");
        ProblemRules.kiemTraDeBai("ề".repeat(200_000));

        biTuChoi(() -> ProblemRules.kiemTraDeBai("ề".repeat(200_001)), "problem.de_bai_qua_dai");
    }

    @Test
    @DisplayName("RD-06 · emoji ngoài BMP tính là hai ký tự: 100.000 emoji vừa trần, thêm một chữ là quá")
    void rd06_emoji_tinh_hai() {
        String dungTran = "😀".repeat(100_000);
        ProblemRules.kiemTraDeBai(dungTran);

        biTuChoi(() -> ProblemRules.kiemTraDeBai(dungTran + "x"), "problem.de_bai_qua_dai");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", "\r\n\t"})
    @DisplayName("RD-06 · đề bài trống → problem.de_bai_rong")
    void rd06_de_bai_rong(String deBai) {
        biTuChoi(() -> ProblemRules.kiemTraDeBai(deBai), "problem.de_bai_rong");
    }

    @ParameterizedTest(name = "[{0}]")
    @MethodSource("maHopLe")
    @DisplayName("★ RD-07 · mã đề 2 tới 32 ký tự gồm chữ, số, gạch dưới, gạch ngang → được")
    void rd07_ma_hop_le(String ma) {
        assertThatCode(() -> ProblemRules.kiemTraMaDe(ma)).doesNotThrowAnyException();
    }

    static List<String> maHopLe() {
        return List.of("AB", "a1", "A-PLUS-B", "bai_01", "_-", "42", "Z".repeat(32));
    }

    @ParameterizedTest(name = "[{0}]")
    @NullSource
    @MethodSource("maKhongHopLe")
    @DisplayName("★ RD-07 · mã một ký tự, 33 ký tự, có dấu, khoảng trắng, dấu chấm, gạch chéo, xuống dòng, chữ số toàn khổ → problem.ma_khong_hop_le")
    void rd07_ma_khong_hop_le(String ma) {
        biTuChoi(() -> ProblemRules.kiemTraMaDe(ma), "problem.ma_khong_hop_le");
    }

    static List<String> maKhongHopLe() {
        return List.of("", "A", "Z".repeat(33), "A B", " AB", "AB ", "AB\n", "\nAB", "ĐỀ-1", "A.B",
                "A/B", "../x", "A%20B", "\uFF11\uFF12", "a\u200Bb", "A\u0000B");
    }

    @ParameterizedTest(name = "{0} với epsilon {1}")
    @CsvSource({"EXACT,", "TOKEN,", "FLOAT, 0.000001", "FLOAT, 1E-9"})
    @DisplayName("★ SS-01 · chỉ float mang epsilon, và epsilon ấy lớn hơn 0 → được")
    void ss01_cap_hop_le(CheckerType loai, BigDecimal epsilon) {
        assertThatCode(() -> ProblemRules.kiemTraChecker(loai, epsilon)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} với epsilon {1} → {2}")
    @CsvSource({"FLOAT,, problem.thieu_epsilon", "FLOAT, 0, problem.epsilon_khong_duong",
            "FLOAT, 0.000, problem.epsilon_khong_duong", "FLOAT, -0.000001, problem.epsilon_khong_duong",
            "TOKEN, 0.000001, problem.epsilon_thua", "EXACT, 0, problem.epsilon_thua",
            ", 0.000001, problem.epsilon_thua"})
    @DisplayName("★ SS-01 · float thiếu epsilon, epsilon không dương, epsilon đi với checker khác → mỗi trường hợp một mã lỗi")
    void ss01_cap_khong_hop_le(CheckerType loai, BigDecimal epsilon, String ma) {
        biTuChoi(() -> ProblemRules.kiemTraChecker(loai, epsilon), ma);
    }

    private static void biTuChoi(ThrowingCallable viec, String ma) {
        assertThatThrownBy(viec).isInstanceOf(ProblemsException.class)
                .hasFieldOrPropertyWithValue("code", ma)
                .hasFieldOrPropertyWithValue("kind", DomainException.Kind.INVALID);
    }
}
