package dev.oj.judging.application.usecase;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.TestcaseMetaDto;
import dev.oj.judging.application.port.JudgeQueueRepository.ClaimedJob;
import dev.oj.problems.application.port.JudgeSpecRepository;
import dev.oj.problems.domain.JudgeSpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimJudgeJobUseCaseTest {

    private static final ClaimRequestDto REQUEST = ClaimRequestDto.single("mac-m1max-host", "arm64");

    private JudgingFakes fakes;
    private JudgeSpec spec;
    private ClaimJudgeJobUseCase useCase;

    @BeforeEach
    void setUp() {
        fakes = new JudgingFakes();
        spec = new JudgeSpec(42L, 1000, 262_144, 65_536, CheckerType.TOKEN, null,
                ScoringMode.ALL_OR_NOTHING, 5, JudgingFakes.SHA, List.of(),
                List.of(new TestcaseMetaDto(1, true, JudgingFakes.SHA, JudgingFakes.SHA, null)));
        useCase = new ClaimJudgeJobUseCase(fakes.queue, fakes.submissions,
                specRepositoryReturning(spec), JudgingFakes.properties());
    }

    private static ClaimedJob claimedJob() {
        return new ClaimedJob(101L, 1, 42L, 5, JudgingFakes.SHA, JudgingFakes.SOURCE,
                new ClaimedJob.LanguageSpec("java21", "java", "javac Main.java", "java Main",
                        10_000, 1_048_576, new BigDecimal("2.00"), 100, 131_072));
    }

    @Test
    void hang_doi_rong_thi_tra_204_va_khong_danh_dau_gi() {
        assertThat(useCase.claim(REQUEST)).isEmpty();
        assertThat(fakes.calls).containsExactly("queue.claim");
    }

    @Test
    void gioi_han_duoc_quy_ve_may_cham_chuan_theo_he_so_ngon_ngu() {
        fakes.queue.nextClaim = claimedJob();

        var job = useCase.claim(REQUEST).orElseThrow();

        assertThat(job.timeLimitMs()).isEqualTo(1000 * 2 + 100);
        assertThat(job.memoryLimitKb()).isEqualTo(262_144 + 131_072);
        assertThat(job.languageCode()).isEqualTo("java21");
        assertThat(job.attempt()).isEqualTo(1);
        assertThat(job.testdataVersion()).isEqualTo(5);
    }

    @Test
    void anh_chup_trang_thai_di_theo_ngay_sau_khi_claim_thang() {
        fakes.queue.nextClaim = claimedJob();

        useCase.claim(REQUEST);

        assertThat(fakes.submissions.judgingAttempt).isEqualTo(1);
        assertThat(fakes.submissions.judgingTestdataVersion)
                .as("sổ phải ghi đúng bộ test đã đưa cho máy chấm").isEqualTo(5);
        assertThat(fakes.calls).containsExactly("queue.claim", "submissions.markJudging");
    }

    @Test
    void job_mang_theo_source_va_khoa_cache_bien_dich() {
        fakes.queue.nextClaim = claimedJob();

        var job = useCase.claim(REQUEST).orElseThrow();

        assertThat(job.sourceContent()).isEqualTo(JudgingFakes.SOURCE);
        assertThat(job.sourceSha256()).isEqualTo(JudgingFakes.SHA);
        assertThat(job.toString()).doesNotContain("main", "return");
    }

    @Test
    void ten_file_ma_nguon_lay_tu_source_extension_cua_ngon_ngu() {
        fakes.queue.nextClaim = claimedJob();

        var job = useCase.claim(REQUEST).orElseThrow();

        assertThat(job.sourceFileName()).isEqualTo("Main.java");
    }

    @Test
    void de_mat_testdata_thi_bo_qua_job_do_chu_khong_lam_dung_ca_hang_doi() {
        fakes.queue.nextClaim = claimedJob();
        var useCaseNoSpec = new ClaimJudgeJobUseCase(fakes.queue, fakes.submissions,
                specRepositoryReturning(null), JudgingFakes.properties());

        assertThatCode(() -> assertThat(useCaseNoSpec.claim(REQUEST)).isEmpty())
                .doesNotThrowAnyException();
    }

    @Test
    void de_subtask_khong_co_nhom_thi_bo_qua_job_do_chu_khong_lam_dung_ca_hang_doi() {
        fakes.queue.nextClaim = claimedJob();
        var khongNhom = new JudgeSpec(42L, 1000, 262_144, 65_536, CheckerType.TOKEN, null,
                ScoringMode.SUBTASK, 5, JudgingFakes.SHA, List.of(), spec.testcases());
        var useCaseDeHong = new ClaimJudgeJobUseCase(fakes.queue, fakes.submissions,
                specRepositoryReturning(khongNhom), JudgingFakes.properties());

        assertThat(useCaseDeHong.claim(REQUEST)).isEmpty();
    }

    @Test
    void loi_database_thi_van_nem_de_giao_dich_lui_va_bai_khong_mat_luot() {
        fakes.queue.nextClaim = claimedJob();
        var useCaseMatDb = new ClaimJudgeJobUseCase(fakes.queue, fakes.submissions,
                (problemId, testdataVersion) -> {
                    throw new org.springframework.dao.QueryTimeoutException("db cham");
                }, JudgingFakes.properties());

        assertThatThrownBy(() -> useCaseMatDb.claim(REQUEST))
                .isInstanceOf(org.springframework.dao.QueryTimeoutException.class);
    }

    private static JudgeSpecRepository specRepositoryReturning(JudgeSpec spec) {
        return (problemId, testdataVersion) -> Optional.ofNullable(spec);
    }
}
