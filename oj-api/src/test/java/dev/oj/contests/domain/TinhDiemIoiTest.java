package dev.oj.contests.domain;

import dev.oj.contests.domain.ContestFormat.BaiDaCham;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.contests.domain.ContestFormat.TongKet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TinhDiemIoiTest {

    private static final Instant BAT_DAU = Instant.parse("2026-05-01T09:00:00Z");
    private static final Contest KY_THI = new Contest(1L, "thu", "Thi thử", new IoiFormat(),
            BAT_DAU, BAT_DAU.plus(Duration.ofHours(5)), null, null, 20, true, true, 1L);

    private final IoiFormat format = new IoiFormat();

    private static BaiDaCham bai(long id, int diem, int thang, int points, int giay) {
        return new BaiDaCham(id, 7L, 1L, diem == thang ? "AC" : "WA", diem, thang, points,
                BAT_DAU.plusSeconds(giay));
    }

    private static KetQuaDe chay(BaiDaCham... cac) {
        KetQuaDe kq = KetQuaDe.trong(1L);
        for (BaiDaCham b : cac) {
            kq = new IoiFormat().apDung(kq, b, KY_THI);
        }
        return kq;
    }

    @ParameterizedTest(name = "{0}/{1} ở đề {2} điểm → {3}")
    @CsvSource({"100, 100, 1, 1", "2, 3, 100, 66", "1, 7, 7, 1", "6, 7, 10, 8",
            "100, 100, 2147483647, 2147483647", "99, 100, 2147483647, 2126008810"})
    @DisplayName("★ TD-18 · bảng quy đổi ⌊điểm × points / thang⌋, tới points lớn nhất mà cột chứa được")
    void td18_bang_quy_doi(int diem, int thang, int points, int mongDoi) {
        assertThat(chay(bai(1, diem, thang, points, 60)).diemCaoNhat()).isEqualTo(mongDoi);
    }

    @ParameterizedTest(name = "{0}/{1} ở đề {2} điểm")
    @CsvSource({"0, 100, 100", "1, 100, 1", "99, 100, 1"})
    @DisplayName("★ TD-19 · bài ĐẦU TIÊN của một đề được 0 điểm (hoặc quy đổi tròn xuống 0): không có mốc thời gian, không đếm là đề có điểm, vẫn đẩy mốc bài đã tính")
    void td19_bai_dau_khong_diem(int diem, int thang, int points) {
        KetQuaDe kq = chay(bai(4, diem, thang, points, 600));

        assertThat(kq).isEqualTo(new KetQuaDe(1L, 0, 0, null, null, 4L));
        assertThat(format.tongHop(List.of(kq))).isEqualTo(TongKet.TRONG);
    }

    @Test
    @DisplayName("★ TD-19 · 0 điểm rồi có điểm: điểm và mốc lấy theo bài có điểm")
    void td19_khong_diem_roi_co_diem() {
        KetQuaDe kq = chay(bai(1, 0, 100, 100, 300), bai(2, 0, 100, 100, 600),
                bai(3, 40, 100, 100, 900));

        assertThat(kq).isEqualTo(new KetQuaDe(1L, 40, 0, BAT_DAU.plusSeconds(900), 3L, 3L));
    }

    @Test
    @DisplayName("★ TD-20 · điểm thô cao hơn nhưng quy đổi ra bằng nhau → giữ mốc của bài đầu, không bị lùi thời gian")
    void td20_quy_doi_ra_bang_nhau_thi_giu_moc_dau() {
        KetQuaDe kq = chay(bai(1, 34, 100, 3, 600), bai(2, 66, 100, 3, 1800));

        assertThat(kq.diemCaoNhat()).isEqualTo(1);
        assertThat(kq.baiDatId()).isEqualTo(1L);
        assertThat(kq.datLuc()).isEqualTo(BAT_DAU.plusSeconds(600));
    }

    @Test
    @DisplayName("TD-21 · điểm lên rồi xuống rồi lên: giữ lần cao nhất và mốc của đúng lần ấy")
    void td21_len_xuong_len() {
        KetQuaDe kq = chay(bai(1, 40, 100, 100, 100), bai(2, 90, 100, 100, 200),
                bai(3, 10, 100, 100, 300), bai(4, 90, 100, 100, 400), bai(5, 0, 100, 100, 500));

        assertThat(kq).isEqualTo(new KetQuaDe(1L, 90, 0, BAT_DAU.plusSeconds(200), 2L, 5L));
    }

    @Test
    @DisplayName("TD-22 · lần ghi điểm cuối chỉ nhìn đề CÓ điểm; chưa có đề nào thì tổng kết trống")
    void td22_lan_ghi_diem_cuoi() {
        KetQuaDe coDiem = chay(bai(1, 50, 100, 100, 600));

        assertThat(format.tongHop(List.of(KetQuaDe.trong(2L), coDiem)))
                .isEqualTo(new TongKet(50, 0, 1, BAT_DAU.plusSeconds(600)));
        assertThat(format.tongHop(List.of())).isEqualTo(TongKet.TRONG);
    }
}
