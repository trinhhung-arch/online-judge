package dev.oj.problems.domain;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.SubtaskScoring;
import dev.oj.contract.SubtaskSpecDto;
import dev.oj.contract.TestcaseMetaDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JudgeSpecTest {

    @ParameterizedTest(name = "đề {0} ms × {1} + {2} ms → {3} ms")
    @CsvSource({"100, 1.00, 0, 100", "1000, 1.00, 0, 1000", "30000, 1.00, 0, 30000",
            "1000, 2.50, 100, 2600", "101, 2.50, 100, 352", "1000, 4.00, 30, 4030", "7492, 4.00, 30, 29998"})
    @DisplayName("★ GT-01 · giới hạn thời gian gửi cho máy chấm = giới hạn của đề × hệ số ngôn ngữ + thời gian khởi động")
    void gt01_thoi_gian(int cuaDe, BigDecimal heSo, int khoiDong, int mongDoi) {
        assertThat(JudgeSpec.timeLimitOnReferenceHost(cuaDe, heSo, khoiDong)).isEqualTo(mongDoi);
    }

    @ParameterizedTest(name = "đề {0} ms × {1} + {2} ms")
    @CsvSource({"30000, 1.00, 1", "30000, 4.00, 30", "7493, 4.00, 30", "2147483647, 4.00, 30"})
    @DisplayName("★ GT-02 · sau khi nhân hệ số, giới hạn không bao giờ vượt 30 giây và không tràn số nguyên")
    void gt02_tran_30_giay(int cuaDe, BigDecimal heSo, int khoiDong) {
        assertThat(JudgeSpec.timeLimitOnReferenceHost(cuaDe, heSo, khoiDong)).isEqualTo(30_000);
    }

    @Test
    @DisplayName("GT-02 · hệ số nhỏ hơn 1 cũng không kéo giới hạn xuống dưới 100 ms")
    void gt02_san_100_ms() {
        assertThat(JudgeSpec.timeLimitOnReferenceHost(100, new BigDecimal("0.50"), 0)).isEqualTo(100);
    }

    @ParameterizedTest(name = "đề {0} KB + {1} KB → {2} KB")
    @CsvSource({"262144, 0, 262144", "262144, 32768, 294912", "262144, 131072, 393216",
            "1048576, 32768, 1048576", "1040000, 32768, 1048576", "16384, 0, 16384", "2147483647, 131072, 1048576"})
    @DisplayName("★ GT-03 · bộ nhớ gửi cho máy chấm = của đề + phần ngôn ngữ cần thêm, trong khoảng 16 MB tới 1 GB")
    void gt03_bo_nho(int cuaDe, int them, int mongDoi) {
        assertThat(JudgeSpec.memoryLimitOnReferenceHost(cuaDe, them)).isEqualTo(mongDoi);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"0", "-1"})
    @DisplayName("GT-04 · hệ số ngôn ngữ thiếu, bằng 0 hoặc âm → từ chối, không dựng ra giới hạn 0 ms")
    void gt04_he_so_hong(BigDecimal heSo) {
        assertThatThrownBy(() -> JudgeSpec.timeLimitOnReferenceHost(1000, heSo, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("★ GT-05 · đề không có testcase hoặc chưa có bộ test → không dựng được việc cho máy chấm")
    void gt05_khong_co_test() {
        assertThatThrownBy(() -> de(1, ScoringMode.ALL_OR_NOTHING, List.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không có testcase");
        assertThatThrownBy(() -> de(0, ScoringMode.ALL_OR_NOTHING, List.of(), List.of(testcase())))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("GT-05 · điểm tối đa: 100 khi chấm trọn gói, tổng điểm các nhóm khi chấm theo nhóm")
    void gt05_diem_toi_da() {
        var nhom = List.of(new SubtaskSpecDto(1, 30, SubtaskScoring.MIN, List.of()),
                new SubtaskSpecDto(2, 45, SubtaskScoring.MIN, List.of(1)));

        assertThat(de(1, ScoringMode.ALL_OR_NOTHING, List.of(), List.of(testcase())).maxScore()).isEqualTo(100);
        assertThat(de(1, ScoringMode.SUBTASK, nhom, List.of(testcase())).maxScore()).isEqualTo(75);
    }

    private static TestcaseMetaDto testcase() {
        return new TestcaseMetaDto(1, false, "a".repeat(64), "b".repeat(64), null);
    }

    private static JudgeSpec de(int phienBan, ScoringMode cachTinh, List<SubtaskSpecDto> nhom,
                                List<TestcaseMetaDto> cacTest) {
        return new JudgeSpec(1L, 1000, 262_144, 65_536, CheckerType.TOKEN, null, cachTinh, phienBan,
                "c".repeat(64), nhom, cacTest);
    }
}
