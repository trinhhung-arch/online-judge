package dev.oj.judging.application.usecase;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.judging.domain.DomainRules;
import dev.oj.judging.domain.JudgingException;
import dev.oj.judging.domain.SubmissionStatus;
import dev.oj.platform.error.DomainException;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.usecase.GetProblemUseCase;
import dev.oj.problems.application.port.ProblemRepository;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.Problem;
import dev.oj.problems.domain.ProblemNotFoundException;
import dev.oj.problems.domain.ProblemStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class SubmitSolutionUseCaseTest {

    private JudgingFakes fakes;
    private SubmitSolutionUseCase useCase;
    private JudgingFakes.RateLimiterGia rateLimiter;
    private LichThiGia lichThi;
    private JudgingFakes.CongTacGia congTac;

    @BeforeEach
    void setUp() {
        fakes = new JudgingFakes();
        rateLimiter = new JudgingFakes.RateLimiterGia();
        lichThi = new LichThiGia();
        congTac = new JudgingFakes.CongTacGia();
        useCase = new SubmitSolutionUseCase(
                JudgingFakes.userIs(7L, Role.USER),
                new GetProblemUseCase(problemRepositoryReturning(publishedProblem()), statements(),
                        lichThi, JudgingFakes.userIs(7L, Role.USER)),
                fakes.languages, fakes.sourceBlobs, fakes.submissions, rateLimiter,
                lichThi, congTac, fakes.queue, fakes.publisher,
                JudgingFakes.properties(), fakes.txManager);
    }

    private SubmitSolutionUseCase.Command command() {
        return new SubmitSolutionUseCase.Command(42L, "cpp20", JudgingFakes.SOURCE);
    }

    @Test
    @DisplayName("★ M5 · bài nộp ngoài kỳ thi có contest_id = null")
    void ngoai_ky_thi_thi_contest_id_null() {
        useCase.submit(command());

        assertThat(fakes.submissions.inserted.contestId()).isNull();
    }

    @Test
    @DisplayName("★ M5 · contest_id SUY RA từ máy chủ, client không khai được")
    void contest_id_suy_ra_tu_may_chu() {
        lichThi.contestDangChay = 77L;

        useCase.submit(command());

        assertThat(fakes.submissions.inserted.contestId()).isEqualTo(77L);
    }

    @Test
    @DisplayName("★ NB-05 · người ra đề và ADMIN nộp trong giờ thi → bài luyện tập, không gắn kỳ thi, không lên bảng")
    void nguoi_ra_de_va_admin_khong_len_bang() {
        lichThi.contestDangChay = 77L;

        for (var nguoi : java.util.List.of(JudgingFakes.userIs(1L, Role.SETTER),
                JudgingFakes.userIs(9L, Role.ADMIN))) {
            useCaseCua(nguoi).submit(command());
            assertThat(fakes.submissions.inserted.contestId()).isNull();
        }
    }

    private SubmitSolutionUseCase useCaseCua(dev.oj.platform.security.CurrentUserProvider nguoi) {
        return new SubmitSolutionUseCase(nguoi,
                new GetProblemUseCase(problemRepositoryReturning(publishedProblem()), statements(),
                        lichThi, nguoi),
                fakes.languages, fakes.sourceBlobs, fakes.submissions, rateLimiter,
                lichThi, congTac, fakes.queue, fakes.publisher,
                JudgingFakes.properties(), fakes.txManager);
    }

    @Test
    @DisplayName("★ M5 · Command KHÔNG có trường contest nào — client không được chọn")
    void command_khong_co_truong_contest() {
        var truong = java.util.Arrays.stream(SubmitSolutionUseCase.Command.class
                        .getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .map(t -> t.toLowerCase(java.util.Locale.ROOT))
                .toList();

        assertThat(truong).noneMatch(t -> t.contains("contest"));
    }

    @Test
    @DisplayName("★ FR-SUB-08 · chốt rate limit chạy TRƯỚC persist — bị chặn thì không ghi gì")
    void rate_limit_chan_truoc_khi_ghi() {
        rateLimiter.chan = true;

        assertThatExceptionOfType(JudgingException.class)
                .isThrownBy(() -> useCase.submit(command()))
                .satisfies(e -> {
                    assertThat(e.kind()).isEqualTo(DomainException.Kind.RATE_LIMITED);
                    assertThat(e.retryAfter()).isNotNull();
                });

        assertThat(fakes.submissions.inserted).isNull();
        assertThat(fakes.queue.enqueuedPriority).isNull();
        assertThat(fakes.publisher.published).isNull();
    }

    @Test
    @DisplayName("★ chốt rate limit chạy SAU validate — request sai không tiêu mất 10 giây")
    void rate_limit_khong_bi_tinh_khi_dau_vao_sai() {
        var quaDai = new SubmitSolutionUseCase.Command(
                42L, "cpp20", "a".repeat(DomainRules.MAX_SOURCE_BYTES + 1));

        assertThatExceptionOfType(JudgingException.class).isThrownBy(() -> useCase.submit(quaDai));

        assertThat(rateLimiter.soLanGoi)
                .describedAs("dán nhầm một file quá lớn mà bị khoá 10 giây là phạt nhầm lỗi")
                .isZero();
    }

    @ParameterizedTest(name = "[{index}] kỳ thi {0}, đang chờ {1} bài → nhận: {2}")
    @CsvSource({", 4, true", ", 5, false", "77, 9, true", "77, 10, false"})
    @DisplayName("★ FR-SUB-08 · trần bài chưa chấm xong: 5 ngoài kỳ thi, 10 trong kỳ thi")
    void tran_bai_chua_cham(Long kyThi, int dangCho, boolean duocNhan) {
        lichThi.contestDangChay = kyThi;
        fakes.submissions.soBaiCho = dangCho;

        if (duocNhan) {
            useCase.submit(command());
        } else {
            assertThatExceptionOfType(JudgingException.class)
                    .isThrownBy(() -> useCase.submit(command()))
                    .satisfies(e -> {
                        assertThat(e.kind()).isEqualTo(DomainException.Kind.RATE_LIMITED);
                        assertThat(e.code()).isEqualTo("submission.qua_nhieu_bai_cho");
                        assertThat(e.publicMessage()).contains("tối đa " + dangCho + " bài");
                        assertThat(e.retryAfter()).isNull();
                    });
        }

        assertThat(fakes.submissions.inserted != null).isEqualTo(duocNhan);
        assertThat(rateLimiter.soLanGoi)
                .describedAs("chạm trần mà mất thêm lượt 10 giây là phạt hai lần cho một lỗi")
                .isEqualTo(duocNhan ? 1 : 0);
    }

    @Test
    @DisplayName("★ FR-SUB-08 · lượt nộp khác chen vào trước khi giữ được khoá → đếm lại trong khoá, vượt trần thì không ghi gì")
    void luot_khac_chen_vao_truoc_khoa() {
        fakes.submissions.soBaiCho = 4;
        fakes.submissions.baiChenTruocKhoa = 1;

        assertThatExceptionOfType(JudgingException.class)
                .isThrownBy(() -> useCase.submit(command()))
                .satisfies(e -> assertThat(e.code()).isEqualTo("submission.qua_nhieu_bai_cho"));

        assertThat(fakes.calls).contains("tx.rollback").doesNotContain("submissions.insert");
    }

    @Test
    @DisplayName("publish nằm SAU commit; giữ khoá, đếm lại rồi mới tới ba câu ghi, tất cả TRONG transaction")
    void thu_tu_loi_goi_dung_nhu_dac_ta() {
        useCase.submit(command());

        assertThat(fakes.calls).containsExactly(
                "languages.findEnabledByCode",
                "submissions.demBaiChuaCham",
                "tx.begin",
                "submissions.khoaLuotNop",
                "submissions.demBaiChuaCham",
                "sourceBlobs.saveIfAbsent",
                "submissions.insert",
                "queue.enqueue",
                "tx.commit",
                "events.publishEnqueued");
    }

    @Test
    void publisher_nem_loi_thi_van_nhan_bai() {
        fakes.publisher.explode = true;

        var accepted = useCase.submit(command());

        assertThat(accepted.submissionId()).isEqualTo(101L);
        assertThat(accepted.status()).isEqualTo(SubmissionStatus.QUEUED);
        assertThat(fakes.calls).contains("tx.commit", "events.publishEnqueued");
    }

    @Test
    void tra_ve_QUEUED_chu_khong_bao_gio_tra_ve_verdict() {
        var accepted = useCase.submit(command());

        assertThat(accepted.status()).isEqualTo(SubmissionStatus.QUEUED);
        assertThat(fakes.calls).noneMatch(c -> c.contains("judgeRuns") || c.contains("markDone")
                || c.contains("claim"));
    }

    @Test
    void bai_vao_hang_doi_o_muc_uu_tien_live() {
        useCase.submit(command());

        assertThat(fakes.queue.enqueuedPriority).isEqualTo(DomainRules.PRIORITY_LIVE);
    }

    @Test
    void dong_dau_testdata_version_va_khoa_source() {
        useCase.submit(command());

        assertThat(fakes.submissions.inserted.testdataVersion()).isEqualTo(5);
        assertThat(fakes.submissions.inserted.sourceSha256()).isEqualTo(JudgingFakes.SHA);
        assertThat(fakes.submissions.inserted.userId()).isEqualTo(7L);
        assertThat(fakes.sourceBlobs.saved.sha256()).isEqualTo(JudgingFakes.SHA);
    }

    @Test
    @DisplayName("hỏng ở khâu validate thì KHÔNG có câu ghi nào chạy")
    void validate_hong_thi_khong_ghi_gi() {
        fakes.languages.enabled = null;

        assertThatExceptionOfType(JudgingException.class)
                .isThrownBy(() -> useCase.submit(command()))
                .satisfies(e -> assertThat(e.code()).isEqualTo("submission.language_not_available"));

        assertThat(fakes.calls).doesNotContain("tx.begin", "submissions.insert");
    }

    @Test
    void source_qua_64KB_bi_tu_choi_truoc_moi_cau_ghi() {
        var qua_dai = new SubmitSolutionUseCase.Command(
                42L, "cpp20", "a".repeat(DomainRules.MAX_SOURCE_BYTES + 1));

        assertThatExceptionOfType(JudgingException.class)
                .isThrownBy(() -> useCase.submit(qua_dai))
                .satisfies(e -> assertThat(e.code()).isEqualTo("submission.source_too_large"));

        assertThat(fakes.calls).isEmpty();
    }

    @Test
    void de_khong_ton_tai_thi_khong_ghi_gi() {
        var useCaseNoProblem = new SubmitSolutionUseCase(
                JudgingFakes.userIs(7L, Role.USER),
                new GetProblemUseCase(problemRepositoryReturning(null), statements(),
                        lichThi, JudgingFakes.userIs(7L, Role.USER)),
                fakes.languages, fakes.sourceBlobs, fakes.submissions, rateLimiter,
                lichThi, congTac, fakes.queue, fakes.publisher,
                JudgingFakes.properties(), fakes.txManager);

        assertThatExceptionOfType(ProblemNotFoundException.class)
                .isThrownBy(() -> useCaseNoProblem.submit(command()));
        assertThat(fakes.calls).doesNotContain("tx.begin");
    }

    @Test
    @DisplayName("★ FR-PROB-08 · đề đã gỡ xuống → từ chối, không ghi gì, không tốn lượt 10 giây")
    void de_da_go_xuong_thi_tu_choi() {
        assertThatExceptionOfType(JudgingException.class)
                .isThrownBy(() -> useCaseChoDeDaGo().submit(command()))
                .satisfies(e -> assertThat(e.code()).isEqualTo("submission.de_da_go_xuong"));

        assertThat(fakes.submissions.inserted).isNull();
        assertThat(rateLimiter.soLanGoi).isZero();
    }

    @Test
    @DisplayName("★ FR-PROB-08 · đề đã gỡ nhưng nằm trong kỳ thi đang chạy → vẫn nhận bài")
    void de_da_go_trong_ky_thi_dang_chay_thi_van_nhan() {
        lichThi.contestDangChay = 77L;

        useCaseChoDeDaGo().submit(command());

        assertThat(fakes.submissions.inserted.contestId()).isEqualTo(77L);
    }

    @Test
    void toString_cua_command_khong_chua_ma_nguon() {
        assertThat(command().toString()).doesNotContain("main", "return");
    }

    static GetProblemUseCase getProblemUseCaseTraVe(Long problemId, LichThiGia lichThi) {
        Problem de = problemId == null ? null : publishedProblem();
        return new GetProblemUseCase(problemRepositoryReturning(de), statements(), lichThi,
                JudgingFakes.userIs(9L, Role.ADMIN));
    }

    private SubmitSolutionUseCase useCaseChoDeDaGo() {
        return new SubmitSolutionUseCase(
                JudgingFakes.userIs(7L, Role.USER),
                new GetProblemUseCase(problemRepositoryReturning(deOTrangThai(ProblemStatus.RETIRED)),
                        statements(), lichThi, JudgingFakes.userIs(7L, Role.USER)),
                fakes.languages, fakes.sourceBlobs, fakes.submissions, rateLimiter,
                lichThi, congTac, fakes.queue, fakes.publisher,
                JudgingFakes.properties(), fakes.txManager);
    }

    private static Problem publishedProblem() {
        return deOTrangThai(ProblemStatus.PUBLISHED);
    }

    private static Problem deOTrangThai(ProblemStatus trangThai) {
        return new Problem(42L, "A-PLUS-B", "A + B", "Cộng hai số.",
                1000, 262_144, 65_536, CheckerType.TOKEN, null, ScoringMode.ALL_OR_NOTHING,
                FeedbackLevel.TEST_INDEX, trangThai, 5, 1L, false);
    }

    private static ProblemRepository problemRepositoryReturning(Problem problem) {
        return new ProblemRepository() {
            @Override
            public Optional<Problem> findPublishedByCode(String code) {
                return Optional.ofNullable(problem);
            }

            @Override
            public Optional<Problem> findPublishedById(long id) {
                return Optional.ofNullable(problem);
            }

            @Override
            public dev.oj.platform.web.CursorPage<ProblemListItem> danhSachDaXuatBan(
                    ListFilter loc, Long cursor, int size) {
                return new dev.oj.platform.web.CursorPage<>(java.util.List.of(), null);
            }
        };
    }

    private static dev.oj.problems.application.StatementService statements() {
        var renderer = new dev.oj.problems.application.port.StatementRenderer() {
            @Override
            public String render(String markdown) {
                return markdown;
            }

            @Override
            public String version() {
                return "test";
            }
        };
        var cache = new dev.oj.problems.application.port.RenderedStatementRepository() {
            @Override
            public Optional<String> tim(String hash, String version) {
                return Optional.empty();
            }

            @Override
            public void luu(String hash, String version, String html) {
            }
        };
        return new dev.oj.problems.application.StatementService(renderer, cache);
    }
}
