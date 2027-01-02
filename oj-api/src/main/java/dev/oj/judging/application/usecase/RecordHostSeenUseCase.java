package dev.oj.judging.application.usecase;

import dev.oj.judging.application.port.JudgeHostRepository;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.security.InternalAccess;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Máy chấm còn xin việc là còn sống. Ghi thưa và đứng ngoài giao dịch nhận việc: mỗi máy xin việc hơn
 * chục lần mỗi giây, và ghi hỏng thì chỉ trang trạng thái sai, không được làm hỏng lượt nhận việc.
 */
@InternalAccess("worker, qua POST /internal/judge/claim — InternalSecretFilter đứng trước.")
@Service
public class RecordHostSeenUseCase {

    private static final Logger log = LoggerFactory.getLogger(RecordHostSeenUseCase.class);

    private final JudgeHostRepository hosts;
    private final Clock clock;
    private final Duration nhip;

    private final Map<String, Instant> lanGhiCuoi = new ConcurrentHashMap<>();

    public RecordHostSeenUseCase(JudgeHostRepository hosts, Clock clock, AppProperties properties) {
        this.hosts = hosts;
        this.clock = clock;
        this.nhip = properties.judge().hostSeenInterval();
    }

    public void record(String hostName) {
        Instant bayGio = clock.instant();
        Instant truoc = lanGhiCuoi.get(hostName);
        if (truoc != null && bayGio.isBefore(truoc.plus(nhip))) {
            return;
        }
        lanGhiCuoi.put(hostName, bayGio);
        try {
            hosts.markSeen(hostName, bayGio);
        } catch (RuntimeException e) {
            log.warn("Không ghi được lần xin việc của máy chấm '{}': {}", hostName, e.toString());
        }
    }
}
