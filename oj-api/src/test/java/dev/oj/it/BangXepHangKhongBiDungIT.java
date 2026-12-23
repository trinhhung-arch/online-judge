package dev.oj.it;

import dev.oj.contests.application.FreezeStandingsScheduler;
import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader.Dong;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BangXepHangKhongBiDungIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsUpdater updater;
    @Autowired FreezeStandingsScheduler freeze;
    @Autowired StandingsDriftCheckJob drift;
    @Autowired RebuildStandingsJob rebuild;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private Instant truoc(int phut) {
        return bayGio.minus(Duration.ofMinutes(phut));
    }

    private long dangThi(String theThuc, Instant dongBang) {
        return du.kyThi(theThuc, truoc(180), bayGio.plusSeconds(3600), dongBang, true);
    }

    private long vuaKetThuc(String theThuc) {
        return du.kyThi(theThuc, truoc(180), truoc(10), null, true);
    }

    private int[] doiSoat(long id) {
        drift.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));
        return jdbc.sql("""
                SELECT rows_mismatched, rows_checked FROM standings_drift_checks
                 WHERE contest_id = :c ORDER BY id DESC LIMIT 1
                """).param("c", id)
                .query((rs, i) -> new int[]{rs.getInt(1), rs.getInt(2)}).single();
    }

    @ParameterizedTest(name = "bài đầu tiên là {0}")
    @ValueSource(strings = {"WA", "CE", "IE", "TLE"})
    @DisplayName("★ BX-40 · IOI: bài đầu tiên của MỘT người được 0 điểm → bảng của cả kỳ thi vẫn phải chạy, bản chụp đóng băng vẫn chụp được, đối soát vẫn chạy")
    void bx40_ioi_bai_dau_khong_diem(String verdict) {
        long id = dangThi("IOI", truoc(20));
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        du.nop(id, a, PROBLEM_ID, verdict, 0, truoc(60));
        du.nop(id, b, PROBLEM_ID, "AC", 100, truoc(50));

        updater.nhip();
        freeze.nhip();

        assertThat(bang.top(id, 50, false)).extracting(Dong::userId).containsExactly(b, a);
        assertThat(bang.top(id, 50, true)).extracting(Dong::tongDiem).containsExactly(100, 0);
        assertThat(doiSoat(id)[0]).isZero();
    }

    @Test
    @DisplayName("★ BX-41 · IOI: có bài 0 điểm mà bấm dựng lại → không được mất bảng đang có")
    void bx41_ioi_dung_lai_khong_mat_bang() {
        long id = vuaKetThuc("IOI");
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        du.nop(id, a, PROBLEM_ID, "AC", 100, truoc(100));
        updater.capNhat(du.doc(id));
        du.nop(id, b, PROBLEM_ID, "WA", 0, truoc(90));

        rebuild.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));

        assertThat(bang.top(id, 50, false)).extracting(Dong::userId).containsExactly(a, b);
    }

    @Test
    @DisplayName("★ BX-42 · một người nộp sai lần thứ 32.768 ở một đề → người khác vẫn phải lên bảng")
    void bx42_tran_so_lan_sai() {
        long id = dangThi("ICPC", null);
        long b = du.nguoi("nguoi-b");
        du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, truoc(60));
        updater.capNhat(du.doc(id));
        jdbc.sql("UPDATE contest_problem_standings SET attempts_before_score = 32767").update();
        du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, truoc(50));
        du.nop(id, b, PROBLEM_ID, "AC", 100, truoc(40));

        updater.nhip();

        assertThat(bang.cuaNguoi(id, b, false)).map(Dong::soBaiDat).hasValue(1);
    }

    @Test
    @DisplayName("TD-25 · IOI: tổng điểm nhiều đề điểm rất lớn không được tràn thành số âm")
    void td25_tong_ioi_khong_tran() {
        long id = dangThi("IOI", null);
        long de2 = du.de("DE-HAI");
        du.gan(id, PROBLEM_ID, "A", 2_000_000_000);
        du.gan(id, de2, "B", 2_000_000_000);
        long a = du.nguoi("nguoi-a");
        du.nop(id, a, PROBLEM_ID, "AC", 100, truoc(60));
        du.nop(id, a, de2, "AC", 100, truoc(50));

        updater.capNhat(du.doc(id));

        assertThat(bang.cuaNguoi(id, a, false)).map(Dong::tongDiem)
                .hasValueSatisfying(tong -> assertThat(tong).isPositive());
    }
}
