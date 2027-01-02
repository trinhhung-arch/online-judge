package dev.oj.it;

import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DoiSoatBangXepHangIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired StandingsDriftCheckJob drift;
    @Autowired RebuildStandingsJob dungLai;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long dangThi() {
        return du.kyThi("ICPC", truoc(180), bayGio.plusSeconds(3600), null, true);
    }

    private int[] doiSoat(long id) {
        drift.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));
        return jdbc.sql("""
                SELECT rows_mismatched, rows_checked FROM standings_drift_checks
                 WHERE contest_id = :c ORDER BY id DESC LIMIT 1
                """).param("c", id)
                .query((rs, i) -> new int[]{rs.getInt(1), rs.getInt(2)}).single();
    }

    @Test
    @DisplayName("★ DS-26 · hai kỳ thi, một lệch một đúng → bảng điều khiển báo đúng kỳ thi lệch, soát kỳ thi kia không xoá mất; dựng lại xong thì về 0")
    void ds26_so_bao_lech_theo_tung_ky_thi() {
        long lech = du.kyThi("ICPC", truoc(180), truoc(10), null, true);
        long dung = du.kyThi("ICPC", truoc(170), truoc(9), null, true);
        long a = du.nguoi("nguoi-a");
        du.nop(lech, a, PROBLEM_ID, "AC", 100, truoc(100));
        du.nop(dung, a, PROBLEM_ID, "AC", 100, truoc(100));
        updater.nhip();
        updater.nhip();
        jdbc.sql("DELETE FROM contest_standings WHERE contest_id = :c").param("c", lech).update();

        assertThat(doiSoat(lech)[0]).isEqualTo(1);
        assertThat(doiSoat(dung)[0]).isZero();
        assertThat(kyThiLechTrenBangDieuKhien())
                .isEqualTo(Map.of(du.doc(lech).slug(), 1L));

        dungLai.chay(new JobContextGia(Map.of("contestId", lech), ADMIN_ID));
        updater.nhip();
        assertThat(kyThiLechTrenBangDieuKhien()).isEmpty();
    }

    @Test
    @DisplayName("DS-26 · kỳ thi đã ra khỏi cửa sổ đối soát thì không còn ai soát lại nó → số lệch cũ không nằm lại mãi")
    void ds26_ra_khoi_cua_so_thi_thoi_bao() {
        long id = dangThi();
        du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, truoc(20));
        doiSoat(id);
        assertThat(kyThiLechTrenBangDieuKhien()).hasSize(1);

        jdbc.sql("""
                UPDATE contests SET starts_at = now() - interval '9 days',
                                    ends_at = now() - interval '8 days' WHERE id = :c
                """).param("c", id).update();
        assertThat(kyThiLechTrenBangDieuKhien()).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Long> kyThiLechTrenBangDieuKhien() {
        Map<String, Object> so = du.bangDieuKhien();
        var kyThiLech = (Map<String, Long>) so.get("kyThiLech");
        assertThat(so.get("drift")).as("tổng")
                .isEqualTo(kyThiLech.values().stream().mapToLong(Long::longValue).sum());
        return kyThiLech;
    }

    @Test
    @DisplayName("DS-15 · đối soát: số dòng lệch không thể lớn hơn số dòng đã kiểm")
    void ds15_lech_khong_the_hon_kiem() {
        long id = dangThi();
        du.nop(id, du.nguoi("chua-len-bang"), PROBLEM_ID, "AC", 100, truoc(60));
        jdbc.sql("INSERT INTO contest_standings (contest_id, user_id) VALUES (:c, :u)")
                .param("c", id).param("u", USER_ID).update();

        int[] lechTrenKiem = doiSoat(id);

        assertThat(lechTrenKiem[0]).isLessThanOrEqualTo(lechTrenKiem[1]);
    }

    @Test
    @DisplayName("★ DS-16 · đang thi, một bài còn đang chấm nên bài sau nó đứng chờ (đúng thiết kế) → đối soát không được báo DRIFT")
    void ds16_khong_bao_lech_gia() {
        long id = dangThi();
        du.nopCho(id, du.nguoi("dang-cham"), PROBLEM_ID, truoc(10));
        du.nop(id, du.nguoi("dung-cho"), PROBLEM_ID, "AC", 100, truoc(9));
        assertThat(updater.capNhat(du.doc(id))).isZero();

        assertThat(doiSoat(id)[0]).isZero();
    }

    @Test
    @DisplayName("★ DS-17 · giờ ghi điểm cuối bị sai làm đảo hạng hai người → đối soát phải thấy")
    void ds17_gio_ghi_diem_cuoi_sai() {
        long id = dangThi();
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        du.nop(id, a, PROBLEM_ID, "AC", 100, truoc(60));
        du.nop(id, b, PROBLEM_ID, "AC", 100, truoc(60).plusSeconds(20));
        updater.capNhat(du.doc(id));
        jdbc.sql("""
                UPDATE contest_standings SET last_scoring_at = now()
                 WHERE contest_id = :c AND user_id = :u
                """).param("c", id).param("u", a).update();
        assertThat(bang.hang(id, a, false)).as("hạng đã bị đảo").hasValue(2);

        assertThat(doiSoat(id)[0]).isPositive();
    }

    @Test
    @DisplayName("★ DS-23 · đang thi mà bảng đứng im: bài chấm xong từ 20 phút trước vẫn chưa lên bảng → đối soát phải báo lệch")
    void ds23_bang_dung_im_van_bi_bao() {
        long id = dangThi();
        du.nop(id, du.nguoi("nguoi-a"), PROBLEM_ID, "AC", 100, truoc(20));
        du.nopCho(id, du.nguoi("nguoi-b"), PROBLEM_ID, truoc(1));

        assertThat(doiSoat(id)[0]).isEqualTo(1);
    }

    @Test
    @DisplayName("★ DS-24 · hàng chờ dài: bài nộp 20 phút trước vừa chấm xong, nhịp cập nhật chưa kịp chạy → đối soát không được báo lệch")
    void ds24_bai_vua_cham_xong_chua_kip_len_bang() {
        long id = dangThi();
        long bai = du.nopCho(id, du.nguoi("nguoi-a"), PROBLEM_ID, truoc(20));
        du.cham(bai, "AC", 100);

        assertThat(doiSoat(id)[0]).isZero();
    }
}
