package dev.oj.platform.config;

import dev.oj.contract.JudgeJobDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubmissionPropertiesTest {

    @ParameterizedTest(name = "[{index}] ngoài kỳ thi {0}, trong kỳ thi {1}")
    @CsvSource({"0, 10", "5, 4"})
    @DisplayName("★ FR-SUB-08 · trần bài chưa chấm xong dưới 1, hoặc trong kỳ thi lại chặt hơn ngoài kỳ thi → không khởi động")
    void tran_bai_cho_sai_thi_khong_khoi_dong(int ngoaiKyThi, int trongKyThi) {
        assertThatThrownBy(() -> new AppProperties.Submission(
                JudgeJobDto.MAX_SOURCE_BYTES, Duration.ofSeconds(10), ngoaiKyThi, trongKyThi))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("max-pending");
    }
}
