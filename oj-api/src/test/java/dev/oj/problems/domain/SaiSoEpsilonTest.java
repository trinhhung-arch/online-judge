package dev.oj.problems.domain;

import dev.oj.contract.CheckerType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SaiSoEpsilonTest {

    @ParameterizedTest
    @CsvSource({"1, problem.epsilon_qua_lon", "1e6, problem.epsilon_qua_lon", "1e309, problem.epsilon_qua_lon",
            "1e-400, problem.epsilon_khong_duong", "0, problem.epsilon_khong_duong",
            "-0.1, problem.epsilon_khong_duong"})
    @DisplayName("★ sai số từ 1 trở lên, hoặc nhỏ tới mức máy chấm đọc thành 0 → bị từ chối, mỗi kiểu một mã lỗi")
    void ngoai_khoang(BigDecimal epsilon, String ma) {
        assertThatThrownBy(() -> ProblemRules.kiemTraChecker(CheckerType.FLOAT, epsilon))
                .isInstanceOfSatisfying(ProblemsException.class,
                        e -> assertThat(e.code()).isEqualTo(ma));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.999", "0.01", "0.000001", "1e-9", "1e-300"})
    @DisplayName("sai số nằm giữa 0 và 1 vẫn dùng được")
    void trong_khoang(BigDecimal epsilon) {
        assertThatCode(() -> ProblemRules.kiemTraChecker(CheckerType.FLOAT, epsilon)).doesNotThrowAnyException();
    }
}
