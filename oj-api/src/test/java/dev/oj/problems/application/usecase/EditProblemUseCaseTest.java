package dev.oj.problems.application.usecase;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ScoringMode;
import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.platform.jobs.Job;
import dev.oj.platform.jobs.JobParams;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.platform.jobs.JobStatus;
import dev.oj.platform.jobs.JobType;
import dev.oj.platform.jobs.JobsException;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.NghiaVuChamLai;
import dev.oj.problems.application.port.ProblemAuthoringRepository;
import dev.oj.problems.application.port.TestdataRepository;
import dev.oj.problems.domain.FeedbackLevel;
import dev.oj.problems.domain.Problem;
import dev.oj.problems.domain.ProblemStatus;
import dev.oj.problems.domain.ProblemsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EditProblemUseCaseTest {

    private static final long DE = 42L;
    private static final long SETTER = 2L;
    private static final Instant BAY_GIO = Instant.parse("2027-01-01T15:00:00Z");

    private final ProblemAuthoringRepository problems = mock();
    private final TestdataRepository testdata = mock();
    private final JobRepository jobs = mock();
    private final AuditLog audit = mock();
    private final PlatformTransactionManager txManager = mock();
    private Problem dangLuu = de("Đề bài", 1000, new BigDecimal("0.000001"));
    private EditProblemUseCase edit;

    @BeforeEach
    void dungKho() {
        var dongHo = Clock.fixed(BAY_GIO, ZoneOffset.UTC);
        var nguoiGoi = new CurrentUser(SETTER, "setter", Role.SETTER);
        when(problems.findForAuthorById(DE, SETTER, false)).thenAnswer(i -> Optional.of(dangLuu));
        when(problems.capNhat(eq(DE), any(), anyLong(), anyBoolean())).thenAnswer(i -> {
            ProblemAuthoringRepository.ProblemEdit sua = i.getArgument(1);
            dangLuu = de(sua.statementMd(), sua.timeLimitMs(), sua.checkerEpsilon());
            return true;
        });
        when(problems.coBaiNop(DE)).thenReturn(true);
        when(testdata.sangPhienBanMoi(DE, SETTER)).thenReturn(4);
        when(jobs.dangSong(any(), any())).thenReturn(Optional.empty());
        when(jobs.tao(any(), any(), any())).thenReturn(90L);
        var author = new AuthorProblemUseCase(() -> nguoiGoi, problems, audit, mock(ContestWindowQuery.class), dongHo);
        edit = new EditProblemUseCase(() -> nguoiGoi, author, problems, testdata, new NghiaVuChamLai(jobs),
                audit, dongHo, txManager);
    }

    @Test
    @DisplayName("★ đổi giới hạn khi đề đã có bài nộp → giữ khoá trước, rồi sang phiên bản mới và tạo việc chấm lại cho đúng phiên bản ấy")
    void doi_gioi_han_thi_cham_lai() {
        var daLuu = edit.sua(DE, lenh("Đề bài", 3000, "0.000001"), null);

        assertThat(daLuu.rejudgeJobId()).isEqualTo(90L);
        InOrder thuTu = inOrder(testdata, problems, jobs);
        thuTu.verify(testdata).khoaDe(DE);
        thuTu.verify(problems).capNhat(eq(DE), any(), eq(SETTER), eq(false));
        thuTu.verify(problems).coBaiNop(DE);
        thuTu.verify(jobs).dangSong(JobType.TESTDATA_IMPORT, "42");
        thuTu.verify(testdata).sangPhienBanMoi(DE, SETTER);
        thuTu.verify(jobs).tao(JobType.REJUDGE,
                Map.of(JobParams.PROBLEM_ID, DE, JobParams.TESTDATA_VERSION, 4), SETTER);
        verify(audit).ghi("PROBLEM_LIMITS_CHANGED", "problem", DE, Map.of(
                "before", "1000 ms, 262144 KB, float 0.000001, ALL_OR_NOTHING",
                "after", "3000 ms, 262144 KB, float 0.000001, ALL_OR_NOTHING",
                "version", 4, "rejudgeJobId", 90L));
    }

    @Test
    @DisplayName("chỉ sửa đề bài, hoặc viết lại cùng một sai số theo kiểu khác → không chấm lại")
    void khong_doi_cach_cham() {
        assertThat(edit.sua(DE, lenh("Đề bài viết lại", 1000, "0.0000010"), null).rejudgeJobId()).isNull();
        khongChamLai();
    }

    @Test
    @DisplayName("đề chưa có bài nộp nào → đổi giới hạn không sinh việc chấm lại")
    void chua_co_bai_nop() {
        when(problems.coBaiNop(DE)).thenReturn(false);

        assertThat(edit.sua(DE, lenh("Đề bài", 3000, "0.000001"), null).rejudgeJobId()).isNull();
        khongChamLai();
    }

    @Test
    @DisplayName("★ bản đang lưu không còn là bản người này mở → 409, cả lượt ghi bị huỷ và không chấm lại")
    void ban_da_cu() {
        String lucMo = EditProblemUseCase.revision(dangLuu);
        edit.sua(DE, lenh("Người thứ nhất sửa", 1000, "0.000001"), lucMo);
        verify(txManager, never()).rollback(any());

        assertThatThrownBy(() -> edit.sua(DE, lenh("Người thứ hai sửa", 3000, "0.000001"), lucMo))
                .isInstanceOfSatisfying(ProblemsException.class,
                        e -> assertThat(e.code()).isEqualTo("problem.da_bi_sua_noi_khac"));
        verify(txManager).rollback(any());
        khongChamLai();
    }

    @Test
    @DisplayName("★ lưu lại đúng nội dung đang có bằng dấu cũ (câu trả lời lần trước bị rớt mạng) → vẫn là lưu được, không báo nhầm có người khác sửa")
    void luu_lai_y_nguyen() {
        String lucMo = EditProblemUseCase.revision(dangLuu);
        String daLuu = edit.sua(DE, lenh("Đã sửa", 1000, "0.000001"), lucMo).revision();

        assertThat(edit.sua(DE, lenh("Đã sửa", 1000, "0.0000010"), lucMo).revision()).isEqualTo(daLuu);
    }

    @Test
    @DisplayName("★ bộ test đang được nạp → 409, không sao phiên bản và không tạo việc nào")
    void dang_nap_bo_test() {
        when(jobs.dangSong(JobType.TESTDATA_IMPORT, "42")).thenReturn(Optional.of(job(7L, JobType.TESTDATA_IMPORT)));

        assertThatThrownBy(() -> edit.sua(DE, lenh("Đề bài", 3000, "0.000001"), null))
                .isInstanceOfSatisfying(ProblemsException.class,
                        e -> assertThat(e.code()).isEqualTo("problem.dang_nap_testdata"));
        khongChamLai();
    }

    @Test
    @DisplayName("★ đang có việc chấm lại cũ → huỷ nó rồi mới tạo việc mới; nó vừa xong thì cứ tạo")
    void thay_viec_cham_lai_cu() {
        when(jobs.dangSong(JobType.REJUDGE, "42")).thenReturn(Optional.of(job(8L, JobType.REJUDGE)));

        assertThat(edit.sua(DE, lenh("Đề bài", 3000, "0.000001"), null).rejudgeJobId()).isEqualTo(90L);
        InOrder thuTu = inOrder(jobs);
        thuTu.verify(jobs).huy(8L, BAY_GIO);
        thuTu.verify(jobs).tao(eq(JobType.REJUDGE), any(), eq(SETTER));

        doThrow(JobsException.daKetThuc()).when(jobs).huy(8L, BAY_GIO);
        assertThat(edit.sua(DE, lenh("Đề bài", 4000, "0.000001"), null).rejudgeJobId()).isEqualTo(90L);
    }

    private void khongChamLai() {
        verify(testdata, never()).sangPhienBanMoi(anyLong(), anyLong());
        verify(testdata, never()).kichHoatPhienBan(anyLong(), anyInt());
        verify(jobs, never()).tao(any(), any(), any());
    }

    private static Job job(long id, JobType loai) {
        return new Job(id, loai, JobStatus.RUNNING, Map.of(), Map.of(), null, 0, "api-1", null, null,
                Instant.EPOCH, null, null, null);
    }

    private static AuthorProblemUseCase.Command lenh(String deBai, int thoiGian, String saiSo) {
        return new AuthorProblemUseCase.Command("DE", "Tiêu đề", deBai, thoiGian, 262_144, CheckerType.FLOAT,
                new BigDecimal(saiSo), ScoringMode.ALL_OR_NOTHING, FeedbackLevel.TEST_INDEX, false);
    }

    private static Problem de(String deBai, int thoiGian, BigDecimal saiSo) {
        return new Problem(DE, "DE", "Tiêu đề", deBai, thoiGian, 262_144, 65_536, CheckerType.FLOAT, saiSo,
                ScoringMode.ALL_OR_NOTHING, FeedbackLevel.TEST_INDEX, ProblemStatus.PUBLISHED, 3, SETTER, false);
    }
}
