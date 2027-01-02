package dev.oj.contests.application.usecase;

import dev.oj.contests.api.ContestResponses;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormats;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GetContestUseCaseTest {

    private static final Instant BAT_DAU = Instant.parse("2026-12-24T09:00:00Z");

    @Test
    @DisplayName("★ FR-CON-03 · tải trang đúng lúc mở đề: trạng thái, danh sách đề và giờ máy chủ khớp nhau")
    void tai_dung_luc_mo_de() {
        ContestRepository contests = mock(ContestRepository.class);
        when(contests.timTheoSlug("k1")).thenReturn(Optional.of(new Contest(5L, "k1", "Thi thử",
                ContestFormats.tuMa("ICPC"), BAT_DAU, BAT_DAU.plus(Duration.ofHours(5)), null, null,
                20, false, true, 1L)));
        when(contests.deCua(5L)).thenReturn(
                List.of(new ContestRepository.DeCuaContest(9L, "X1", "A", 100, false)));
        // Giờ mở đề rơi đúng vào giữa hai lần đọc đồng hồ.
        Clock dongHo = mock(Clock.class);
        when(dongHo.instant()).thenReturn(BAT_DAU.minusMillis(1), BAT_DAU);
        var xem = new GetContestUseCase(() -> new CurrentUser(7L, "an", Role.USER), contests, dongHo);

        var truoc = ContestResponses.ChiTiet.tu(xem.theoSlug("k1"));
        assertThat(truoc.trangThai()).isEqualTo("SAP_DIEN_RA");
        assertThat(truoc.cacDe()).isEmpty();
        assertThat(truoc.bayGio()).isEqualTo(BAT_DAU.minusMillis(1));

        var dungGio = ContestResponses.ChiTiet.tu(xem.theoSlug("k1"));
        assertThat(dungGio.trangThai()).isEqualTo("DANG_CHAY");
        assertThat(dungGio.cacDe()).hasSize(1);
        assertThat(dungGio.bayGio()).isEqualTo(BAT_DAU);
    }

    @Test
    @DisplayName("★ BM-122 · chủ kỳ thi xem trước được đề khi còn là SETTER; bị hạ xuống USER thì phải đợi giờ mở như mọi người")
    void chu_ky_thi_bi_ha_vai_tro() {
        ContestRepository contests = mock(ContestRepository.class);
        when(contests.timTheoSlug("k1")).thenReturn(Optional.of(new Contest(5L, "k1", "Thi thử",
                ContestFormats.tuMa("ICPC"), BAT_DAU, BAT_DAU.plus(Duration.ofHours(5)), null, null,
                20, false, true, 1L)));
        when(contests.deCua(5L)).thenReturn(
                List.of(new ContestRepository.DeCuaContest(9L, "X1", "A", 100, false)));
        Clock truocGio = Clock.fixed(BAT_DAU.minusSeconds(60), ZoneOffset.UTC);

        var conLaSetter = new GetContestUseCase(() -> new CurrentUser(1L, "chu", Role.SETTER), contests, truocGio).theoSlug("k1");
        assertThat(conLaSetter.cacDe()).hasSize(1);
        assertThat(conLaSetter.duocSoan()).isTrue();

        var biHa = new GetContestUseCase(() -> new CurrentUser(1L, "chu", Role.USER), contests, truocGio).theoSlug("k1");
        assertThat(biHa.cacDe()).isEmpty();
        assertThat(biHa.duocSoan()).isFalse();
    }
}
