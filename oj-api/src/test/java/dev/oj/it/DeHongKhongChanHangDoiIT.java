package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.ReapStaleJobsUseCase;
import dev.oj.judging.application.usecase.SubmitSolutionUseCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DeHongKhongChanHangDoiIT extends HttpIT {

    private static final ClaimRequestDto MAY = ClaimRequestDto.single("mac-m1max-host", "arm64");

    @Autowired SubmitSolutionUseCase submit;
    @Autowired ClaimJudgeJobUseCase claim;
    @Autowired ReapStaleJobsUseCase reaper;

    @Test
    @DisplayName("đề SUBTASK không có nhóm: bài của đề khác vẫn được chấm, bài hỏng kết thúc bằng IE")
    void de_hong_khong_chan_de_khac() {
        long deKhac = nhanBanDe();
        jdbc.sql("UPDATE problems SET scoring_mode = 'SUBTASK' WHERE id = 1").update();
        long baiHong = nop(1L, "int main(){}");
        long baiLanh = nop(deKhac, "int main(){return 0;}");

        assertThat(claim.claim(MAY)).isEmpty();
        assertThat(claim.claim(MAY).map(JudgeJobDto::submissionId)).contains(baiLanh);

        for (int luot = 1; luot <= 3; luot++) {
            hetHanLease(baiHong);
            reaper.reap();
            claim.claim(MAY);
        }
        assertThat(jdbc.sql("SELECT verdict FROM submissions WHERE id = :id")
                .param("id", baiHong).query(String.class).single()).isEqualTo("IE");
        assertThat(jdbc.sql("SELECT submission_id FROM judge_queue").query(Long.class).list())
                .containsExactly(baiLanh);
    }

    @Test
    @DisplayName("SETTER lưu SUBTASK thì bị từ chối 400, đề giữ nguyên cách tính cũ")
    void tu_choi_subtask() {
        Map<String, Object> sua = new LinkedHashMap<>();
        sua.put("code", "A-PLUS-B");
        sua.put("title", "A cong B");
        sua.put("statementMd", "Cho a va b. In ra tong.");
        sua.put("timeLimitMs", 1000);
        sua.put("memoryLimitKb", 262_144);
        sua.put("scoringMode", "SUBTASK");
        sua.put("feedbackLevel", "NONE");

        var res = goi(http.put().uri("/api/v1/problems/1")
                .header("Authorization", "Bearer " + tokenCua("setter")).body(sua));

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(String.valueOf(res.getBody())).contains("problem.chua_co_nhom_test");
        assertThat(jdbc.sql("SELECT scoring_mode FROM problems WHERE id = 1")
                .query(String.class).single()).isEqualTo("ALL_OR_NOTHING");
    }

    private long nop(long de, String ma) {
        quenLuotNopVuaRoi(USER_ID);
        return submit.submit(new SubmitSolutionUseCase.Command(de, "cpp20", ma)).submissionId();
    }

    private void hetHanLease(long bai) {
        jdbc.sql("""
                UPDATE judge_queue SET lease_until = now() - interval '1 second'
                 WHERE submission_id = :id AND claimed_at IS NOT NULL
                """).param("id", bai).update();
    }

    private long nhanBanDe() {
        long moi = jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms,
                                      memory_limit_kb, owner_id, status, published_at,
                                      current_testdata_version)
                SELECT 'DE-KHAC', 'De khac', statement_md, statement_hash, time_limit_ms,
                       memory_limit_kb, owner_id, 'PUBLISHED', now(), 1
                  FROM problems WHERE id = 1
                RETURNING id
                """).query(Long.class).single();
        jdbc.sql("""
                INSERT INTO testdata_versions (problem_id, version, manifest_sha256, test_count,
                                               total_bytes, created_by)
                SELECT :moi, version, manifest_sha256, test_count, total_bytes, created_by
                  FROM testdata_versions WHERE problem_id = 1 AND version = 1
                """).param("moi", moi).update();
        jdbc.sql("""
                INSERT INTO testcases (problem_id, testdata_version, ordinal, is_sample,
                                       input_sha256, output_sha256, input_bytes, output_bytes)
                SELECT :moi, testdata_version, ordinal, is_sample, input_sha256, output_sha256,
                       input_bytes, output_bytes
                  FROM testcases WHERE problem_id = 1 AND testdata_version = 1
                """).param("moi", moi).update();
        return moi;
    }
}
