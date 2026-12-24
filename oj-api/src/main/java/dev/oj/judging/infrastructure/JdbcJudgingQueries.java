package dev.oj.judging.infrastructure;

import dev.oj.judging.application.published.JudgingQueries;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

@Repository
public class JdbcJudgingQueries implements JudgingQueries {

    private static final String TRONG_CONTEST = """
            SELECT id, user_id, problem_id, verdict, COALESCE(score, 0) AS score,
                   COALESCE(max_score, 0) AS max_score, created_at
              FROM submissions
             WHERE contest_id = :contestId
               AND verdict IS NOT NULL
               AND hidden_at IS NULL
               AND id > :sau
             ORDER BY id
             LIMIT :gioiHan
            """;

    private static final String TRONG_CONTEST_LIEN_MACH = """
            WITH lo AS (
                SELECT id, user_id, problem_id, verdict, score, max_score, created_at, status
                  FROM submissions
                 WHERE contest_id = :contestId
                   AND (hidden_at IS NULL OR status <> 'DONE')
                   AND id > :sau
                 ORDER BY id
                 LIMIT :gioiHan
            )
            SELECT id, user_id, problem_id, verdict, COALESCE(score, 0) AS score,
                   COALESCE(max_score, 0) AS max_score, created_at
              FROM lo
             WHERE status = 'DONE'
               AND id < ALL (SELECT id FROM lo WHERE status <> 'DONE')
             ORDER BY id
            """;

    private static final String BAI_KE_TIEP_DA_CHAM_TRUOC = """
            SELECT COALESCE((SELECT status = 'DONE' AND judged_at < :luc
                               FROM submissions
                              WHERE contest_id = :contestId
                                AND (hidden_at IS NULL OR status <> 'DONE')
                                AND id > :sau
                              ORDER BY id
                              LIMIT 1), false)
            """;

    private static final String CUA_DE = """
            SELECT id, user_id, problem_id, verdict, COALESCE(score, 0) AS score,
                   COALESCE(max_score, 0) AS max_score, created_at
              FROM submissions
             WHERE problem_id = :problemId
               AND contest_id = :contestId
               AND status = 'DONE'
               AND hidden_at IS NULL
               AND id > :sau
             ORDER BY id
             LIMIT :gioiHan
            """;

    private static final String CUA_NGUOI = """
            SELECT id, user_id, problem_id, verdict, COALESCE(score, 0) AS score,
                   COALESCE(max_score, 0) AS max_score, created_at
              FROM submissions
             WHERE user_id = :userId
               AND contest_id = :contestId
               AND verdict IS NOT NULL
               AND hidden_at IS NULL
               AND id > :sau
             ORDER BY id
             LIMIT :gioiHan
            """;

    private static final String KY_THI_CUA_BAI = """
            SELECT contest_id, user_id FROM submissions
             WHERE id = :submissionId AND contest_id IS NOT NULL
            """;

    private static final String CON_BAI_CHO_CHAM = """
            SELECT EXISTS (SELECT 1
                             FROM judge_queue q
                             JOIN submissions s ON s.id = q.submission_id
                            WHERE s.contest_id = :contestId)
            """;

    private static final String CON_BAI_LECH_BO_TEST = """
            SELECT EXISTS (SELECT 1
                             FROM submissions s
                             JOIN problems    p ON p.id = s.problem_id
                            WHERE s.problem_id = :problemId
                              AND s.contest_id = :contestId
                              AND s.testdata_version IS DISTINCT FROM p.current_testdata_version)
            """;

    private static final RowMapper<ScoredSubmission> MAPPER = (rs, i) -> new ScoredSubmission(
            rs.getLong("id"),
            rs.getLong("user_id"),
            rs.getLong("problem_id"),
            rs.getString("verdict"),
            rs.getInt("score"),
            rs.getInt("max_score"),
            rs.getObject("created_at", OffsetDateTime.class).toInstant());

    private final JdbcClient jdbc;

    public JdbcJudgingQueries(@Qualifier("appJdbcClient") JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ScoredSubmission> baiDaChamTrongContest(long contestId, long sauSubmissionId,
                                                       int gioiHan) {
        return jdbc.sql(TRONG_CONTEST)
                .param("contestId", contestId)
                .param("sau", sauSubmissionId)
                .param("gioiHan", gioiHan)
                .query(MAPPER)
                .list();
    }

    @Override
    public List<ScoredSubmission> baiDaChamLienMach(long contestId, long sauSubmissionId,
                                                    int gioiHan) {
        return jdbc.sql(TRONG_CONTEST_LIEN_MACH)
                .param("contestId", contestId)
                .param("sau", sauSubmissionId)
                .param("gioiHan", gioiHan)
                .query(MAPPER)
                .list();
    }

    @Override
    public boolean conBaiChoChamTrongContest(long contestId) {
        return Boolean.TRUE.equals(jdbc.sql(CON_BAI_CHO_CHAM)
                .param("contestId", contestId)
                .query(Boolean.class)
                .single());
    }

    @Override
    public boolean conBaiLechBoTest(long contestId, long problemId) {
        return jdbc.sql(CON_BAI_LECH_BO_TEST)
                .param("problemId", problemId)
                .param("contestId", contestId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public boolean baiKeTiepDaChamTruoc(long contestId, long sauSubmissionId, Instant luc) {
        return jdbc.sql(BAI_KE_TIEP_DA_CHAM_TRUOC)
                .param("contestId", contestId)
                .param("sau", sauSubmissionId)
                .param("luc", OffsetDateTime.ofInstant(luc, ZoneOffset.UTC))
                .query(Boolean.class)
                .single();
    }

    @Override
    public List<ScoredSubmission> baiDaChamCuaNguoi(long contestId, long userId,
                                                    long sauSubmissionId, int gioiHan) {
        return jdbc.sql(CUA_NGUOI)
                .param("userId", userId)
                .param("contestId", contestId)
                .param("sau", sauSubmissionId)
                .param("gioiHan", gioiHan)
                .query(MAPPER)
                .list();
    }

    @Override
    public Optional<BaiTrongKyThi> kyThiCuaBai(long submissionId) {
        return jdbc.sql(KY_THI_CUA_BAI)
                .param("submissionId", submissionId)
                .query((rs, i) -> new BaiTrongKyThi(rs.getLong("contest_id"), rs.getLong("user_id")))
                .optional();
    }

    @Override
    public List<ScoredSubmission> baiDaChamCuaDe(long contestId, long problemId,
                                                 long sauSubmissionId, int gioiHan) {
        return jdbc.sql(CUA_DE)
                .param("problemId", problemId)
                .param("contestId", contestId)
                .param("sau", sauSubmissionId)
                .param("gioiHan", gioiHan)
                .query(MAPPER)
                .list();
    }
}
