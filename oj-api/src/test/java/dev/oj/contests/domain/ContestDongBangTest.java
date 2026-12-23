package dev.oj.contests.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ContestDongBangTest {

    private static final Instant BAT_DAU = Instant.parse("2026-05-01T09:00:00Z");
    private static final Instant KET_THUC = BAT_DAU.plus(Duration.ofHours(5));
    private static final Instant DONG_BANG = BAT_DAU.plus(Duration.ofHours(4));

    private static Contest kyThi(Instant dongBang, Instant congBo) {
        return new Contest(1L, "thu", "Thi thử", new IcpcFormat(), BAT_DAU, KET_THUC, dongBang,
                congBo, 20, true, true, 1L);
    }

    @Test
    @DisplayName("★ DB-16 · đóng băng từ đúng freeze_at, kéo qua giờ kết thúc, tới khi công bố mới thôi")
    void db16_khoang_dong_bang() {
        Contest c = kyThi(DONG_BANG, null);

        assertThat(c.dangDongBang(DONG_BANG.minusNanos(1))).isFalse();
        assertThat(c.dangDongBang(DONG_BANG)).isTrue();
        assertThat(c.dangDongBang(KET_THUC)).isTrue();
        assertThat(c.dangDongBang(KET_THUC.plus(Duration.ofDays(30)))).isTrue();
        assertThat(kyThi(DONG_BANG, KET_THUC).dangDongBang(KET_THUC.plusSeconds(1))).isFalse();
        assertThat(kyThi(null, null).dangDongBang(KET_THUC)).isFalse();
    }

    @Test
    @DisplayName("DB-17 · freeze_at phải sau giờ bắt đầu và không quá giờ kết thúc; đúng giờ kết thúc thì được")
    void db17_bien_cua_gio_dong_bang() {
        assertThatIllegalArgumentException().isThrownBy(() -> kyThi(BAT_DAU, null));
        assertThatIllegalArgumentException().isThrownBy(() -> kyThi(KET_THUC.plusNanos(1), null));
        assertThat(kyThi(BAT_DAU.plusNanos(1), null).dangDongBang(BAT_DAU)).isFalse();
        assertThat(kyThi(KET_THUC, null).dangDongBang(KET_THUC.minusNanos(1))).isFalse();
        assertThat(kyThi(KET_THUC, null).dangDongBang(KET_THUC)).isTrue();
    }
}
