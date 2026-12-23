package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.DockerClientFactory;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RedisTreoHttpIT extends HttpIT {

    private static final Logger log = LoggerFactory.getLogger(RedisTreoHttpIT.class);

    private static final Duration NGUONG_CANH_BAO_P2 = Duration.ofMillis(800);

    @Autowired ClaimJudgeJobUseCase claimJudgeJob;
    @Autowired RecordJudgeResultUseCase recordResult;

    @Test
    @DisplayName("★ Redis treo: nộp bài vẫn 202 và KHÔNG treo theo Redis")
    void redis_treo_nop_bai_khong_treo_theo() {
        String token = bearerDev();
        quenLuotNopVuaRoi(SETTER_ID);
        assertThat(nopBai(bearer(SETTER_ID, "setter", Role.SETTER)).getStatusCode())
                .isEqualTo(HttpStatus.ACCEPTED);
        quenLuotNopVuaRoi(USER_ID);

        tamDungRedis();
        long batDau = System.nanoTime();
        ResponseEntity<Map<String, Object>> res;
        Duration mat;
        try {
            res = nopBai(token);
            mat = Duration.ofNanos(System.nanoTime() - batDau);
        } finally {
            tiepTucRedis();
        }
        log.info("POST /api/v1/submissions khi Redis treo: {}ms, HTTP {}",
                mat.toMillis(), res.getStatusCode().value());

        assertThat(res.getStatusCode())
                .as("Redis là cache và bộ đếm — nó treo không được thành lỗi của người nộp bài")
                .isEqualTo(HttpStatus.ACCEPTED);
        assertThat(mat)
                .as("nộp bài treo theo Redis: %sms", mat.toMillis())
                .isLessThan(NGUONG_CANH_BAO_P2);
    }

    @Test
    @DisplayName("★ SC-01 · Redis treo đúng lúc ghi verdict: verdict vẫn vào DB, và REST — đường trang lùi về khi luồng im — trả đúng")
    void redis_treo_khong_lam_mat_verdict() {
        String token = bearerDev();
        long id = ((Number) nopBai(token).getBody().get("submissionId")).longValue();
        int attempt = claimJudgeJob.claim(ClaimRequestDto.single("mac-m1max-host", "arm64"))
                .orElseThrow().attempt();

        RecordJudgeResultUseCase.Outcome ghi;
        ResponseEntity<Map<String, Object>> xem;
        tamDungRedis();
        try {
            ghi = recordResult.record(new JudgeResultDto(id, attempt, Verdict.AC, 100, 100, null, 3,
                    23, 8192, null, null, "mac-m1max-host", new BigDecimal("1.000"), Instant.now(),
                    List.of()));
            xem = goi(http.get().uri("/api/v1/submissions/{id}", id)
                    .header(HttpHeaders.AUTHORIZATION, token));
        } finally {
            tiepTucRedis();
        }

        assertThat(ghi).isEqualTo(RecordJudgeResultUseCase.Outcome.RECORDED);
        assertThat(xem.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(xem.getBody()).containsEntry("status", "DONE").containsEntry("verdict", "AC");
    }

    private ResponseEntity<Map<String, Object>> nopBai(String token) {
        return goi(http.post().uri("/api/v1/submissions")
                .header(HttpHeaders.AUTHORIZATION, token)
                .body(Map.of("problemId", PROBLEM_ID, "languageCode", "cpp20",
                        "source", "// EXPECT: AC\nint main(){}")));
    }

    private static void tamDungRedis() {
        DockerClientFactory.instance().client().pauseContainerCmd(REDIS.getContainerId()).exec();
    }

    private static void tiepTucRedis() {
        DockerClientFactory.instance().client().unpauseContainerCmd(REDIS.getContainerId()).exec();
    }
}
