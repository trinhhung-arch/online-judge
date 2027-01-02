package dev.oj.platform.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContestPropertiesTest {

    private static final ContestProperties GOC = AppPropertiesGia.macDinh().contest();

    private static ContestProperties voi(int phutPhatToiDa, Duration daiNhat) {
        return new ContestProperties(GOC.standingsInterval(), GOC.standingsBatchSize(),
                GOC.standingsGrace(), GOC.topSize(), GOC.driftCheckInterval(),
                GOC.driftCheckWindow(), phutPhatToiDa, GOC.neighborhoodSize(), daiNhat);
    }

    private static void khongKhoiDong(int phutPhatToiDa, Duration daiNhat, String phaiNhac) {
        assertThatThrownBy(() -> voi(phutPhatToiDa, daiNhat))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(phaiNhac);
    }

    @Test
    @DisplayName("★ AT-27 · trần thời lượng thiếu hay dưới một ngày, trần phút phạt âm hay vượt cột SMALLINT → ứng dụng không khởi động, câu lỗi gọi đúng tên thuộc tính")
    void at27_tran_sai_thi_khong_khoi_dong() {
        Duration motNgay = Duration.ofDays(1);

        khongKhoiDong(1440, null, "oj.contest.max-duration");
        khongKhoiDong(1440, motNgay.minusSeconds(1), "oj.contest.max-duration");
        khongKhoiDong(-1, motNgay, "oj.contest.penalty-minutes-max");
        khongKhoiDong(Short.MAX_VALUE + 1, motNgay, "oj.contest.penalty-minutes-max");

        assertThatCode(() -> voi(0, motNgay)).doesNotThrowAnyException();
        assertThatCode(() -> voi(Short.MAX_VALUE, motNgay)).doesNotThrowAnyException();
    }
}
