package dev.oj.it;

import dev.oj.contests.application.FreezeStandingsScheduler;
import dev.oj.contests.application.StandingsEventBus;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.ContestAuthoringRepository;
import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsLock;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.infrastructure.StandingsDriftSampler;
import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.judging.application.usecase.ClaimJudgeJobUseCase;
import dev.oj.judging.application.usecase.HideSubmissionUseCase;
import dev.oj.judging.application.usecase.RecordJudgeResultUseCase;
import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.ContestProperties;
import dev.oj.platform.ops.OpsDashboardController;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class DuLieuBang {

    private static final String NGUON = "a".repeat(64);

    private final ApplicationContext ctx;
    private final JdbcClient jdbc;
    private final ContestRepository contests;
    private int soThuTu;

    DuLieuBang(ApplicationContext ctx) {
        this.ctx = ctx;
        this.jdbc = ctx.getBean("appJdbcClient", JdbcClient.class);
        this.contests = ctx.getBean(ContestRepository.class);
        jdbc.sql("""
                INSERT INTO source_blobs (sha256, content, byte_size)
                VALUES (:sha, 'int main(){}', 12) ON CONFLICT DO NOTHING
                """).param("sha", NGUON).update();
    }

    long kyThi(String theThuc, Instant batDau, Instant ketThuc, Instant dongBang,
               boolean tuCongBo) {
        long id = contests.tao(new ContestRepository.ContestMoi("bang-" + System.nanoTime(),
                "Thi thử", theThuc, batDau, ketThuc, dongBang, 20, true, tuCongBo,
                PostgresIT.ADMIN_ID));
        gan(id, PostgresIT.PROBLEM_ID, "A", 100);
        return id;
    }

    Contest doc(long contestId) {
        return contests.timTheoId(contestId).orElseThrow();
    }

    void gan(long contestId, long problemId, String nhan, int points) {
        ctx.getBean(ContestAuthoringRepository.class)
                .themDe(contestId, problemId, nhan, points, PostgresIT.ADMIN_ID, true);
    }

    long de(String code) {
        return jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms,
                                      memory_limit_kb, output_limit_kb, checker_type,
                                      scoring_mode, feedback_level, status, owner_id,
                                      published_at, current_testdata_version)
                VALUES (:code, 'Đề thêm', 'x', :hash, 1000, 262144, 65536, 'token',
                        'ALL_OR_NOTHING', 'TEST_INDEX', 'PUBLISHED', :owner, now(), 1)
                RETURNING id
                """).param("code", code).param("hash", "c".repeat(64))
                .param("owner", PostgresIT.SETTER_ID).query(Long.class).single();
    }

    long nguoi(String handle) {
        return jdbc.sql("""
                INSERT INTO users (handle, email, display_name) VALUES (:h, :email, :h)
                RETURNING id
                """).param("h", handle).param("email", handle + "@oj.test")
                .query(Long.class).single();
    }

    List<Long> nhieuNguoi(int soNguoi) {
        List<Long> cac = new ArrayList<>();
        for (int i = 0; i < soNguoi; i++) {
            cac.add(nguoi("thi-sinh-" + ++soThuTu));
        }
        return cac;
    }

    long nop(Long contestId, long userId, long problemId, String verdict, int diem, Instant luc) {
        return jdbc.sql("""
                INSERT INTO submissions (user_id, problem_id, contest_id, language_id,
                                         source_sha256, source_bytes, testdata_version, status,
                                         attempt, verdict, score, max_score, created_at, judged_at)
                VALUES (:u, :p, :c, 1, :sha, 12, 1, 'DONE', 1, :v, :diem, 100, :luc, :luc)
                RETURNING id
                """).param("u", userId).param("p", problemId).param("c", contestId)
                .param("sha", NGUON).param("v", verdict).param("diem", diem)
                .param("luc", gio(luc)).query(Long.class).single();
    }

    long nopCho(long contestId, long userId, long problemId, Instant luc) {
        return jdbc.sql("""
                WITH bai AS (
                    INSERT INTO submissions (user_id, problem_id, contest_id, language_id,
                                             source_sha256, source_bytes, testdata_version,
                                             created_at)
                    VALUES (:u, :p, :c, 1, :sha, 12, 1, :luc)
                    RETURNING id)
                INSERT INTO judge_queue (submission_id) SELECT id FROM bai RETURNING submission_id
                """).param("u", userId).param("p", problemId).param("c", contestId)
                .param("sha", NGUON).param("luc", gio(luc)).query(Long.class).single();
    }

    void cham(long submissionId, String verdict, int diem) {
        jdbc.sql("""
                WITH roi_hang_doi AS (DELETE FROM judge_queue WHERE submission_id = :s)
                UPDATE submissions SET status = 'DONE', verdict = :v, score = :diem,
                                       max_score = 100, attempt = 1, judged_at = now()
                 WHERE id = :s
                """).param("s", submissionId).param("v", verdict).param("diem", diem).update();
    }

    void chamHet(Verdict verdict) {
        int diem = verdict == Verdict.AC ? 100 : 0;
        Optional<JudgeJobDto> job;
        while ((job = ctx.getBean(ClaimJudgeJobUseCase.class)
                .claim(ClaimRequestDto.single("mac-m1max-host", "arm64"))).isPresent()) {
            ctx.getBean(RecordJudgeResultUseCase.class).record(new JudgeResultDto(
                    job.get().submissionId(), job.get().attempt(), verdict, diem, 100,
                    diem == 0 ? 1 : null, 1, 23, 8192, null, null, "mac-m1max-host",
                    BigDecimal.ONE, Instant.now(), List.of()));
        }
    }

    boolean daChot(long contestId) {
        return jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", contestId).query(Boolean.class).single();
    }

    Map<String, Object> bangDieuKhien() {
        ctx.getBean(StandingsDriftSampler.class).layMau();
        try (var admin = GiaLapDanhTinh.dongVai(PostgresIT.ADMIN_ID, "admin", Role.ADMIN)) {
            return ctx.getBean(OpsDashboardController.class).doc();
        }
    }

    void trongMotGiaoDich(Runnable viec) {
        new TransactionTemplate(giaoDich()).executeWithoutResult(status -> viec.run());
    }

    void anHien(long submissionId, boolean an) {
        try (var admin = GiaLapDanhTinh.dongVai(PostgresIT.ADMIN_ID, "admin", Role.ADMIN)) {
            ctx.getBean(HideSubmissionUseCase.class).dat(submissionId, an);
        }
    }

    StandingsUpdater updater(int coLo, Instant luc, StandingsEventBus bus) {
        return updater(coLo, luc, bus, giaoDich());
    }

    StandingsUpdater updater(int coLo, Instant luc, StandingsEventBus bus,
                             PlatformTransactionManager tx) {
        return updater(coLo, dongHo(luc), bus, tx);
    }

    StandingsUpdater updater(int coLo, Clock dongHo, StandingsEventBus bus,
                             PlatformTransactionManager tx) {
        return new StandingsUpdater(contests, ctx.getBean(StandingsRepository.class),
                ctx.getBean(StandingsLock.class), ctx.getBean(JudgingQueries.class), bus,
                ctx.getBean(AuditLog.class), voiCoLo(coLo), dongHo, tx);
    }

    FreezeStandingsScheduler nhipDongBang(int coLo, Instant luc) {
        return new FreezeStandingsScheduler(contests, ctx.getBean(StandingsRepository.class),
                ctx.getBean(StandingsLock.class), ctx.getBean(JudgingQueries.class),
                ctx.getBean(StandingsEventBus.class), voiCoLo(coLo), dongHo(luc), giaoDich());
    }

    AppProperties voiCoLo(int coLo) {
        AppProperties a = ctx.getBean(AppProperties.class);
        ContestProperties c = a.contest();
        return new AppProperties(a.submission(), a.judge(), a.page(), a.internal(), a.sse(),
                a.securityHeaders(), a.auth(), a.jobs(),
                new ContestProperties(c.standingsInterval(), coLo, c.standingsGrace(),
                        c.topSize(), c.driftCheckInterval(), c.driftCheckWindow(),
                        c.penaltyMinutesMax(), c.neighborhoodSize(), c.maxDuration()),
                a.apiRateLimit(), a.ai());
    }

    void napCache(long contestId) {
        DiemHenSql.cho(() -> {
            ctx.getBean(StandingsReader.class).top(contestId, 50, false);
            return ctx.getBean(StringRedisTemplate.class)
                    .hasKey("oj:standings:" + contestId + ":live");
        });
    }

    boolean coLuotChoKhoa() {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM pg_locks WHERE locktype = 'advisory' AND NOT granted)
                """).query(Boolean.class).single();
    }

    PlatformTransactionManager giaoDich() {
        return ctx.getBean("appTransactionManager", PlatformTransactionManager.class);
    }

    static OffsetDateTime gio(Instant luc) {
        return OffsetDateTime.ofInstant(luc, ZoneOffset.UTC);
    }

    private static Clock dongHo(Instant luc) {
        return Clock.fixed(luc, ZoneOffset.UTC);
    }

    static class BusGhiLai implements StandingsEventBus {

        final List<Long> daBao = new ArrayList<>();
        boolean baoTrongGiaoDich;

        @Override
        public void bangDaDoi(long contestId) {
            daBao.add(contestId);
            baoTrongGiaoDich |= TransactionSynchronizationManager.isActualTransactionActive();
        }

        @Override
        public AutoCloseable subscribe(long contestId, Runnable khiDoi) {
            return () -> { };
        }
    }
}
