package dev.oj.it;

import dev.oj.contests.application.RebuildStandingsJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.RejudgeJobHandler;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.jobs.Job;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.platform.jobs.JobType;
import dev.oj.platform.jobs.JobsException;
import dev.oj.problems.application.NghiaVuChamLai;
import dev.oj.problems.application.port.TestdataRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChamLaiToiKhiHetBaiLechIT extends PostgresIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired ApplicationContext ctx;
    @Autowired RejudgeJobHandler chamLai;
    @Autowired NghiaVuChamLai nghiaVu;
    @Autowired JobRepository jobs;
    @Autowired TestdataRepository testdata;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired StandingsUpdater updater;
    @Autowired RebuildStandingsJob dungLaiBang;

    @Test
    @DisplayName("★ FR-PROB-10 · đổi bộ test lần hai khi chấm lại chưa xong → mọi bài tới bộ MỚI NHẤT, không phải chấm lại bằng tay")
    void doi_lan_hai_khi_cham_lai_chua_xong() {
        List<Long> bai = nopVaCham(5);
        doiSang(2);
        JobContextGia job = jobChamLaiDangSong();
        assertThat(motNhip(job)).as("mới đẩy được một phần, phần còn lại chờ").isFalse();
        chamHet();

        JobContextGia lanHai = doiSang(3);

        assertThat(lanHai.mucSuKien).doesNotContain("ERROR");
        assertThat(lanHai.suKien).last().asString().contains("phiên bản 3");
        chayToiKhiXong(job);
        assertThat(bai).allSatisfy(id ->
                assertThat(phienBanTungLuot(id)).last().isEqualTo(3));
    }

    @Test
    @DisplayName("★ FR-PROB-10 · bài nộp SAU khi đổi, đã chấm bằng bộ mới → job chấm lại không đụng tới, verdict không quay về đang chờ")
    void bai_nop_sau_khi_doi_khong_bi_cham_lai() {
        long cu = nopVaCham(1).getFirst();
        doiSang(2);
        long moi = nopVaCham(1).getFirst();

        JobContextGia job = jobChamLaiDangSong();
        motNhip(job);
        assertThat(trangThai(moi)).isEqualTo("DONE");
        chayToiKhiXong(job);

        assertThat(phienBanTungLuot(cu)).containsExactly(1, 2);
        assertThat(phienBanTungLuot(moi)).containsExactly(2);
    }

    @Test
    @DisplayName("★ FR-ADM-01 · ADMIN tự bấm chấm lại → vẫn chấm hết mọi bài; bộ test đổi giữa chừng thì chỉ quay lại đúng bài còn lệch")
    void admin_cham_lai_ma_bo_test_doi_giua_chung() {
        List<Long> bai = nopVaCham(5);
        var job = new JobContextGia(Map.of(RejudgeJobHandler.THAM_SO_DE, PROBLEM_ID), ADMIN_ID);
        motNhip(job);
        chamHet();

        kichHoat(2);
        chayToiKhiXong(job);

        assertThat(bai).extracting(this::phienBanTungLuot).containsExactly(
                List.of(1, 1, 2), List.of(1, 1, 2), List.of(1, 2), List.of(1, 2), List.of(1, 2));
    }

    @Test
    @DisplayName("★ FR-CON-08 · dựng lại bảng khi mới chấm lại được một nửa → chờ và giữ bảng cũ; chấm lại xong mới dựng, không trộn hai bộ test")
    void dung_lai_bang_cho_cham_lai_xong() {
        var du = new DuLieuBang(ctx);
        Instant bayGio = Instant.now();
        long kyThi = du.kyThi("ICPC", bayGio.minus(Duration.ofHours(3)),
                bayGio.minus(Duration.ofMinutes(10)), null, true);
        du.nhieuNguoi(4).forEach(u ->
                du.nop(kyThi, u, PROBLEM_ID, "AC", 100, bayGio.minus(Duration.ofHours(2))));
        updater.nhip();
        updater.nhip();
        assertThat(soBaiDatTungNguoi(kyThi)).containsExactly(1, 1, 1, 1);

        doiSang(2);
        JobContextGia job = jobChamLaiDangSong();
        motNhip(job);
        chamHet();
        var dungLai = new JobContextGia(Map.of("contestId", kyThi), ADMIN_ID);
        assertThatThrownBy(() -> dungLaiBang.chay(dungLai))
                .hasFieldOrPropertyWithValue("code", "job.tam_nghi")
                .hasMessageContaining("A-PLUS-B");
        assertThat(soBaiDatTungNguoi(kyThi)).containsExactly(1, 1, 1, 1);

        chayToiKhiXong(job);
        dungLaiBang.chay(dungLai);

        assertThat(soBaiDatTungNguoi(kyThi)).containsExactly(0, 0, 0, 0);
    }

    private JobContextGia doiSang(int phienBan) {
        kichHoat(phienBan);
        var nap = new JobContextGia(Map.of(), SETTER_ID);
        nghiaVu.thucHien(nap, PROBLEM_ID, phienBan, SETTER_ID);
        return nap;
    }

    private void kichHoat(int phienBan) {
        testdata.taoPhienBan(PROBLEM_ID, phienBan, "b".repeat(64), 1, 2, SETTER_ID);
        testdata.themTestcase(PROBLEM_ID, phienBan, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(PROBLEM_ID, phienBan);
    }

    private JobContextGia jobChamLaiDangSong() {
        Job job = jobs.dangSong(JobType.REJUDGE, String.valueOf(PROBLEM_ID)).orElseThrow();
        return new JobContextGia(job.params(), SETTER_ID);
    }

    private boolean motNhip(JobContextGia job) {
        try {
            chamLai.chay(job);
            return true;
        } catch (JobsException e) {
            assertThat(e.code()).isEqualTo("job.tam_nghi");
            return false;
        }
    }

    private void chayToiKhiXong(JobContextGia job) {
        for (int nhip = 0; nhip < 20; nhip++) {
            boolean xong = motNhip(job);
            chamHet();
            if (xong) {
                return;
            }
        }
        throw new AssertionError("job chấm lại không xong sau 20 nhịp");
    }

    private List<Long> nopVaCham(int soBai) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < soBai; i++) {
            quenLuotNopVuaRoi(USER_ID);
            ids.add(submitSolution.submit(new SubmitSolutionUseCase.Command(
                    PROBLEM_ID, "cpp20", "// EXPECT: AC\nint main(){}")).submissionId());
            chamHet();
        }
        return ids;
    }

    private void chamHet() {
        Optional<JudgeJobDto> job = claimJudgeJob.claim(MAY);
        while (job.isPresent()) {
            recordJudgeResult.record(ketQua(job.get()));
            job = claimJudgeJob.claim(MAY);
        }
    }

    private static JudgeResultDto ketQua(JudgeJobDto job) {
        boolean dat = job.testdataVersion() == 1;
        return new JudgeResultDto(job.submissionId(), job.attempt(),
                dat ? Verdict.AC : Verdict.WA, dat ? 100 : 0, 100, dat ? null : 1, 1, 23, 8192,
                null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(), List.of());
    }

    private String trangThai(long id) {
        return jdbc.sql("SELECT status FROM submissions WHERE id = :id").param("id", id)
                .query(String.class).single();
    }

    private List<Integer> phienBanTungLuot(long id) {
        return jdbc.sql("""
                SELECT testdata_version FROM judge_runs WHERE submission_id = :id ORDER BY attempt
                """).param("id", id).query(Integer.class).list();
    }

    private List<Integer> soBaiDatTungNguoi(long kyThi) {
        return jdbc.sql("""
                SELECT solved_count FROM contest_standings WHERE contest_id = :c ORDER BY user_id
                """).param("c", kyThi).query(Integer.class).list();
    }
}
