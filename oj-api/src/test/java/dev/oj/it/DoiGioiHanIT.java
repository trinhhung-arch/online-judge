package dev.oj.it;

import dev.oj.contract.CheckerType;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.ScoringMode;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.RejudgeJobHandler;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import dev.oj.problems.application.port.TestdataRepository;
import dev.oj.problems.application.usecase.AuthorProblemUseCase;
import dev.oj.problems.application.usecase.AuthorProblemUseCase.Command;
import dev.oj.problems.domain.FeedbackLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DoiGioiHanIT extends PostgresIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired AuthorProblemUseCase authorProblem;
    @Autowired TestdataRepository testdata;
    @Autowired SubmitSolutionUseCase submitSolution;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired RejudgeJobHandler chamLai;

    private long de;

    @BeforeEach
    void deCoBoTest() {
        try (var vai = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            assertThat(vai).isNotNull();
            de = authorProblem.tao(lenh("Đề gốc", "Nội dung", 1000, 262_144, "0.000001", FeedbackLevel.TEST_INDEX));
            testdata.taoPhienBan(de, 1, "e".repeat(64), 1, 2, SETTER_ID);
            testdata.themTestcase(de, 1, 1, false, "c".repeat(64), "d".repeat(64), 1, 1);
            testdata.kichHoatPhienBan(de, 1);
            authorProblem.xuatBan(de);
        }
    }

    private static Command lenh(String tieuDe, String deBai, int ms, int kb, String epsilon, FeedbackLevel phanHoi) {
        return new Command("DOI-GIOI-HAN", tieuDe, deBai, ms, kb, CheckerType.FLOAT, new BigDecimal(epsilon),
                ScoringMode.ALL_OR_NOTHING, phanHoi, false);
    }

    private void sua(Command lenh) {
        try (var vai = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
            assertThat(vai).isNotNull();
            authorProblem.sua(de, lenh);
        }
    }

    private long nopBai(String ngonNgu) {
        quenLuotNopVuaRoi(USER_ID);
        try (var vai = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
            assertThat(vai).isNotNull();
            return submitSolution.submit(new SubmitSolutionUseCase.Command(de, ngonNgu, "int main(){}"))
                    .submissionId();
        }
    }

    private void ghiKetQua(JudgeJobDto viec, Verdict verdict) {
        int diem = verdict == Verdict.AC ? 100 : 0;
        recordJudgeResult.record(new JudgeResultDto(viec.submissionId(), viec.attempt(), verdict, diem, 100,
                verdict == Verdict.AC ? null : 1, 1, 1000, 8192, null, null, "mac-m1max-host",
                new BigDecimal("1.000"), Instant.now(), List.of()));
    }

    private String verdict(long bai) {
        return jdbc.sql("SELECT concat_ws(' ', status, verdict, attempt) FROM submissions WHERE id = :id")
                .param("id", bai).query(String.class).single();
    }

    @Test
    @DisplayName("★ DG-04 · đổi tiêu đề, đề bài hoặc mức phản hồi → bài đã chấm giữ nguyên kết quả, không job nào được tạo")
    void dg04_doi_phan_khong_anh_huong_ket_qua() {
        long bai = nopBai("cpp20");
        ghiKetQua(claimJudgeJob.claim(MAY).orElseThrow(), Verdict.WA);
        String truoc = verdict(bai);

        sua(lenh("Tên mới", "Đề bài mới", 1000, 262_144, "0.000001", FeedbackLevel.NONE));

        assertThat(jdbc.sql("SELECT count(*) FROM jobs").query(Integer.class).single()).isZero();
        assertThat(verdict(bai)).isEqualTo(truoc);
        assertThat(claimJudgeJob.claim(MAY)).isEmpty();
    }

    @Test
    @DisplayName("★ DG-05 · SS-05 · bài còn xếp hàng lúc đổi giới hạn → máy chấm nhận giới hạn, bộ nhớ và epsilon mới")
    void dg05_bai_con_xep_hang() {
        nopBai("cpp20");

        sua(lenh("Đề gốc", "Nội dung", 3000, 65_536, "1E-9", FeedbackLevel.TEST_INDEX));

        var viec = claimJudgeJob.claim(MAY).orElseThrow();
        assertThat(viec.timeLimitMs()).isEqualTo(3000);
        assertThat(viec.memoryLimitKb()).isEqualTo(65_536);
        assertThat(viec.checkerType()).isEqualTo(CheckerType.FLOAT);
        assertThat(viec.checkerEpsilon()).isEqualByComparingTo("0.000000001");
    }

    @Test
    @DisplayName("★ GT-06 · bài Python của cùng đề → giới hạn nhân hệ số của Python, bộ nhớ cộng phần của trình thông dịch")
    void gt06_python() {
        nopBai("py311");

        var viec = claimJudgeJob.claim(MAY).orElseThrow();

        assertThat(viec.timeLimitMs()).isEqualTo(4030);
        assertThat(viec.memoryLimitKb()).isEqualTo(294_912);
    }

    @Test
    @DisplayName("★ DG-07 · ADMIN chấm lại sau khi nới giới hạn → bài cũ chạy lại bằng giới hạn mới và nhận kết quả mới")
    void dg07_cham_lai_bang_tay() {
        long bai = nopBai("cpp20");
        ghiKetQua(claimJudgeJob.claim(MAY).orElseThrow(), Verdict.TLE);
        sua(lenh("Đề gốc", "Nội dung", 3000, 262_144, "0.000001", FeedbackLevel.TEST_INDEX));

        chamLai.chay(new JobContextGia(Map.of(RejudgeJobHandler.THAM_SO_DE, de), ADMIN_ID));

        var viec = claimJudgeJob.claim(MAY).orElseThrow();
        assertThat(viec.submissionId()).isEqualTo(bai);
        assertThat(viec.timeLimitMs()).isEqualTo(3000);
        ghiKetQua(viec, Verdict.AC);
        assertThat(verdict(bai)).isEqualTo("DONE AC 2");
    }

    @Test
    @DisplayName("★ DG-11 · đổi giới hạn khi chưa ai nộp → không tạo job nào")
    void dg11_chua_ai_nop() {
        sua(lenh("Đề gốc", "Nội dung", 3000, 65_536, "0.0001", FeedbackLevel.TEST_INDEX));

        assertThat(jdbc.sql("SELECT count(*) FROM jobs").query(Integer.class).single()).isZero();
    }
}
