package dev.oj.contests.infrastructure;

import dev.oj.platform.config.AppProperties;
import dev.oj.platform.metrics.OjMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

@Component
public class StandingsDriftSampler {

    private static final Logger log = LoggerFactory.getLogger(StandingsDriftSampler.class);

    private static final String KY_THI_DANG_LECH = """
            SELECT c.slug, d.rows_mismatched
              FROM contests c
              JOIN LATERAL (SELECT rows_mismatched
                              FROM standings_drift_checks
                             WHERE contest_id = c.id
                             ORDER BY checked_at DESC
                             LIMIT 1) d ON d.rows_mismatched > 0
             WHERE c.ends_at > :ketThucSau
             ORDER BY c.id DESC
             LIMIT :gioiHan
            """;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final AppProperties properties;
    private final MultiGauge soDongLech;

    public StandingsDriftSampler(@Qualifier("appJdbcClient") JdbcClient jdbc, Clock clock,
                                 AppProperties properties, MeterRegistry registry) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.properties = properties;
        this.soDongLech = MultiGauge.builder(OjMetrics.STANDINGS_DRIFT)
                .description("P8 — số dòng lệch ở lần đối soát gần nhất của từng kỳ thi đang lệch")
                .register(registry);
    }

    @Scheduled(fixedDelayString = "${oj.judge.metrics-interval}")
    public void layMau() {
        try {
            Instant ketThucSau = clock.instant().minus(properties.contest().driftCheckWindow());
            List<MultiGauge.Row<?>> cacKyThi = jdbc.sql(KY_THI_DANG_LECH)
                    .param("ketThucSau", OffsetDateTime.ofInstant(ketThucSau, ZoneOffset.UTC))
                    .param("gioiHan", properties.page().maxSize())
                    .<MultiGauge.Row<?>>query((rs, i) -> MultiGauge.Row.of(
                            Tags.of(OjMetrics.TAG_CONTEST, rs.getString("slug")),
                            rs.getInt("rows_mismatched")))
                    .list();
            soDongLech.register(cacKyThi, true);
        } catch (RuntimeException e) {
            log.warn("Không đọc được số dòng lệch của bảng xếp hạng: {}", e.toString());
        }
    }
}
