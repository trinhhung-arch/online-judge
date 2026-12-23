package dev.oj.contests.domain;

import dev.oj.contests.domain.ContestFormat.BaiDaCham;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.contests.domain.ContestFormat.TongKet;
import dev.oj.contract.Verdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TinhDiemIcpcTest {

    private static final Instant BAT_DAU = Instant.parse("2026-05-01T09:00:00Z");
    private static final Duration THOI_LUONG = Duration.ofHours(5);

    private static final Map<Verdict, Integer> LAN_SAI_CONG_THEM = Map.of(
            Verdict.AC, 0, Verdict.WA, 1, Verdict.TLE, 1, Verdict.MLE, 1, Verdict.RE, 1,
            Verdict.CE, 0, Verdict.IE, 0);

    private final IcpcFormat format = new IcpcFormat();

    private static Contest kyThi(int phutPhat) {
        return new Contest(1L, "thu", "Thi thử", new IcpcFormat(), BAT_DAU,
                BAT_DAU.plus(THOI_LUONG), null, null, phutPhat, true, true, 1L);
    }

    private static BaiDaCham bai(long id, long de, String verdict, Instant luc) {
        int diem = "AC".equals(verdict) ? 100 : 0;
        return new BaiDaCham(id, 7L, de, verdict, diem, 100, 100, luc);
    }

    private KetQuaDe chay(long de, BaiDaCham... cac) {
        KetQuaDe kq = KetQuaDe.trong(de);
        for (BaiDaCham b : cac) {
            kq = format.apDung(kq, b, kyThi(20));
        }
        return kq;
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Verdict.class)
    @DisplayName("★ TD-08 · mỗi verdict đã được xếp loại: đạt, tính lần sai, hay bỏ qua — verdict mới thêm vào thì ca này đỏ")
    void td08_bang_verdict(Verdict verdict) {
        KetQuaDe kq = chay(1L, bai(5, 1L, verdict.name(), BAT_DAU.plusSeconds(600)));

        assertThat(LAN_SAI_CONG_THEM).as("chưa xếp loại verdict này cho ICPC").containsKey(verdict);
        assertThat(kq.soLanSaiTruocKhiDat()).isEqualTo(LAN_SAI_CONG_THEM.get(verdict));
        assertThat(kq.daDat()).isEqualTo(verdict == Verdict.AC);
        assertThat(kq.diemCaoNhat()).isEqualTo(verdict == Verdict.AC ? 1 : 0);
        assertThat(kq.baiCuoiDaTinh()).as("bài nào cũng đẩy mốc, kể cả CE và IE").isEqualTo(5L);
    }

    @ParameterizedTest(name = "AC sau {0} ms → phạt {1} giây")
    @CsvSource({"0, 0", "1, 0", "59999, 0", "60000, 60", "119999, 60", "120000, 120",
            "17999999, 17940"})
    @DisplayName("★ TD-09 · AC đúng lúc mở đề tới mili giây cuối cùng: phạt là số phút tròn xuống")
    void td09_moc_thoi_gian(long mili, int phat) {
        KetQuaDe kq = chay(1L, bai(1, 1L, "AC", BAT_DAU.plusMillis(mili)));

        assertThat(format.penaltyGiay(List.of(kq), kyThi(20))).isEqualTo(phat);
    }

    @ParameterizedTest(name = "phạt {0} phút mỗi lần sai → {1} giây")
    @CsvSource({"0, 600", "1, 780", "1440, 259800"})
    @DisplayName("TD-26 · phút phạt nhỏ nhất và lớn nhất mà một kỳ thi được đặt: ba lần sai rồi AC ở phút 10")
    void td26_bien_phut_phat(int phutPhat, int phat) {
        KetQuaDe kq = chay(1L, bai(1, 1L, "WA", BAT_DAU.plusSeconds(60)),
                bai(2, 1L, "RE", BAT_DAU.plusSeconds(120)),
                bai(3, 1L, "MLE", BAT_DAU.plusSeconds(180)),
                bai(4, 1L, "AC", BAT_DAU.plusSeconds(600)));

        assertThat(format.penaltyGiay(List.of(kq), kyThi(phutPhat))).isEqualTo(phat);
    }

    @Test
    @DisplayName("TD-10 · đồng hồ hai máy lệch nên bài AC mang giờ TRƯỚC lúc bắt đầu → phạt 0, không âm")
    void td10_bai_mang_gio_truoc_luc_bat_dau() {
        KetQuaDe kq = chay(1L, bai(1, 1L, "AC", BAT_DAU.minusSeconds(90)));

        assertThat(format.penaltyGiay(List.of(kq), kyThi(20))).isZero();
        assertThat(format.tongHop(List.of(kq)).soBaiDat()).isEqualTo(1);
    }

    @Test
    @DisplayName("TD-11 · phạt vượt trần số nguyên thì dừng ở trần, không tràn thành số âm rồi nhảy lên đầu bảng")
    void td11_phat_khong_tran_so() {
        KetQuaDe saiRatNhieu = new KetQuaDe(1L, 1, 30_000, BAT_DAU.plusSeconds(60), 1L, 1L);

        assertThat(format.penaltyGiay(List.of(saiRatNhieu), kyThi(1440)))
                .isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("★ TD-12 · nhiều đề: phạt cộng dồn các đề ĐÃ đạt, lần sai ở đề chưa đạt không tính")
    void td12_phat_cong_don_cac_de_da_dat() {
        KetQuaDe a = chay(1L, bai(1, 1L, "WA", BAT_DAU.plusSeconds(300)),
                bai(2, 1L, "AC", BAT_DAU.plusSeconds(630)));
        KetQuaDe b = chay(2L, bai(3, 2L, "WA", BAT_DAU.plusSeconds(700)),
                bai(4, 2L, "RE", BAT_DAU.plusSeconds(800)));
        KetQuaDe c = chay(3L, bai(5, 3L, "AC", BAT_DAU.plusSeconds(2400)));

        assertThat(format.penaltyGiay(List.of(a, b, c), kyThi(20)))
                .isEqualTo((10 + 20 + 40) * 60);
        assertThat(format.tongHop(List.of(a, b, c)))
                .isEqualTo(new TongKet(2, 0, 2, BAT_DAU.plusSeconds(2400)));
    }

    @Test
    @DisplayName("TD-13 · lần ghi điểm cuối là AC muộn nhất, không phụ thuộc thứ tự các đề được đưa vào")
    void td13_lan_ghi_diem_cuoi() {
        KetQuaDe som = chay(1L, bai(1, 1L, "AC", BAT_DAU.plusSeconds(600)));
        KetQuaDe muon = chay(2L, bai(2, 2L, "AC", BAT_DAU.plusSeconds(900)));
        KetQuaDe chuaDat = chay(3L, bai(3, 3L, "WA", BAT_DAU.plusSeconds(1200)));

        assertThat(format.tongHop(List.of(som, muon, chuaDat)))
                .isEqualTo(format.tongHop(List.of(chuaDat, muon, som)))
                .extracting(TongKet::lanGhiDiemCuoi).isEqualTo(BAT_DAU.plusSeconds(900));
    }

    @Test
    @DisplayName("TD-14 · chưa có đề nào → tổng kết trống, phạt 0")
    void td14_chua_co_de_nao() {
        assertThat(format.tongHop(List.of())).isEqualTo(TongKet.TRONG);
        assertThat(format.penaltyGiay(List.of(), kyThi(20))).isZero();
    }

    @Test
    @DisplayName("★ TD-15 · bài có id không vượt mốc đã tính thì bị bỏ qua, kể cả khi nó là AC")
    void td15_bai_cu_hon_moc_bi_bo_qua() {
        KetQuaDe daTinhToiBaiSo9 = chay(1L, bai(9, 1L, "WA", BAT_DAU.plusSeconds(900)));

        assertThat(format.apDung(daTinhToiBaiSo9, bai(8, 1L, "AC", BAT_DAU.plusSeconds(800)),
                kyThi(20))).isEqualTo(daTinhToiBaiSo9);
        assertThat(format.apDung(daTinhToiBaiSo9, bai(9, 1L, "AC", BAT_DAU.plusSeconds(900)),
                kyThi(20))).isEqualTo(daTinhToiBaiSo9);
    }

    @Test
    @DisplayName("TD-16 · ICPC không nhìn điểm từng phần: WA 99/100 vẫn là sai, đề gắn 500 điểm vẫn tính một đề")
    void td16_khong_nhin_diem_tung_phan() {
        Instant luc = BAT_DAU.plusSeconds(600);
        KetQuaDe wa = format.apDung(KetQuaDe.trong(1L),
                new BaiDaCham(1, 7L, 1L, "WA", 99, 100, 500, luc), kyThi(20));
        KetQuaDe ac = format.apDung(wa, new BaiDaCham(2, 7L, 1L, "AC", 100, 100, 500, luc),
                kyThi(20));

        assertThat(wa.daDat()).isFalse();
        assertThat(wa.diemCaoNhat()).isZero();
        assertThat(format.tongHop(List.of(ac)).tongDiem()).isEqualTo(1);
    }

    @Test
    @DisplayName("TD-17 · đề đã đạt rồi thì bài nộp thêm chỉ đẩy mốc, mọi con số khác đứng yên")
    void td17_nop_them_sau_khi_dat() {
        KetQuaDe dat = chay(1L, bai(1, 1L, "WA", BAT_DAU.plusSeconds(60)),
                bai(2, 1L, "AC", BAT_DAU.plusSeconds(600)));

        for (Verdict v : Verdict.values()) {
            KetQuaDe sau = format.apDung(dat, bai(7, 1L, v.name(), BAT_DAU.plusSeconds(900)),
                    kyThi(20));
            assertThat(sau).as("nộp thêm bài %s", v).isEqualTo(new KetQuaDe(1L, 1, 1,
                    BAT_DAU.plusSeconds(600), 2L, 7L));
        }
    }
}
