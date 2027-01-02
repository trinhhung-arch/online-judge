package dev.oj.platform.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JudgePropertiesTest {

    @ParameterizedTest
    @CsvSource({"PT59S, PT30S", "PT2M, PT0S", "PT2M, PT-1S", ", PT30S", "PT2M, "})
    @DisplayName("★ VH-04 · cửa sổ hẹp hơn hai nhịp ghi, hoặc thiếu dòng trong yml → API không khởi động")
    void cua_so_hep_thi_khong_khoi_dong(Duration cuaSo, Duration nhip) {
        assertThatThrownBy(() -> voi(cuaSo, nhip))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("host-liveness");
    }

    @ParameterizedTest
    @CsvSource({"PT1M, PT30S", "PT2M, PT30S"})
    @DisplayName("VH-04 · đúng hai nhịp ghi trở lên → nhận")
    void cua_so_du_rong(Duration cuaSo, Duration nhip) {
        assertThat(voi(cuaSo, nhip).hostSeenInterval()).isEqualTo(nhip);
    }

    private static AppProperties.Judge voi(Duration cuaSo, Duration nhip) {
        var j = AppPropertiesGia.macDinh().judge();
        return new AppProperties.Judge(j.lease(), j.reaperInterval(), j.maxIeRetries(), j.maxReaps(),
                j.resultBatchSize(), j.referenceHostName(), cuaSo, nhip, j.throughputEstimate(),
                j.metricsInterval(), j.rejudge());
    }
}
