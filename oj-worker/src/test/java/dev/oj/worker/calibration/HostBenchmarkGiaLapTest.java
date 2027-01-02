package dev.oj.worker.calibration;

import dev.oj.contract.HostBenchmarkDto;
import dev.oj.worker.ApiGia;
import dev.oj.worker.IsolateGia;
import dev.oj.worker.WorkerFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledOnOs(value = OS.LINUX, disabledReason = "isolate giả là một tệp sh, cần sed của GNU")
class HostBenchmarkGiaLapTest {

    private static final int BOX_DAU = 0;
    private static final int SLOT = 2;

    @TempDir
    Path root;

    private final ApiGia api = new ApiGia();
    private IsolateGia isolate;
    private HostBenchmark doMay;

    @BeforeEach
    void lapMay() throws IOException {
        isolate = new IsolateGia(root.resolve("gia"));
        doMay = new HostBenchmark(WorkerFixtures.properties(WorkerFixtures.sandbox(root.resolve("cache"), BOX_DAU,
                isolate.tep(), DataSize.ofMegabytes(10), 1_000), SLOT, Duration.ZERO), api);
    }

    @Test
    @DisplayName("★ HC-03 · một trong ba lượt đo bị nhiễu gấp ba lần: lấy số giữa, hệ số không nhảy")
    void mot_luot_nhieu_khong_keo_he_so() throws IOException {
        isolate.giayCpu("1.000", "3.000", "1.010");
        doMay.measure();

        assertThat(doMay.current()).isEqualByComparingTo("1.010");
    }

    @Test
    @DisplayName("★ HC-04 · máy chậm dần: độ lệch tính theo lần đo đầu và gửi kèm về API; lệch đúng 8% chưa báo động, 9% thì có")
    void bao_dong_khi_troi_qua_8_phan_tram() throws IOException {
        for (String giay : List.of("1.000", "1.080", "1.090", "1.010", "0.940", "0.910")) {
            isolate.giayCpu(giay, giay, giay);
            doMay.measure();
        }

        assertThat(api.phepDo).extracting(lanDo -> lanDo.driftPct() == null ? null : lanDo.driftPct().doubleValue())
                .containsExactly(null, 8.0, 9.0, 1.0, -6.0, -9.0);
        assertThat(api.phepDo).extracting(HostBenchmarkDto::driftIsAlarming)
                .containsExactly(false, false, true, false, false, true);
        assertThat(doMay.current()).isEqualByComparingTo("0.910");
    }

    @Test
    @DisplayName("★ HC-05 · một lượt đo hỏng (box đo không dựng được): giữ hệ số cũ, không gửi số bịa về API, không ném; box lành lại thì đo tiếp")
    void do_hong_thi_giu_he_so_cu() throws IOException {
        isolate.giayCpu("1.200", "1.200", "1.200");
        doMay.measure();

        isolate.lamHong(BOX_DAU + SLOT);
        doMay.measure();
        assertThat(doMay.current()).isEqualByComparingTo("1.200");
        assertThat(api.phepDo).hasSize(1);

        isolate.sua(BOX_DAU + SLOT);
        isolate.giayCpu("1.150", "1.150", "1.150");
        doMay.measure();
        assertThat(doMay.current()).isEqualByComparingTo("1.150");
        assertThat(api.phepDo).hasSize(2);
    }
}
