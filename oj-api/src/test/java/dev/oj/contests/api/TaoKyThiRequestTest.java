package dev.oj.contests.api;

import dev.oj.contests.application.usecase.AuthorContestUseCase.Lenh;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class TaoKyThiRequestTest {

    private static Lenh lenh(Integer phutPhat, Boolean batBuocDangKy, Boolean tuCongBo) {
        Instant batDau = Instant.parse("2026-12-26T08:00:00Z");
        return new ContestController.TaoContestRequest("thi-thu", "Thi thử", "ICPC", batDau,
                batDau.plusSeconds(3600), null, phutPhat, batBuocDangKy, tuCongBo).toLenh();
    }

    @Test
    @DisplayName("★ AT-16 · trường bỏ trống lấy mặc định: phạt 20 phút, bắt buộc đăng ký, tự công bố; gửi 0 hay false thì giữ đúng giá trị đã gửi")
    void at16_gia_tri_mac_dinh() {
        assertThat(lenh(null, null, null))
                .extracting(Lenh::penaltyMinutes, Lenh::registrationRequired, Lenh::revealAfterEnd)
                .containsExactly(20, true, true);
        assertThat(lenh(0, false, false))
                .extracting(Lenh::penaltyMinutes, Lenh::registrationRequired, Lenh::revealAfterEnd)
                .containsExactly(0, false, false);
    }
}
