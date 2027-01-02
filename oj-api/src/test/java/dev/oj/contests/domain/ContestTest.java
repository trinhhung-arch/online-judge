package dev.oj.contests.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContestTest {

    private static final Instant BAT_DAU = Instant.parse("2026-12-26T08:00:00Z");
    private static final Instant KET_THUC = BAT_DAU.plus(Duration.ofHours(5));
    private static final Duration MOT_NANO = Duration.ofNanos(1);

    private static Contest kyThi(Instant batDau, Instant ketThuc, Instant dongBang, int phutPhat) {
        return new Contest(1L, "thi-thu", "Thi thử", ContestFormats.tuMa("ICPC"), batDau, ketThuc,
                dongBang, null, phutPhat, true, true, 2L);
    }

    private static void loi(Instant batDau, Instant ketThuc, Instant dongBang, int phutPhat) {
        assertThatThrownBy(() -> kyThi(batDau, ketThuc, dongBang, phutPhat))
                .as("%s → %s, đóng băng %s, phạt %d", batDau, ketThuc, dongBang, phutPhat)
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static void hopLe(Instant batDau, Instant ketThuc, Instant dongBang, int phutPhat) {
        assertThatCode(() -> kyThi(batDau, ketThuc, dongBang, phutPhat))
                .as("%s → %s, đóng băng %s, phạt %d", batDau, ketThuc, dongBang, phutPhat)
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ AT-15 · bản ghi kỳ thi tự chặn giá trị sai dù không đi qua use-case: kết thúc ≤ bắt đầu, đóng băng ngoài (bắt đầu, kết thúc], phạt âm, thiếu giờ hay thể thức")
    void at15_ban_ghi_tu_chan_gia_tri_sai() {
        loi(BAT_DAU, BAT_DAU, null, 20);
        loi(BAT_DAU, BAT_DAU.minus(MOT_NANO), null, 20);
        loi(BAT_DAU, KET_THUC, BAT_DAU, 20);
        loi(BAT_DAU, KET_THUC, KET_THUC.plus(MOT_NANO), 20);
        loi(BAT_DAU, KET_THUC, null, -1);

        hopLe(BAT_DAU, BAT_DAU.plus(MOT_NANO), null, 0);
        hopLe(BAT_DAU, KET_THUC, BAT_DAU.plus(MOT_NANO), 20);
        hopLe(BAT_DAU, KET_THUC, KET_THUC, 20);

        assertThatThrownBy(() -> kyThi(null, KET_THUC, null, 20))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> kyThi(BAT_DAU, null, null, 20))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Contest(1L, "thi-thu", "Thi thử", null, BAT_DAU, KET_THUC,
                null, null, 20, true, true, 2L)).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("★ KG-10 · mỗi thời điểm thuộc đúng MỘT trạng thái: không hở, không chồng, kể cả lệch một nano giây ở hai mốc")
    void kg10_moi_thoi_diem_dung_mot_trang_thai() {
        Contest c = kyThi(BAT_DAU, KET_THUC, null, 20);

        assertThat(trangThai(c, Instant.MIN)).containsExactly("chưa mở");
        assertThat(trangThai(c, BAT_DAU.minus(MOT_NANO))).containsExactly("chưa mở");
        assertThat(trangThai(c, BAT_DAU)).containsExactly("đang chạy");
        assertThat(trangThai(c, KET_THUC.minus(MOT_NANO))).containsExactly("đang chạy");
        assertThat(trangThai(c, KET_THUC)).containsExactly("đã kết thúc");
        assertThat(trangThai(c, Instant.MAX)).containsExactly("đã kết thúc");
    }

    private static List<String> trangThai(Contest c, Instant luc) {
        List<String> dung = new ArrayList<>();
        if (c.chuaMo(luc)) {
            dung.add("chưa mở");
        }
        if (c.dangChay(luc)) {
            dung.add("đang chạy");
        }
        if (c.daKetThuc(luc)) {
            dung.add("đã kết thúc");
        }
        return dung;
    }
}
