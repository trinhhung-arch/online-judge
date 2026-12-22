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
import dev.oj.judging.domain.DomainRules;
import dev.oj.platform.jobs.JobsException;
import dev.oj.problems.application.port.TestdataRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class RejudgeBaiTrongHangDoiIT extends PostgresIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");
    private static final String CAU_NHAN_BAI = "SET status = 'JUDGING'";
    private static final String CAU_DOI_PHIEN_BAN = "SET status = 'QUEUED', testdata_version";

    @Autowired RejudgeJobHandler handler;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired ReapStaleJobsUseCase reapStaleJobs;
    @Autowired TestdataRepository testdata;

    private final JobContextGia ctx = new JobContextGia(
            Map.of(RejudgeJobHandler.THAM_SO_DE, PROBLEM_ID), ADMIN_ID);

    @AfterEach
    void huyDiemHen() {
        DiemHenSql.huyHet();
    }

    @Test
    @DisplayName("★ FR-PROB-10 · bài còn chờ trong hàng đợi lúc job đi qua → chấm bằng bộ test MỚI, giữ nguyên ưu tiên live")
    void bai_con_cho_duoc_doi_sang_bo_test_moi() {
        long id = nopBai();
        doiSangPhienBan2();

        handler.chay(ctx);

        assertThat(uuTien(id)).isEqualTo(DomainRules.PRIORITY_LIVE);
        JudgeJobDto job = nhanBai();
        assertThat(job.submissionId()).isEqualTo(id);
        assertThat(job.testdataVersion())
                .as("bài chưa ai nhận mà vẫn chấm bằng bộ test đã bị thay")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("★ FR-PROB-10 · bài đang được chấm bằng bộ test CŨ → job nhường lượt, chấm lại nó sau khi có verdict")
    void bai_dang_cham_duoc_cham_lai_sau_khi_co_verdict() {
        long id = nopBai();
        assertThat(nhanBai().testdataVersion()).isEqualTo(1);
        doiSangPhienBan2();

        chayVaPhaiNhuongLuot();
        assertThat(ghiKetQua(id, 1)).isEqualTo(Outcome.RECORDED);
        chayToiKhiXong();

        assertThat(phienBanTungLuot(id)).containsExactly(1, 2);
        assertThat(soBaiTrongHangDoi()).isZero();
    }

    @Test
    @DisplayName("★ job đứng chờ một bài đang chấm thì không đẩy lặp các bài trước và sau nó — mỗi bài chấm lại đúng một lần")
    void bai_xung_quanh_khong_bi_day_lap() {
        long dungTruoc = nopBai();
        chamHetHangDoi();
        long dangCham = nopBai();
        nhanBai();
        long dungSau = nopBai();
        chamHetHangDoi();
        doiSangPhienBan2();

        chayVaPhaiNhuongLuot();
        chamHetHangDoi();
        chayVaPhaiNhuongLuot();
        chamHetHangDoi();
        assertThat(ghiKetQua(dangCham, 1)).isEqualTo(Outcome.RECORDED);
        chayToiKhiXong();

        assertThat(phienBanTungLuot(dungTruoc)).containsExactly(1, 2);
        assertThat(phienBanTungLuot(dangCham)).containsExactly(1, 2);
        assertThat(phienBanTungLuot(dungSau)).containsExactly(1, 2);
    }

    @Test
    @DisplayName("bài đang được chấm bằng bộ test HIỆN TẠI không giữ chân job — đề có người nộp liên tục vẫn chấm lại xong")
    void bai_dang_cham_bang_bo_test_hien_tai_khong_giu_chan_job() {
        doiSangPhienBan2();
        long id = nopBai();
        assertThat(nhanBai().testdataVersion()).isEqualTo(2);

        handler.chay(ctx);

        assertThat(ghiKetQua(id, 1)).isEqualTo(Outcome.RECORDED);
        assertThat(phienBanTungLuot(id)).containsExactly(2);
        assertThat(soBaiTrongHangDoi()).isZero();
    }

    @Test
    @DisplayName("★ worker chết khi đang cầm bộ test cũ → reaper thả, job đổi phiên bản, kết quả muộn bị loại: 0 mất 0 trùng")
    void worker_chet_khi_dang_cam_bo_test_cu() {
        long id = nopBai();
        nhanBai();
        doiSangPhienBan2();
        chayVaPhaiNhuongLuot();

        hetLease(id);
        assertThat(reapStaleJobs.reap()).isEqualTo(1);
        handler.chay(ctx);

        assertThat(ghiKetQua(id, 1)).isEqualTo(Outcome.IGNORED);
        chamHetHangDoi();
        assertThat(phienBanTungLuot(id)).containsExactly(2);
        assertThat(soBaiTrongHangDoi()).isZero();
    }

    @Test
    @DisplayName("★ job khoá dòng trước → worker bỏ qua dòng đang khoá, rồi nhận bài với bộ test MỚI")
    void job_khoa_truoc_worker() throws Exception {
        nopBai();
        doiSangPhienBan2();
        CountDownLatch jobDangGiuKhoa = new CountDownLatch(1);
        AtomicBoolean workerDaThu = new AtomicBoolean();
        CompletableFuture<Void> job = chayNen(CAU_DOI_PHIEN_BAN, jobDangGiuKhoa, workerDaThu::get,
                () -> {
                    handler.chay(ctx);
                    return null;
                });
        cho(jobDangGiuKhoa);

        Optional<JudgeJobDto> lucDangKhoa = claimJudgeJob.claim(MAY);
        workerDaThu.set(true);
        ketQua(job);

        assertThat(lucDangKhoa).isEmpty();
        assertThat(nhanBai().testdataVersion()).isEqualTo(2);
    }

    @Test
    @DisplayName("★ worker nhận bài trước → job chờ khoá, thấy bài đã bị nhận với bộ test CŨ và không đi qua nó")
    void worker_nhan_bai_truoc_job() throws Exception {
        long id = nopBai();
        doiSangPhienBan2();
        CountDownLatch workerDangGiuKhoa = new CountDownLatch(1);
        CompletableFuture<JudgeJobDto> worker = chayNen(CAU_NHAN_BAI, workerDangGiuKhoa,
                () -> dangChoKhoa("%INSERT INTO judge_queue%"), this::nhanBai);
        cho(workerDangGiuKhoa);

        chayVaPhaiNhuongLuot();

        assertThat(ketQua(worker).testdataVersion()).isEqualTo(1);
        assertThat(phienBanDaDongDau(id))
                .as("đổi phiên bản của lượt đang chấm là judge_runs ghi sai bộ test đã dùng")
                .isEqualTo(1);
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

    private void chamHetHangDoi() {
        for (Optional<JudgeJobDto> job = claimJudgeJob.claim(MAY); job.isPresent();
                job = claimJudgeJob.claim(MAY)) {
            assertThat(ghiKetQua(job.get().submissionId(), job.get().attempt()))
                    .isEqualTo(Outcome.RECORDED);
        }
    }

    private void doiSangPhienBan2() {
        testdata.taoPhienBan(PROBLEM_ID, 2, "b".repeat(64), 1, 2, SETTER_ID);
        testdata.themTestcase(PROBLEM_ID, 2, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
        testdata.kichHoatPhienBan(PROBLEM_ID, 2);
    }

    private void chayVaPhaiNhuongLuot() {
        assertThatExceptionOfType(JobsException.class)
                .as("job đi qua một bài mà không bao giờ quay lại nó")
                .isThrownBy(() -> handler.chay(ctx))
                .satisfies(e -> assertThat(e.code()).isEqualTo("job.tam_nghi"));
    }

    private void chayToiKhiXong() {
        for (int nhip = 0; nhip < 5; nhip++) {
            try {
                handler.chay(ctx);
                chamHetHangDoi();
                return;
            } catch (JobsException e) {
                assertThat(e.code()).isEqualTo("job.tam_nghi");
                chamHetHangDoi();
            }
        }
        throw new AssertionError("job không kết thúc dù không còn bài nào đang chấm");
    }

    private void hetLease(long id) {
        jdbc.sql("""
                UPDATE judge_queue SET lease_until = now() - interval '1 second'
                 WHERE submission_id = :id
                """).param("id", id).update();
    }

    private int uuTien(long id) {
        return jdbc.sql("""
                SELECT priority FROM judge_queue WHERE submission_id = :id
                """).param("id", id).query(Integer.class).single();
    }

    private int phienBanDaDongDau(long id) {
        return jdbc.sql("""
                SELECT testdata_version FROM submissions WHERE id = :id
                """).param("id", id).query(Integer.class).single();
    }

    private List<Integer> phienBanTungLuot(long id) {
        return jdbc.sql("""
                SELECT testdata_version FROM judge_runs WHERE submission_id = :id ORDER BY attempt
                """).param("id", id).query(Integer.class).list();
    }

    private int soBaiTrongHangDoi() {
        return jdbc.sql("""
                SELECT count(*)::int FROM judge_queue
                """).query(Integer.class).single();
    }

    private boolean dangChoKhoa(String mauCauLenh) {
        return Boolean.TRUE.equals(jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM pg_stat_activity
                                WHERE wait_event_type = 'Lock' AND query LIKE :mau)
                """).param("mau", mauCauLenh).query(Boolean.class).single());
    }

    private static <T> CompletableFuture<T> chayNen(String dungTruocCau, CountDownLatch daToi,
                                                    BooleanSupplier diTiepKhi, Supplier<T> viec) {
        return CompletableFuture.supplyAsync(() -> {
            DiemHenSql.hen(Thread.currentThread(), dungTruocCau, daToi, diTiepKhi);
            return viec.get();
        });
    }

    private static void cho(CountDownLatch daToi) throws InterruptedException {
        assertThat(daToi.await(DiemHenSql.TRAN_CHO.toMillis(), TimeUnit.MILLISECONDS))
                .as("luồng nền không tới điểm hẹn").isTrue();
    }

    private static <T> T ketQua(CompletableFuture<T> viec) throws Exception {
        return viec.get(DiemHenSql.TRAN_CHO.multipliedBy(3).toMillis(), TimeUnit.MILLISECONDS);
    }
}
