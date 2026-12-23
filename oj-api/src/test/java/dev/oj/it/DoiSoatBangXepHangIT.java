package dev.oj.it;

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
