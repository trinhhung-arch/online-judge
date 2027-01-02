package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.RejudgeJobHandler;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.judging.domain.DomainRules;
import dev.oj.platform.jobs.JobsException;
import dev.oj.platform.settings.SystemSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class RejudgeIT extends PostgresIT {

    @Autowired
    private RejudgeJobHandler handler;

    @Autowired
    private RejudgeRepository rejudge;

    @Autowired
    private ClaimJudgeJobUseCase claimJudgeJob;

    @Autowired
    private RecordJudgeResultUseCase recordResult;

    private JobContextGia ctx;

    @BeforeEach
    void dungContext() {
        ctx = new JobContextGia(Map.of(RejudgeJobHandler.THAM_SO_DE, PROBLEM_ID), ADMIN_ID);
    }

    @Test
    @DisplayName("★ trần 30% chặn thật: hàng đợi rejudge không bao giờ vượt max-in-flight")
    void tran_chan_that() {
        taoBaiDaCham(10);

        assertThatExceptionOfType(JobsException.class)
                .isThrownBy(() -> handler.chay(ctx))
                .satisfies(e -> assertThat(e.code())
                        .as("đầy trần thì job NHƯỜNG LƯỢT, không kết thúc")
                        .isEqualTo("job.tam_nghi"))
                .satisfies(e -> assertThat(e.motNhip())
                        .as("máy chấm rút bài trong chừng một giây, nghỉ lâu hơn là để nó ngồi không")
                        .isTrue());

        assertThat(dangChoRejudge())
                .as("max-in-flight = 2, nên tối đa 2 dòng rejudge chờ cùng lúc")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("★ DS-33 · bài chấm lại đang nằm trên máy chấm cũng tính vào trần: xong bài nào mới đẩy thêm bài ấy")
    void bai_dang_cham_cung_tinh_vao_tran() {
        taoBaiDaCham(6);
        dayToiKhiNghi();
        var dangCham = claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64")).orElseThrow();
        claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64")).orElseThrow();

        dayToiKhiNghi();
        assertThat(dangChoRejudge()).as("hai bài đang chấm đã là 2 trên 6 slot").isEqualTo(2);

        xong(dangCham.submissionId(), dangCham.attempt());
        dayToiKhiNghi();
        assertThat(dangChoRejudge()).as("một slot trống thì đẩy đúng một bài").isEqualTo(2);
        assertThat(ctx.daXongCuoi).isEqualTo(3);
    }

    @Test
    @DisplayName("★ chạy tiếp từ cursor_state, không đẩy lại bài đã đẩy")
    void chay_tiep_tu_cursor() {
        List<Long> bai = taoBaiDaCham(6);

        chayRoiDonHangDoi();
        long viTri1 = viTriDaLuu();

        chayRoiDonHangDoi();
        long viTri2 = viTriDaLuu();

        assertThat(viTri1).isEqualTo(bai.get(1));
        assertThat(viTri2).isEqualTo(bai.get(3));
    }

    @Test
    @DisplayName("★ tiến độ cộng dồn qua các lần tạm nghỉ, không đếm lại từ đầu")
    void tien_do_cong_don_qua_cac_lan_tam_nghi() {
        taoBaiDaCham(6);

        chayRoiDonHangDoi();
        assertThat(ctx.daXongCuoi).as("lô 1").isEqualTo(2);

        chayRoiDonHangDoi();
        assertThat(ctx.daXongCuoi).as("lô 2 — phải là 4, không phải 2 lần nữa").isEqualTo(4);

        chayRoiDonHangDoi();
        assertThat(ctx.daXongCuoi).as("lô 3").isEqualTo(6);

        assertThat(ctx.tongCuoi).as("tổng không đổi giữa các lượt").isEqualTo(6);
    }

    @Test
    @DisplayName("duyệt hết đề thì job kết thúc bình thường, tiến độ bằng tổng")
    void duyet_het_thi_xong() {
        taoBaiDaCham(3);

        for (int i = 0; i < 3; i++) {
            try {
                handler.chay(ctx);
                assertThat(ctx.daXongCuoi).isEqualTo(ctx.tongCuoi);
                return;
            } catch (JobsException e) {
                donHangDoi();
            }
        }
        throw new AssertionError("job không kết thúc sau khi duyệt hết bài");
    }

    @Test
    @DisplayName("★ kỳ thi khai mạc giữa chừng thì job tự nhường lượt")
    void ky_thi_khai_mac_giua_chung() {
        taoBaiDaCham(4);
        moKyThiDangChay();

        assertThatExceptionOfType(JobsException.class)
                .isThrownBy(() -> handler.chay(ctx))
                .satisfies(e -> assertThat(e.code()).isEqualTo("job.tam_nghi"))
                .satisfies(e -> assertThat(e.motNhip()).as("kỳ thi kéo dài, đừng hỏi lại dồn dập").isFalse());

        assertThat(dangChoRejudge())
                .as("không một bài nào được đẩy trong lúc có kỳ thi")
                .isZero();
    }

    @Test
    @DisplayName("công tắc rejudge.enabled tắt giữa chừng thì dừng ngay")
    void cong_tac_tat_giua_chung() {
        taoBaiDaCham(4);
        congTac.dat(SystemSettings.REJUDGE, false, ADMIN_ID);

        assertThatExceptionOfType(JobsException.class).isThrownBy(() -> handler.chay(ctx));

        assertThat(dangChoRejudge()).isZero();
    }

    @Test
    @DisplayName("★ verdict cũ giữ nguyên, attempt không bị đụng")
    void verdict_cu_giu_nguyen() {
        long id = taoBaiDaCham(1).get(0);
        int attemptTruoc = jdbc.sql("SELECT attempt FROM submissions WHERE id = :id")
                .param("id", id).query(Integer.class).single();

        rejudge.dayVaoHangDoi(List.of(id));

        var sau = jdbc.sql("SELECT status, verdict, attempt FROM submissions WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> List.of(rs.getString(1), rs.getString(2), rs.getInt(3)))
                .single();
        assertThat(sau.get(0)).isEqualTo("QUEUED");
        assertThat(sau.get(1)).as("verdict cũ vẫn còn để UI hiện 'WA · đang chấm lại'")
                .isEqualTo("WA");
        assertThat(sau.get(2)).isEqualTo(attemptTruoc);
    }

    @Test
    @DisplayName("★ FR-PROB-10 · đổi testdata rồi chấm lại thì worker nhận bộ test MỚI, không phải bộ test lúc nộp")
    void cham_lai_bang_bo_test_hien_tai() {
        long id = taoBaiDaCham(1).get(0);
        doiSangPhienBan2();

        rejudge.dayVaoHangDoi(List.of(id));

        var job = claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64"))
                .orElseThrow();
        assertThat(job.submissionId()).isEqualTo(id);
        assertThat(job.testdataVersion())
                .as("chấm lại bằng bộ test cũ thì verdict sai vẫn y nguyên")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("★ CL-13 · judge_runs giữ phiên bản testdata của từng lượt: lượt chấm trước khi đổi vẫn ghi 1")
    void lich_su_giu_phien_ban_tung_luot() {
        long id = taoBaiDaCham(1).get(0);

        chamLai(id);
        doiSangPhienBan2();
        chamLai(id);

        assertThat(jdbc.sql("""
                SELECT testdata_version FROM judge_runs
                 WHERE submission_id = :id ORDER BY attempt
                """).param("id", id).query(Integer.class).list()).containsExactly(1, 2);
    }

    private void chamLai(long id) {
        rejudge.dayVaoHangDoi(List.of(id));
        xong(id, claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64"))
                .orElseThrow().attempt());
    }

    private void xong(long id, int attempt) {
        assertThat(recordResult.record(new JudgeResultDto(id, attempt, Verdict.AC, 100, 100, null,
                3, 23, 8192, null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(),
                List.of()))).isEqualTo(RecordJudgeResultUseCase.Outcome.RECORDED);
    }

    private void doiSangPhienBan2() {
        jdbc.sql("""
                INSERT INTO testdata_versions (problem_id, version, manifest_sha256, test_count,
                                               total_bytes, created_by)
                SELECT problem_id, 2, manifest_sha256, test_count, total_bytes, created_by
                  FROM testdata_versions WHERE problem_id = :p AND version = 1
                """).param("p", PROBLEM_ID).update();
        jdbc.sql("""
                INSERT INTO testcases (problem_id, testdata_version, ordinal, is_sample,
                                       input_sha256, output_sha256, input_bytes, output_bytes)
                SELECT problem_id, 2, ordinal, is_sample, input_sha256, output_sha256,
                       input_bytes, output_bytes
                  FROM testcases WHERE problem_id = :p AND testdata_version = 1
                """).param("p", PROBLEM_ID).update();
        jdbc.sql("UPDATE problems SET current_testdata_version = 2 WHERE id = :p")
                .param("p", PROBLEM_ID).update();
    }

    private void chayRoiDonHangDoi() {
        dayToiKhiNghi();
        donHangDoi();
    }

    private void dayToiKhiNghi() {
        try {
            handler.chay(ctx);
        } catch (JobsException e) {
            assertThat(e.code()).isEqualTo("job.tam_nghi");
        }
    }

    private void donHangDoi() {
        jdbc.sql("DELETE FROM judge_queue WHERE priority = :p")
                .param("p", DomainRules.PRIORITY_REJUDGE).update();
    }

    private long viTriDaLuu() {
        return ((Number) ctx.viTriDaLuu.get("lastSubmissionId")).longValue();
    }

    private int dangChoRejudge() {
        return jdbc.sql("SELECT count(*) FROM judge_queue WHERE priority = :p")
                .param("p", DomainRules.PRIORITY_REJUDGE).query(Integer.class).single();
    }

    private void moKyThiDangChay() {
        jdbc.sql("""
                INSERT INTO contests (slug, title, format, starts_at, ends_at, created_by)
                VALUES ('dang-thi', 'Đang thi', 'ICPC', now() - interval '1 hour',
                        now() + interval '1 hour', :u)
                """).param("u", ADMIN_ID).update();
    }

    private List<Long> taoBaiDaCham(int soLuong) {
        jdbc.sql("""
                INSERT INTO source_blobs (sha256, content, byte_size) VALUES
                (:sha, 'int main(){}', 12) ON CONFLICT DO NOTHING
                """)
                .param("sha", "a".repeat(64)).update();
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < soLuong; i++) {
            ids.add(jdbc.sql("""
                    INSERT INTO submissions (user_id, problem_id, language_id, source_sha256,
                                             source_bytes, testdata_version, status, attempt,
                                             verdict, score, max_score, judged_at)
                    VALUES (:u, :p, 1, :sha, 12, 1, 'DONE', 1, 'WA', 0, 100, :luc)
                    RETURNING id
                    """)
                    .param("u", USER_ID).param("p", PROBLEM_ID).param("sha", "a".repeat(64))
                    .param("luc", OffsetDateTime.now())
                    .query(Long.class).single());
        }
        return ids;
    }
}

