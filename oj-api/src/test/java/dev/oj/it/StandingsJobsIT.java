package dev.oj.it;

import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.domain.Contest;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.jobs.JobsException;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StandingsJobsIT extends PostgresIT {

    @Autowired ContestRepository contests;

    @Autowired ContestAuthoringRepository soanKyThi;
    @Autowired StandingsReader standings;
    @Autowired dev.oj.contests.application.port.StandingsRepository standingsRepo;
    @Autowired StandingsUpdater updater;
    @Autowired RebuildStandingsJob rebuild;
    @Autowired StandingsDriftCheckJob drift;
    @Autowired SubmitSolutionUseCase submitSolution;

    private long contestId;

    @BeforeEach
    void dungKyThiCoDuLieu() {
        contestId = contests.tao(new ContestRepository.ContestMoi(
                "thi-job-" + System.nanoTime(), "Thi thử", "ICPC",
                Instant.now().minus(Duration.ofHours(1)),
                Instant.now().plus(Duration.ofHours(2)), null,
                20, true, true, ADMIN_ID));
        soanKyThi.themDe(contestId, PROBLEM_ID, "A", 100, ADMIN_ID, true);
        contests.dangKy(contestId, USER_ID, Instant.now());

        nopVaCham("WA", 0);
        nopVaCham("AC", 100);
        updater.capNhat(contest());
    }

    private Contest contest() {
        return contests.timTheoId(contestId).orElseThrow();
    }

    private void nopVaCham(String verdict, int score) {
        long id;
        try (var phien = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
            quenLuotNopVuaRoi(USER_ID);
            id = submitSolution.submit(new SubmitSolutionUseCase.Command(
                    PROBLEM_ID, "cpp20", "// EXPECT: AC\nint main(){}")).submissionId();
            assertThat(phien).isNotNull();
        }
        jdbc.sql("""
                UPDATE submissions
                   SET status = 'DONE', verdict = :v, score = :s, max_score = 100, judged_at = now()
                 WHERE id = :id
                """).param("v", verdict).param("s", score).param("id", id).update();
    }

    private JobContextGia ctx() {
        return new JobContextGia(Map.of("contestId", contestId), ADMIN_ID);
    }

    private int soDongLechDaGhi() {
        return jdbc.sql("""
                SELECT COALESCE(max(rows_mismatched), -1) FROM standings_drift_checks
                 WHERE contest_id = :id
                """).param("id", contestId).query(Integer.class).single();
    }

    @Test
    @DisplayName("★ FR-CON-09 — kỳ thi đang chạy lọt vào danh sách cần soát")
    void ky_thi_dang_chay_can_soat() {
        Instant bayGio = Instant.now();

        assertThat(standingsRepo.canSoatLech(bayGio,
                bayGio.minus(Duration.ofDays(7)), bayGio.minus(Duration.ofMinutes(15))))
                .contains(contestId);
    }

    @Test
    @DisplayName("★ vừa soát xong thì KHÔNG soát lại — chốt chống quét lặp")
    void vua_soat_thi_thoi() {
        Instant bayGio = Instant.now();
        drift.chay(ctx());

        assertThat(standingsRepo.canSoatLech(bayGio,
                bayGio.minus(Duration.ofDays(7)), bayGio.minus(Duration.ofMinutes(15))))
                .doesNotContain(contestId);
    }

    @Test
    @DisplayName("bản soát CŨ hơn một nhịp thì phải soát lại — lệch tới muộn sau rejudge")
    void ban_soat_cu_thi_soat_lai() {
        drift.chay(ctx());
        Instant bayGio = Instant.now();

        assertThat(standingsRepo.canSoatLech(bayGio,
                bayGio.minus(Duration.ofDays(7)), bayGio.plus(Duration.ofMinutes(1))))
                .contains(contestId);
    }

    @Test
    @DisplayName("kỳ thi ngoài cửa sổ thì coi như đã chốt, không soát nữa")
    void ngoai_cua_so_thi_thoi() {
        Instant bayGio = Instant.now();

        assertThat(standingsRepo.canSoatLech(bayGio,
                bayGio.plus(Duration.ofDays(1)), bayGio.minus(Duration.ofMinutes(15))))
                .doesNotContain(contestId);
    }

    @Test
    @DisplayName("★ FR-CON-08 — xoá sạch rồi dựng lại cho ra ĐÚNG bảng cũ")
    void dung_lai_cho_ra_dung_bang_cu() {
        List<StandingsReader.Dong> truoc = standings.top(contestId, 50, false);
        assertThat(truoc).isNotEmpty();

        rebuild.chay(ctx());

        assertThat(standings.top(contestId, 50, false)).isEqualTo(truoc);
    }

    @Test
    @DisplayName("★ FR-CON-08 — dựng lại bảng đã chốt lúc còn bài chờ chấm: chấm xong thì bảng tự đủ rồi chốt lại")
    void dung_lai_luc_con_bai_cho_cham() {
        List<StandingsReader.Dong> truoc = standings.top(contestId, 50, false);
        jdbc.sql("""
                UPDATE contests SET ends_at = now() - interval '10 minutes',
                       standings_settled_at = now() WHERE id = :id
                """).param("id", contestId).update();
        jdbc.sql("UPDATE submissions SET status = 'QUEUED' WHERE contest_id = :id")
                .param("id", contestId).update();

        rebuild.chay(ctx());
        updater.nhip();
        assertThat(standings.top(contestId, 50, false)).as("chưa chấm xong bài nào").isEmpty();

        jdbc.sql("UPDATE submissions SET status = 'DONE' WHERE contest_id = :id")
                .param("id", contestId).update();
        jdbc.sql("""
                DELETE FROM judge_queue
                 WHERE submission_id IN (SELECT id FROM submissions WHERE contest_id = :id)
                """).param("id", contestId).update();
        updater.nhip();
        assertThat(standings.top(contestId, 50, false)).isEqualTo(truoc);

        updater.nhip();
        assertThat(jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :id")
                .param("id", contestId).query(Boolean.class).single()).as("chốt lại").isTrue();
    }

    @Test
    @DisplayName("★ huỷ ngay sau khi bảng vừa bị xoá: nhịp 2 giây tự tính lại đủ, không để bảng trống")
    void huy_giua_chung_bang_van_day_lai() {
        List<StandingsReader.Dong> truoc = standings.top(contestId, 50, false);
        jdbc.sql("""
                UPDATE contests SET ends_at = now() - interval '10 minutes',
                       standings_settled_at = now() WHERE id = :id
                """).param("id", contestId).update();
        JobContextGia ctx = ctx();
        ctx.huy = true;

        assertThatThrownBy(() -> rebuild.chay(ctx)).isInstanceOf(JobsException.class);
        updater.nhip();

        assertThat(standingsRepo.watermark(contestId)).as("đọc thẳng DB, không qua cache").isPositive();
        assertThat(standings.top(contestId, 50, false)).isEqualTo(truoc);
    }

    @Test
    @DisplayName("★ dựng lại SỬA được một bảng đã bị làm hỏng")
    void dung_lai_sua_duoc_bang_hong() {
        jdbc.sql("""
                UPDATE contest_standings SET total_score = 999, penalty_seconds = 0
                WHERE contest_id = :id
                """).param("id", contestId).update();

        rebuild.chay(ctx());

        assertThat(standings.top(contestId, 50, false)).singleElement()
                .satisfies(d -> assertThat(d.tongDiem()).isEqualTo(1));
    }

    @Test
    @DisplayName("dựng lại KHÔNG dùng logic riêng — chạy hai lần cho cùng kết quả")
    void dung_lai_hai_lan_giong_nhau() {
        rebuild.chay(ctx());
        var lanMot = standings.top(contestId, 50, false);
        rebuild.chay(ctx());

        assertThat(standings.top(contestId, 50, false)).isEqualTo(lanMot);
    }

    @Test
    @DisplayName("★ FR-CON-09 — bảng đúng thì đối soát báo 0 dòng lệch")
    void doi_soat_bang_dung() {
        drift.chay(ctx());

        assertThat(soDongLechDaGhi()).isZero();
    }

    @Test
    @DisplayName("★ FR-CON-09 — bảng bị làm hỏng thì đối soát PHÁT HIỆN ra")
    void doi_soat_phat_hien_lech() {
        jdbc.sql("UPDATE contest_standings SET total_score = 999 WHERE contest_id = :id")
                .param("id", contestId).update();

        drift.chay(ctx());

        assertThat(soDongLechDaGhi()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ đối soát chỉ ĐO, không tự sửa")
    void doi_soat_khong_tu_sua() {
        jdbc.sql("UPDATE contest_standings SET total_score = 999 WHERE contest_id = :id")
                .param("id", contestId).update();

        drift.chay(ctx());

        assertThat(jdbc.sql("SELECT total_score FROM contest_standings WHERE contest_id = :id")
                .param("id", contestId).query(Integer.class).single()).isEqualTo(999);
    }

    @Test
    @DisplayName("đối soát ghi lại mẫu dòng lệch để người vận hành đọc")
    void doi_soat_ghi_mau() {
        jdbc.sql("UPDATE contest_standings SET solved_count = 7 WHERE contest_id = :id")
                .param("id", contestId).update();

        drift.chay(ctx());

        assertThat(jdbc.sql("""
                SELECT detail::text FROM standings_drift_checks
                 WHERE contest_id = :id ORDER BY id DESC LIMIT 1
                """).param("id", contestId).query(String.class).single())
                .contains("soDongLech").contains(String.valueOf(USER_ID));
    }
}
