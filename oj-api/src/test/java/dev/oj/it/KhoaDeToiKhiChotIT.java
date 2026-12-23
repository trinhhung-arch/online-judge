package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contract.CheckerType;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase.Outcome;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import dev.oj.problems.application.usecase.ImportTestdataUseCase;
import dev.oj.problems.domain.FeedbackLevel;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KhoaDeToiKhiChotIT extends PostgresIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired ContestRepository contests;
    @Autowired ContestAuthoringRepository soanKyThi;
    @Autowired StandingsUpdater updater;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired AuthorProblemUseCase authorProblem;
    @Autowired ImportTestdataUseCase importTestdata;

    @Test
    @DisplayName("★ FR-PROB-11 · hết giờ mà bảng chưa chốt → chưa sửa được đề, chưa nạp được bộ test; chốt rồi thì được")
    void khoa_toi_khi_bang_chot() {
        long id = kyThiDangChay();
        hetGio(id, "1 minute");

        vaiSetter(() -> {
            biTuChoi(this::suaDe);
            biTuChoi(() -> importTestdata.thucHien(PROBLEM_ID,
                    new ByteArrayInputStream(new byte[] {'P', 'K'}), 2));
            contests.chotBangXepHang(id, Instant.now());
            suaDe();
        });
    }

    @Test
    @DisplayName("★ hết giờ đã lâu mà còn một bài chưa chấm → đề vẫn khoá; chấm xong thì bảng tự chốt và đề mở khoá")
    void con_bai_cho_thi_con_khoa() {
        long id = kyThiDangChay();
        long bai = nopBai();
        hetGio(id, "10 minutes");
        updater.nhip();
        vaiSetter(() -> biTuChoi(this::suaDe));

        JudgeJobDto job = claimJudgeJob.claim(MAY).orElseThrow();
        assertThat(job.submissionId()).isEqualTo(bai);
        assertThat(recordJudgeResult.record(khongDiem(job))).isEqualTo(Outcome.RECORDED);
        updater.nhip();
        updater.nhip();

        vaiSetter(this::suaDe);
    }

    @Test
    @DisplayName("★ FR-PROB-08 · bảng chưa chốt thì chưa gỡ được đề; gỡ xuống rồi thì đề thôi nhận bài")
    void go_xuong_phai_cho_chot_bang() {
        long id = kyThiDangChay();
        vaiSetter(() -> biTuChoi(() -> authorProblem.goXuong(PROBLEM_ID)));
        hetGio(id, "1 minute");
        vaiSetter(() -> {
            biTuChoi(() -> authorProblem.goXuong(PROBLEM_ID));
            contests.chotBangXepHang(id, Instant.now());
            authorProblem.goXuong(PROBLEM_ID);
        });

        deThoiNhanBai();
    }

    @Test
    @DisplayName("★ FR-PROB-08 · đề đã gỡ được mượn vào kỳ thi → trong giờ thi vẫn nhận bài, hết giờ thì thôi")
    void de_da_go_van_nhan_bai_trong_ky_thi() {
        vaiSetter(() -> authorProblem.goXuong(PROBLEM_ID));
        long id = kyThiDangChay();

        assertThat(nopBai()).isPositive();

        hetGio(id, "1 minute");
        quenLuotNopVuaRoi(USER_ID);
        deThoiNhanBai();
    }

    private long nopBai() {
        dongVaiNguoiDungDev();   // vaiSetter đóng vai xong là bỏ vai, không trả lại vai cũ
        return submitSolution.submit(new SubmitSolutionUseCase.Command(
                PROBLEM_ID, "cpp20", "// EXPECT: WA\nint main(){}")).submissionId();
    }

    private void deThoiNhanBai() {
        assertThatThrownBy(this::nopBai)
                .hasFieldOrPropertyWithValue("code", "submission.de_da_go_xuong");
    }

    private long kyThiDangChay() {
        Instant bayGio = Instant.now();
        long id = contests.tao(new ContestRepository.ContestMoi("khoa-de-" + System.nanoTime(),
                "Thi thử", "ICPC", bayGio.minus(Duration.ofHours(2)),
                bayGio.plus(Duration.ofHours(1)), null, 20, false, true, ADMIN_ID));
        soanKyThi.themDe(id, PROBLEM_ID, "A", 100, ADMIN_ID, true);
        return id;
    }

    private void hetGio(long id, String tuLau) {
        jdbc.sql("UPDATE contests SET ends_at = now() - CAST(:tuLau AS interval) WHERE id = :id")
                .param("tuLau", tuLau).param("id", id).update();
    }

    private void suaDe() {
        authorProblem.sua(PROBLEM_ID, new AuthorProblemUseCase.Command("A-PLUS-B", "Tiêu đề mới",
                "Nội dung mới", 1000, 262_144, CheckerType.TOKEN, null,
                ScoringMode.ALL_OR_NOTHING, FeedbackLevel.TEST_INDEX, false));
    }

    private static JudgeResultDto khongDiem(JudgeJobDto job) {
        return new JudgeResultDto(job.submissionId(), job.attempt(), Verdict.WA, 0, 100, 1, 1, 23,
                8192, null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(),
                List.of());
    }

    private static void vaiSetter(Runnable viec) {
        try (var vai = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            assertThat(vai).isNotNull();
            viec.run();
        }
    }

    private static void biTuChoi(ThrowingCallable viec) {
        assertThatThrownBy(viec)
                .hasFieldOrPropertyWithValue("code", "problem.dang_trong_ky_thi");
    }
}
