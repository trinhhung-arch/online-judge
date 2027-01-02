package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.RejudgeJobHandler;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.platform.jobs.JobParams;
import dev.oj.platform.jobs.JobRepository;
import dev.oj.platform.jobs.JobStatus;
import dev.oj.platform.jobs.JobType;
import dev.oj.platform.jobs.JobsException;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Đổi giới hạn hoặc cách so đáp án của đề đã có bài nộp: bài cũ được chấm lại theo giá trị mới. */
class DoiCachChamIT extends DeDaXuatBanHttpIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired JobRepository jobs;
    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordJudgeResult;
    @Autowired RejudgeJobHandler chamLai;
    @Autowired @Qualifier("appTransactionManager") PlatformTransactionManager txManager;

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({"timeLimitMs, 3000", "memoryLimitKb, 65536", "checkerType, token", "checkerEpsilon, 0.0001"})
    @DisplayName("★ đổi giới hạn hoặc cách so khi đã có bài chấm xong → một việc chấm lại, và nó đưa bài cũ về chấm theo giá trị mới trên đúng bộ test cũ")
    void doi_cach_cham_thi_cham_lai(String truong, String moi) {
        long id = nopBai();
        JudgeJobDto luotCu = claimJudgeJob.claim(MAY).orElseThrow();
        ghiKetQua(luotCu);
        Map<String, Object> than = banDangLuu(chuDe());
        than.put(truong, moi);
        if ("token".equals(moi)) {
            than.remove("checkerEpsilon");
        }

        var traLoi = luu(chuDe(), than);

        assertThat(traLoi.getStatusCode().value()).isEqualTo(204);
        chamLai.chay(new JobContextGia(thamSo(viecChamLai(traLoi)), SETTER_ID));
        JudgeJobDto luotMoi = claimJudgeJob.claim(MAY).orElseThrow();
        assertThat(luotMoi.submissionId()).isEqualTo(id);
        assertThat(switch (truong) {
            case "timeLimitMs" -> String.valueOf(luotMoi.timeLimitMs());
            case "memoryLimitKb" -> String.valueOf(luotMoi.memoryLimitKb());
            case "checkerType" -> luotMoi.checkerType().code();
            default -> luotMoi.checkerEpsilon().toPlainString();
        }).isEqualTo(moi);
        assertThat(luotMoi.testcases()).isEqualTo(luotCu.testcases()).hasSize(2);
        assertThat(luotMoi.testdataManifestSha256()).isEqualTo(luotCu.testdataManifestSha256());
    }

    @Test
    @DisplayName("★ bài máy chấm đã nhận trước lúc đổi giới hạn → việc chấm lại đợi nó xong rồi đưa nó về chấm theo giới hạn mới")
    void bai_dang_cham_luc_doi() {
        long id = nopBai();
        JudgeJobDto dangCham = claimJudgeJob.claim(MAY).orElseThrow();
        var ctx = new JobContextGia(thamSo(viecChamLai(luu(chuDe(), voi("timeLimitMs", 3000)))), SETTER_ID);

        assertThatThrownBy(() -> chamLai.chay(ctx)).isInstanceOf(JobsException.class)
                .hasMessageContaining("bộ test hoặc giới hạn cũ");
        ghiKetQua(dangCham);
        chamLai.chay(ctx);

        assertThat(claimJudgeJob.claim(MAY)).get()
                .returns(id, JudgeJobDto::submissionId).returns(3000, JudgeJobDto::timeLimitMs);
    }

    @Test
    @DisplayName("★ phiên bản mới mang đủ test và nội dung test mẫu của phiên bản cũ; phiên bản cũ còn nguyên để đối chiếu")
    void phien_ban_moi_mang_du_bo_test() {
        String boTest = boTestCua(1);
        nopBai();
        luu(chuDe(), voi("timeLimitMs", 3000));

        assertThat(phienBanDangDung()).isEqualTo(2);
        assertThat(boTestCua(2)).isEqualTo(boTest).contains("VAO-MAU,RA-MAU");
        assertThat(boTestCua(1)).isEqualTo(boTest);
    }

    @Test
    @DisplayName("chỉ sửa đề bài, hoặc đề chưa có bài nộp nào → không chấm lại, không đổi phiên bản bộ test")
    void khong_can_cham_lai() {
        assertThat(luu(chuDe(), voi("timeLimitMs", 3000)).getHeaders().getFirst("X-Rejudge-Job")).isNull();
        nopBai();
        assertThat(luu(chuDe(), voi("statementMd", "In ra diện tích, 6 chữ số.")).getHeaders()
                .getFirst("X-Rejudge-Job")).isNull();

        assertThat(jdbc.sql("""
                SELECT count(*) FROM jobs
                """).query(Integer.class).single()).isZero();
        assertThat(phienBanDangDung()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ đổi giới hạn lần nữa khi việc chấm lại trước chưa xong → việc cũ dừng, việc mới thay nó và người vừa sửa xem được tiến độ")
    void doi_lan_nua_khi_dang_cham_lai() {
        nopBai();
        long viecCu = viecChamLai(luu(chuDe(), voi("timeLimitMs", 3000)));
        String admin = bearer(ADMIN_ID, "admin", Role.ADMIN);
        long viecMoi = viecChamLai(luu(admin, voi("timeLimitMs", 4000)));

        assertThat(jobs.timTheoId(viecCu).orElseThrow().status()).isEqualTo(JobStatus.CANCELLED);
        assertThat(jobs.timChoNguoiGoi(viecMoi, ADMIN_ID, false)).isPresent();
        assertThat(thamSo(viecMoi)).containsEntry(JobParams.TESTDATA_VERSION, phienBanDangDung());
    }

    @Test
    @DisplayName("★ bộ test đang được nạp → 409 và không lưu gì, kể cả phần chữ")
    void dang_nap_bo_test() {
        nopBai();
        jobs.tao(JobType.TESTDATA_IMPORT, Map.of(JobParams.PROBLEM_ID, de), SETTER_ID);
        Map<String, Object> than = voi("timeLimitMs", 3000);
        than.put("statementMd", "Chữ mới");

        assertThat(luu(chuDe(), than)).returns(409, r -> r.getStatusCode().value())
                .satisfies(r -> assertThat(r.getBody()).containsEntry("code", "problem.dang_nap_testdata"));
        assertThat(banDangLuu(chuDe())).containsEntry("timeLimitMs", 1000)
                .containsEntry("statementMd", "In ra diện tích.");
    }

    @Test
    @DisplayName("★ đang đổi giới hạn thì bài nộp vào đề ấy đợi tới lúc ghi xong: không bài nào lọt qua với giới hạn cũ")
    void bai_nop_doi_luot_sua() {
        var nop = new TransactionTemplate(txManager).execute(s -> {
            testdata.khoaDe(de);
            var dangNop = CompletableFuture.supplyAsync(this::nopBai);
            assertThatThrownBy(() -> dangNop.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return dangNop;
        });

        assertThat(nop.orTimeout(5, TimeUnit.SECONDS).join()).isPositive();
    }

    @Test
    @DisplayName("★ gói test mới tới đúng lúc giới hạn đang được lưu → nó đợi lưu xong rồi lấy số phiên bản sau, không ghi đè lên phiên bản vừa tạo")
    void nap_bo_test_doi_luot_sua() {
        var so = new TransactionTemplate(txManager).execute(s -> {
            testdata.khoaDe(de);
            testdata.sangPhienBanMoi(de, SETTER_ID);
            var dangLay = CompletableFuture.supplyAsync(() -> testdata.phienBanKeTiep(de));
            assertThatThrownBy(() -> dangLay.get(700, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return dangLay;
        });

        assertThat(so.orTimeout(5, TimeUnit.SECONDS).join()).isEqualTo(3);
    }

    private static long viecChamLai(ResponseEntity<?> traLoi) {
        assertThat(traLoi.getHeaders().getFirst("X-Rejudge-Job")).as("phải có việc chấm lại").isNotNull();
        return Long.parseLong(traLoi.getHeaders().getFirst("X-Rejudge-Job"));
    }

    private Map<String, Object> thamSo(long jobId) {
        return jobs.timTheoId(jobId).orElseThrow().params();
    }

    private String boTestCua(int version) {
        return jdbc.sql("""
                SELECT v.manifest_sha256 || ' ' || v.test_count || ' ' || v.total_bytes || ' '
                       || string_agg(concat_ws(',', t.ordinal, t.is_sample, t.input_sha256, t.output_sha256,
                                               t.input_bytes, t.output_bytes, c.input_text, c.output_text),
                                     ';' ORDER BY t.ordinal)
                  FROM testdata_versions v
                  JOIN testcases t ON t.problem_id = v.problem_id AND t.testdata_version = v.version
                  LEFT JOIN sample_testcase_contents c ON c.testcase_id = t.id
                 WHERE v.problem_id = :de AND v.version = :version
                 GROUP BY v.manifest_sha256, v.test_count, v.total_bytes
                """).param("de", de).param("version", version).query(String.class).single();
    }

    private void ghiKetQua(JudgeJobDto luot) {
        recordJudgeResult.record(new JudgeResultDto(luot.submissionId(), luot.attempt(), Verdict.TLE, 0, 100, 1, 1,
                1000, 8192, null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(), List.of()));
    }
}
