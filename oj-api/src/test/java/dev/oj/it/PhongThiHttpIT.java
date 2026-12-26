package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeEndpoints;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.platform.security.CurrentUserProvider.CurrentUser;
import dev.oj.platform.security.JwtService;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

abstract class PhongThiHttpIT extends HttpIT {

    static final String BAI_NOP = "/api/v1/submissions";
    static final String MA = "int main(){}";
    static final Duration MOT_GIO = Duration.ofHours(1);
    private static final String SECRET = "x".repeat(32);

    @Autowired ApplicationContext ctx;
    @Autowired ContestRepository contests;
    @Autowired StandingsUpdater updater;

    final Instant bayGio = Instant.now();
    DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    long dangThi(String theThuc, Instant dongBang, List<Long> thiSinh) {
        long id = du.kyThi(theThuc, bayGio.minus(MOT_GIO), bayGio.plus(MOT_GIO), dongBang, true);
        thiSinh.forEach(u -> contests.dangKy(id, u, bayGio));
        return id;
    }

    static String the(long userId, JwtService ky) {
        return "Bearer " + ky.phat(new CurrentUser(userId, "thi-sinh-" + userId, Role.USER));
    }

    ResponseEntity<Map<String, Object>> nop(String token, long de, String ngonNgu, String ma) {
        return goi(http.post().uri(BAI_NOP).header("Authorization", token)
                .body(Map.of("problemId", de, "languageCode", ngonNgu, "source", ma)));
    }

    long nopDuoc(String token, String ma) {
        var res = nop(token, PROBLEM_ID, "cpp20", ma);
        assertThat(res.getStatusCode()).as("%s", res.getBody()).isEqualTo(HttpStatus.ACCEPTED);
        return ((Number) res.getBody().get("submissionId")).longValue();
    }

    ResponseEntity<Map<String, Object>> xem(String duong, String token) {
        return goi(http.get().uri(duong).header("Authorization", token));
    }

    JudgeJobDto mayChamNhan() {
        return http.post().uri(JudgeEndpoints.CLAIM).header(JudgeEndpoints.SECRET_HEADER, SECRET)
                .body(ClaimRequestDto.single("mac-m1max-host", "arm64")).retrieve().body(JudgeJobDto.class);
    }

    void cham(JudgeJobDto job, Verdict verdict, int diem) {
        http.post().uri(JudgeEndpoints.RESULT).header(JudgeEndpoints.SECRET_HEADER, SECRET)
                .body(new JudgeResultDto(job.submissionId(), job.attempt(), verdict, diem, 100,
                        verdict == Verdict.AC ? null : 1, 1, 23, 8192, null, null, "mac-m1max-host",
                        new BigDecimal("1.000"), Instant.now(), List.of()))
                .retrieve().toBodilessEntity();
    }

    List<Long> kyThiCuaCacBai() {
        return jdbc.sql("SELECT coalesce(contest_id, 0) FROM submissions ORDER BY id").query(Long.class).list();
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> dongCuaToi(long contestId, String token) {
        return (Map<String, Object>) xem("/api/v1/contests/" + contestId + "/standings", token)
                .getBody().get("cuaToi");
    }
}
