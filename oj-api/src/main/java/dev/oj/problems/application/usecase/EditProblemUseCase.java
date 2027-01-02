package dev.oj.problems.application.usecase;

import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.security.CurrentUserProvider;
import dev.oj.platform.security.RequiresRole;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.NghiaVuChamLai;
import dev.oj.problems.application.StatementService;
import dev.oj.problems.application.port.ProblemAuthoringRepository;
import dev.oj.problems.application.port.TestdataRepository;
import dev.oj.problems.domain.Problem;
import dev.oj.problems.domain.ProblemsException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.Map;

/** Lưu một đề đã có: không đè bản của người khác, và đổi cách chấm thì bài cũ được chấm lại. */
@RequiresRole(Role.SETTER)
@Service
public class EditProblemUseCase {

    private final CurrentUserProvider currentUser;
    private final AuthorProblemUseCase authorProblem;
    private final ProblemAuthoringRepository problems;
    private final TestdataRepository testdata;
    private final NghiaVuChamLai chamLai;
    private final AuditLog auditLog;
    private final Clock clock;
    private final TransactionTemplate tx;

    public EditProblemUseCase(CurrentUserProvider currentUser, AuthorProblemUseCase authorProblem,
                              ProblemAuthoringRepository problems, TestdataRepository testdata,
                              NghiaVuChamLai chamLai, AuditLog auditLog, Clock clock,
                              @Qualifier("appTransactionManager") PlatformTransactionManager txManager) {
        this.currentUser = currentUser;
        this.authorProblem = authorProblem;
        this.problems = problems;
        this.testdata = testdata;
        this.chamLai = chamLai;
        this.auditLog = auditLog;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    /** @param revision bản mà người gọi đang sửa; null là không kiểm (trang mở từ trước bản này). */
    public DaLuu sua(long problemId, AuthorProblemUseCase.Command lenh, String revision) {
        return tx.execute(status -> {
            testdata.khoaDe(problemId);
            Problem cu = authorProblem.doc(problemId);
            authorProblem.sua(problemId, lenh);
            Problem moi = authorProblem.doc(problemId);
            String dauMoi = revision(moi);
            // So sau khi ghi: lưu lại đúng thứ đang có (câu trả lời lần trước bị rớt mạng) thì không đè mất gì.
            if (revision != null && !revision.equals(revision(cu)) && !dauMoi.equals(revision(cu))) {
                throw ProblemsException.daBiSuaNoiKhac();
            }
            return new DaLuu(dauMoi, chamLaiNeuDoiCachCham(cu, moi));
        });
    }

    private Long chamLaiNeuDoiCachCham(Problem cu, Problem moi) {
        long id = cu.id();
        if (cu.cachCham().equals(moi.cachCham()) || !cu.hasTestdata() || !problems.coBaiNop(id)) {
            return null;
        }
        chamLai.camKhiDangNap(id);
        long nguoiGoi = currentUser.current().id();
        int version = testdata.sangPhienBanMoi(id, nguoiGoi);
        long jobId = chamLai.khiDoiGioiHan(id, version, nguoiGoi, clock.instant());
        auditLog.ghi("PROBLEM_LIMITS_CHANGED", "problem", id,
                Map.of("before", cu.cachCham(), "after", moi.cachCham(),
                        "version", version, "rejudgeJobId", jobId));
        return jobId;
    }

    /** Dấu của phần sửa được. Không dùng updated_at: xuất bản hay nạp bộ test cũng đẩy nó lên. */
    public static String revision(Problem de) {
        return StatementService.bam(String.join("\n", de.title(), de.cachCham(), de.feedbackLevel().name(),
                String.valueOf(de.allowPublicSolutions()), de.statementMd()));
    }

    /** @param rejudgeJobId null nếu bài cũ không phải chấm lại. */
    public record DaLuu(String revision, Long rejudgeJobId) {
    }
}
