package dev.oj.judging.infrastructure;

import dev.oj.contract.HostBenchmarkDto;
import dev.oj.judging.application.port.JudgeHostRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

@Repository
public class JdbcJudgeHostRepository implements JudgeHostRepository {

    private static final String UPDATE_FACTOR = """
            UPDATE judge_hosts
               SET host_factor = :hostFactor
             WHERE name = :hostName
            RETURNING id
            """;

    private static final String MARK_SEEN = """
            UPDATE judge_hosts
               SET last_seen_at = :luc
             WHERE name = :hostName
            """;

    private static final String INSERT_BENCHMARK = """
            INSERT INTO host_benchmarks (host_id, measured_at, host_factor, drift_pct, note)
            VALUES (:hostId, :measuredAt, :hostFactor, :driftPct, :note)
            """;

    private final JdbcClient jdbc;

    public JdbcJudgeHostRepository(@Qualifier("judgeJdbcClient") JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean recordBenchmark(HostBenchmarkDto benchmark) {
        OffsetDateTime measuredAt =
                OffsetDateTime.ofInstant(benchmark.measuredAt(), ZoneOffset.UTC);

        Optional<Integer> hostId = jdbc.sql(UPDATE_FACTOR)
                .param("hostFactor", benchmark.hostFactor())
                .param("hostName", benchmark.hostName())
                .query(Integer.class)
                .optional();

        if (hostId.isEmpty()) {
            return false;
        }

        jdbc.sql(INSERT_BENCHMARK)
                .param("hostId", hostId.get())
                .param("measuredAt", measuredAt)
                .param("hostFactor", benchmark.hostFactor())
                .param("driftPct", benchmark.driftPct())
                .param("note", benchmark.note())
                .update();
        return true;
    }

    @Override
    public void markSeen(String hostName, Instant luc) {
        jdbc.sql(MARK_SEEN)
                .param("luc", OffsetDateTime.ofInstant(luc, ZoneOffset.UTC))
                .param("hostName", hostName)
                .update();
    }
}
