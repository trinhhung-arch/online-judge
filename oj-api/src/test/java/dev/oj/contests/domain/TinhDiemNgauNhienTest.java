package dev.oj.contests.domain;

import dev.oj.contests.domain.ContestFormat.BaiDaCham;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.contests.domain.ContestFormat.TongKet;
import dev.oj.contests.domain.DoiChungTinhDiem.Bai;
import dev.oj.contests.domain.DoiChungTinhDiem.KetQua;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class TinhDiemNgauNhienTest {

    private static final Instant BAT_DAU = Instant.parse("2026-05-01T09:00:00Z");
    private static final Duration THOI_LUONG = Duration.ofHours(5);
    private static final int SO_CHUOI = 400;
    private static final Map<Long, Integer> POINTS = Map.of(1L, 100, 2L, 250, 3L, 7);

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ICPC", "IOI"})
    @DisplayName("★ TD-23 · 400 chuỗi bài ngẫu nhiên: cộng dồn từng bài ra đúng kết quả của cách tính viết lại từ đặc tả")
    void td23_khop_cach_tinh_doc_lap(String theThuc) {
        for (long hat = 0; hat < SO_CHUOI; hat++) {
            List<Bai> cac = chuoi(hat);

            assertThat(gap(kyThi(theThuc), cac)).as("hạt giống %d", hat)
                    .isEqualTo(DoiChungTinhDiem.tinh(theThuc, cac, BAT_DAU, 20, POINTS));
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ICPC", "IOI"})
    @DisplayName("★ TD-24 · lùi lại rồi áp trùng một đoạn bất kỳ (nhịp chạy lại sau khi đứt) → kết quả không đổi")
    void td24_ap_trung_mot_doan_khong_doi_ket_qua(String theThuc) {
        for (long hat = 0; hat < SO_CHUOI; hat++) {
            List<Bai> cac = chuoi(hat);
            Random r = new Random(hat);
            int toi = r.nextInt(cac.size()) + 1;
            int lui = r.nextInt(toi);
            List<Bai> coApTrung = new ArrayList<>(cac.subList(0, toi));
            coApTrung.addAll(cac.subList(lui, cac.size()));

            assertThat(gap(kyThi(theThuc), coApTrung)).as("hạt giống %d, lùi từ %d về %d",
                    hat, toi, lui).isEqualTo(gap(kyThi(theThuc), cac));
        }
    }

    private static List<Bai> chuoi(long hat) {
        return DoiChungTinhDiem.ngauNhien(hat, 60, List.of(11L, 12L, 13L),
                List.copyOf(POINTS.keySet()), BAT_DAU, THOI_LUONG);
    }

    private static Contest kyThi(String theThuc) {
        return new Contest(1L, "thu", "Thi thử", ContestFormats.tuMa(theThuc), BAT_DAU,
                BAT_DAU.plus(THOI_LUONG), null, null, 20, true, true, 1L);
    }

    private static Map<Long, KetQua> gap(Contest kyThi, List<Bai> theoThuTuApDung) {
        ContestFormat format = kyThi.format();
        Map<Long, Map<Long, KetQuaDe>> theoNguoi = new TreeMap<>();
        for (Bai b : theoThuTuApDung) {
            var theoDe = theoNguoi.computeIfAbsent(b.nguoi(), k -> new TreeMap<>());
            KetQuaDe truoc = theoDe.getOrDefault(b.de(), KetQuaDe.trong(b.de()));
            theoDe.put(b.de(), format.apDung(truoc, new BaiDaCham(b.id(), b.nguoi(), b.de(),
                    b.verdict(), b.diem(), b.thang(), POINTS.get(b.de()), b.luc()), kyThi));
        }
        Map<Long, KetQua> bang = new TreeMap<>();
        theoNguoi.forEach((nguoi, theoDe) -> {
            TongKet tong = format.tongHop(theoDe.values());
            bang.put(nguoi, new KetQua(tong.tongDiem(),
                    format.penaltyGiay(theoDe.values(), kyThi), tong.soBaiDat(),
                    tong.lanGhiDiemCuoi()));
        });
        return bang;
    }
}
