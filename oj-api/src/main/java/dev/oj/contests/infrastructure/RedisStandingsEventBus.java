package dev.oj.contests.infrastructure;

import dev.oj.contests.application.StandingsEventBus;
import dev.oj.platform.web.NgheRedis;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisStandingsEventBus implements StandingsEventBus {

    private static final Logger log = LoggerFactory.getLogger(RedisStandingsEventBus.class);

    private static final String KHONG_DAY_DUOC =
            "Không đẩy được sự kiện bảng xếp hạng cho contest {}: {}. Trang sẽ tự cập nhật ở nhịp polling kế tiếp.";

    private static final String KENH = "oj:standings-changed:";

    private final StringRedisTemplate redis;
    private final NgheRedis ngheRedis;

    public RedisStandingsEventBus(StringRedisTemplate redis, NgheRedis ngheRedis) {
        this.redis = redis;
        this.ngheRedis = ngheRedis;
    }

    @Override
    public void bangDaDoi(long contestId) {
        try {
            redis.opsForValue().increment(StandingsKeys.phienBan(contestId));
            redis.delete(StandingsKeys.zset(contestId, false));
            redis.delete(StandingsKeys.zset(contestId, true));
            redis.convertAndSend(kenh(contestId), String.valueOf(contestId));
        } catch (RuntimeException e) {
            log.warn(KHONG_DAY_DUOC, contestId, e.toString());
        }
    }

    @Override
    public AutoCloseable subscribe(long contestId, Runnable khiDoi) {
        return ngheRedis.nghe(kenh(contestId), (message, pattern) -> {
            try {
                khiDoi.run();
            } catch (RuntimeException e) {
                log.warn("Bỏ qua một sự kiện bảng xếp hạng không xử lý được: {}", e.toString());
            }
        });
    }

    private static String kenh(long contestId) {
        return KENH + contestId;
    }
}
