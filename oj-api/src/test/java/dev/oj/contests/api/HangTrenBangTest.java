package dev.oj.contests.api;

import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.application.port.StandingsReader.DongCoHang;
import dev.oj.contests.application.usecase.GetStandingsUseCase;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.IcpcFormat;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HangTrenBangTest {

    private static final Instant BAT_DAU = Instant.parse("2026-05-01T09:00:00Z");
    private static final Contest KY_THI = new Contest(9L, "thu", "Thi thử", new IcpcFormat(),
            BAT_DAU, BAT_DAU.plus(Duration.ofHours(5)), null, null, 20, true, true, 1L);

    private static StandingsReader.Dong dong(long nguoi, int diem, int phat, Integer giayCuoi) {
        return new StandingsReader.Dong(nguoi, "u" + nguoi, "Người " + nguoi, diem, phat, diem,
                giayCuoi == null ? null : BAT_DAU.plusSeconds(giayCuoi), 0);
    }

    private static List<Integer> hang(StandingsReader.Dong... top) {
        return ContestResponses.BangXepHang.tu(new GetStandingsUseCase.BangXepHang(KY_THI, false,
                null, List.of(top), null, null, List.of())).top().stream()
                .map(ContestResponses.Dong::hang).toList();
    }

    @Test
    @DisplayName("★ BX-30 · đồng hạng thì cùng số, người sau nhảy cóc: 1, 2, 2, 4 — khác một trong ba khoá xếp hạng là khác hạng")
    void bx30_dong_hang() {
        assertThat(hang(dong(1, 2, 60, 10), dong(2, 1, 60, 10), dong(3, 1, 60, 10),
                dong(4, 1, 60, 11))).containsExactly(1, 2, 2, 4);
        assertThat(hang(dong(1, 1, 60, 10), dong(2, 1, 120, 10))).containsExactly(1, 2);
        assertThat(hang(dong(1, 0, 0, null), dong(2, 0, 0, null), dong(3, 0, 0, null)))
                .containsExactly(1, 1, 1);
        assertThat(hang(dong(1, 1, 0, 0), dong(2, 1, 0, null))).containsExactly(1, 2);
        assertThat(hang()).isEmpty();
    }

    @Test
    @DisplayName("BX-30 · dòng của mình và vùng quanh mình giữ hạng do truy vấn trả về, không đánh số lại từ 1")
    void bx30_vung_quanh_giu_hang() {
        StandingsReader.Dong toi = dong(7, 1, 60, 10);
        var kq = ContestResponses.BangXepHang.tu(new GetStandingsUseCase.BangXepHang(KY_THI, true,
                BAT_DAU, List.of(dong(1, 5, 60, 10)), toi, 120,
                List.of(new DongCoHang(dong(6, 1, 60, 9), 119), new DongCoHang(toi, 120))));

        assertThat(kq.quanhToi()).extracting(ContestResponses.Dong::hang).containsExactly(119, 120);
        assertThat(kq.cuaToi().hang()).isEqualTo(120);
        assertThat(kq.hangCuaToi()).isEqualTo(120);
        assertThat(kq.dongBang()).isTrue();
    }
}
