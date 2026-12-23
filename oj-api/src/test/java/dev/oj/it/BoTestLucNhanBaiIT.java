package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.RejudgeJobHandler;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.ReapStaleJobsUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase.Outcome;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.port.TestdataRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class BoTestLucNhanBaiIT extends PostgresIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired RejudgeJobHandler chamLai;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired ReapStaleJobsUseCase reapStaleJobs;
    @Autowired TestdataRepository testdata;

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    @ParameterizedTest(name = "luồng nộp dừng trước câu {0}")
    @ValueSource(strings = {"INSERT INTO submissions", "INSERT INTO judge_queue"})
    @DisplayName("★ FR-PROB-10 · bài ghi xuống sau khi đổi bộ test và chấm lại đã chạy xong → vẫn chấm bằng bộ test MỚI")
    void bai_ghi_xuong_sau_khi_cham_lai_xong(String dungTruocCau) throws Exception {
        CountDownLatch sapGhi = new CountDownLatch(1);
        AtomicBoolean chamLaiXong = new AtomicBoolean();
        CompletableFuture<Long> nop = CompletableFuture.supplyAsync(() -> {
            try (var vai = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
                DiemHenSql.hen(Thread.currentThread(), dungTruocCau, sapGhi, chamLaiXong::get);
                assertThat(vai).isNotNull();
                return nopBai();
            }
        });
        assertThat(sapGhi.await(DiemHenSql.TRAN_CHO.toMillis(), TimeUnit.MILLISECONDS)).isTrue();

        doiSangPhienBan2();
        chamLai.chay(new JobContextGia(
                Map.of(RejudgeJobHandler.THAM_SO_DE, PROBLEM_ID), ADMIN_ID));
        chamLaiXong.set(true);
        long id = nop.get(30, TimeUnit.SECONDS);

        JudgeJobDto job = nhanBai();
        assertThat(job.submissionId()).isEqualTo(id);
        assertThat(job.testdataVersion())
                .as("bài mang số của bộ test đã bị thay, và không job nào quay lại nó")
                .isEqualTo(2);
        assertThat(ghiKetQua(id, job.attempt())).isEqualTo(Outcome.RECORDED);
        assertThat(phienBanTungLuot(id)).containsExactly(2);
    }

    @Test
    @DisplayName("★ máy chấm chết khi đang cầm bộ test cũ → lượt sau dùng bộ test MỚI, kết quả muộn bị loại: 0 mất 0 trùng")
    void may_cham_chet_roi_nhan_lai() {
        long id = nopBai();
        assertThat(nhanBai().testdataVersion()).isEqualTo(1);
        doiSangPhienBan2();
        hetLease(id);
        assertThat(reapStaleJobs.reap()).isEqualTo(1);

        JudgeJobDto lanHai = nhanBai();

        assertThat(lanHai.testdataVersion()).isEqualTo(2);
        assertThat(ghiKetQua(id, 1)).isEqualTo(Outcome.IGNORED);
        assertThat(ghiKetQua(id, lanHai.attempt())).isEqualTo(Outcome.RECORDED);
        assertThat(phienBanTungLuot(id)).containsExactly(2);
        assertThat(claimJudgeJob.claim(MAY)).isEmpty();
    }

    private long nopBai() {
        quenLuotNopVuaRoi(USER_ID);
        return submitSolution.submit(new SubmitSolutionUseCase.Command(
                PROBLEM_ID, "cpp20", "// EXPECT: AC\nint main(){}")).submissionId();
    }

    private JudgeJobDto nhanBai() {
        return claimJudgeJob.claim(MAY).orElseThrow();
    }

    private Outcome ghiKetQua(long id, int attempt) {
        return recordJudgeResult.record(new JudgeResultDto(id, attempt, Verdict.AC, 100, 100, null,
                1, 23, 8192, null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(),
                List.of()));
    }

    private void doiSangPhienBan2() {
        testdata.taoPhienBan(PROBLEM_ID, 2, "b".repeat(64), 1, 2, SETTER_ID);
        testdata.themTestcase(PROBLEM_ID, 2, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(PROBLEM_ID, 2);
    }

    private void hetLease(long id) {
        jdbc.sql("""
                UPDATE judge_queue SET lease_until = now() - interval '1 second'
                 WHERE submission_id = :id
                """).param("id", id).update();
    }

    private List<Integer> phienBanTungLuot(long id) {
        return jdbc.sql("""
                SELECT testdata_version FROM judge_runs WHERE submission_id = :id ORDER BY attempt
                """).param("id", id).query(Integer.class).list();
    }
}
