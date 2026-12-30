package dev.oj.judging.api;

import dev.oj.contract.Verdict;
import dev.oj.judging.api.VerdictExplainer.Facts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class VerdictExplainerTest {

    @ParameterizedTest
    @EnumSource(Verdict.class)
    @DisplayName("★ U3 — bảy trên bảy verdict đều nói được lý do")
    void bay_tren_bay_giai_thich_duoc(Verdict verdict) {
        String text = VerdictExplainer.explain(verdict, Facts.none());
        assertThat(text).isNotBlank();
        assertThat(text.length())
                .as("một câu giải thích dưới 20 ký tự thì chỉ là chữ viết tắt viết dài ra")
                .isGreaterThan(20);
    }

    @Test
    @DisplayName("★ TLE nói rõ ĐO ĐƯỢC BAO NHIÊU trên GIỚI HẠN BAO NHIÊU")
    void tle_noi_hai_con_so() {
        String text = VerdictExplainer.explain(Verdict.TLE,
                new Facts(2030, 2000, null, null, null, null, null));
        assertThat(text).contains("2.03s", "2.00s");
    }

    @Test
    @DisplayName("★ TLE sát hạn và TLE gấp nhiều lần cho lời khuyên khác nhau")
    void tle_sat_han_khac_tle_vuot_xa() {
        String satHan = VerdictExplainer.explain(Verdict.TLE,
                new Facts(2100, 2000, null, null, null, null, null));
        String vuotXa = VerdictExplainer.explain(Verdict.TLE,
                new Facts(9000, 2000, null, null, null, null, null));

        assertThat(satHan).contains("hằng số");
        assertThat(vuotXa).contains("độ phức tạp");
        assertThat(satHan).isNotEqualTo(vuotXa);
    }

    @ParameterizedTest(name = "CPU {0} ms, đồng hồ {1} ms trên hạn 1000 ms")
    @CsvSource({"0, 2010, true", "300, 2010, true", "990, 2010, true", "1010, 1300, false", "1400, 2010, false"})
    @DisplayName("★ XQ-21 · TLE vì ngồi chờ thì nói là chờ, không khuyên tối ưu; TLE vì tính lâu giữ lời khuyên cũ; không in thêm số đo nào")
    void tle_ngoi_cho_khac_tle_tinh_lau(int cpuMs, int dongHoMs, boolean ngoiCho) {
        String text = VerdictExplainer.explain(Verdict.TLE, new Facts(cpuMs, 1000, null, null, null, null,
                "TO signal=9 cpu=" + cpuMs + "ms wall=" + dongHoMs + "ms mem=3000KB"));

        assertThat(text.contains("chờ quá lâu")).isEqualTo(ngoiCho);
        assertThat(text.contains("hằng số")).isNotEqualTo(ngoiCho);
        assertThat(text).contains(RuntimeFormatter.seconds(cpuMs) + " / 1.00s")
                .doesNotContain("2010", "2.01", "1.30", "3000");
    }

    @Test
    @DisplayName("★ RE dịch tín hiệu sang câu người đọc được")
    void re_dich_tin_hieu() {
        assertThat(explainRe("SG exit=0 signal=11 cpu=3ms")).contains("SIGSEGV", "ngoài phạm vi");
        assertThat(explainRe("SG signal=8 cpu=1ms")).contains("SIGFPE", "chia cho 0");
        assertThat(explainRe("SG signal=6 cpu=1ms")).contains("SIGABRT");
    }

    @Test
    @DisplayName("tín hiệu lạ không bị đoán bừa thành một nguyên nhân cụ thể")
    void tin_hieu_la_khong_doan_bua() {
        assertThat(explainRe("SG signal=31 cpu=1ms"))
                .contains("tín hiệu 31")
                .doesNotContain("SIGSEGV", "mảng");
    }

    @Test
    @DisplayName("RE không có tín hiệu thì giải thích theo mã thoát")
    void re_khong_co_tin_hieu() {
        assertThat(VerdictExplainer.explain(Verdict.RE, Facts.none()))
                .contains("mã thoát khác 0");
    }

    @Test
    @DisplayName("★ feedback_level NONE: không lộ số thứ tự test, và câu chữ tự đổi giọng")
    void wa_ton_trong_feedback_level() {
        String an = VerdictExplainer.explain(Verdict.WA, Facts.none());
        String hien = VerdictExplainer.explain(Verdict.WA,
                new Facts(null, null, null, null, 7, null, null));

        assertThat(an).doesNotContain("test 7").contains("không công bố");
        assertThat(hien).contains("test 7");
    }

    @Test
    @DisplayName("★ SEC3 — isolateStatus không bao giờ lọt nguyên văn ra câu giải thích")
    void khong_lot_isolate_status_nguyen_van() {
        String doc = "XX message:open(\"/var/local/lib/isolate/3/box/input.txt\") signal=11";
        for (Verdict verdict : Verdict.values()) {
            String text = VerdictExplainer.explain(verdict,
                    new Facts(1, 2, 3, 4, 5, 6, doc));
            assertThat(text)
                    .as("verdict %s làm rò đường dẫn trong box", verdict)
                    .doesNotContain("/box", "isolate", "input.txt");
        }
    }

    @Test
    @DisplayName("★ IE nói rõ ĐÂY KHÔNG PHẢI LỖI CỦA BẠN, kèm mã sự cố tra được")
    void ie_khong_do_loi_thi_sinh() {
        String text = VerdictExplainer.explain(Verdict.IE,
                new Facts(null, null, null, null, null, null, "XX message:box hỏng"));
        assertThat(text).contains("không phải lỗi bài của bạn", "IE-");
        assertThat(text)
                .as("XK-07 · IE chỉ tới người nộp khi đã hết lượt tự chấm lại — không hứa thêm lượt nào")
                .contains("đã tự chấm lại", "Hãy nộp lại")
                .doesNotContain("sẽ tự chấm lại");
    }

    @Test
    @DisplayName("mã sự cố ổn định giữa hai lần gọi")
    void ma_su_co_on_dinh() {
        Facts facts = new Facts(null, null, null, null, null, null, "XX message:cùng một lỗi");
        assertThat(VerdictExplainer.explain(Verdict.IE, facts))
                .isEqualTo(VerdictExplainer.explain(Verdict.IE, facts));
    }

    private static String explainRe(String isolateStatus) {
        return VerdictExplainer.explain(Verdict.RE,
                new Facts(null, null, null, null, null, null, isolateStatus));
    }
}
