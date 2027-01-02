package dev.oj.platform.web;

import dev.oj.platform.config.AppProperties;
import dev.oj.platform.metrics.OjMetrics;
import dev.oj.platform.security.CurrentUserProvider;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.filter.ServerHttpObservationFilter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

@Component
public class SseStreams {

    private static final Logger log = LoggerFactory.getLogger(SseStreams.class);

    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "oj-sse-heartbeat");
                thread.setDaemon(true);
                return thread;
            });

    private final Map<Long, Set<SseEmitter>> dangMo = new ConcurrentHashMap<>();
    private final CurrentUserProvider currentUser;
    private final AppProperties.Sse sse;

    public SseStreams(CurrentUserProvider currentUser, AppProperties properties) {
        this.currentUser = currentUser;
        this.sse = properties.sse();
    }

    public SseEmitter mo(Function<SseEmitter, AutoCloseable> dangKy) {
        long userId = currentUser.current().id();
        SseEmitter emitter = new SseEmitter(sse.timeout().toMillis());
        giuCho(userId, emitter);
        AutoCloseable nguon = null;
        try {
            nguon = dangKy.apply(emitter);
        } finally {
            if (nguon == null) {
                nhaCho(userId, emitter);
            }
        }
        if (nguon == null) {
            emitter.complete();
        } else {
            theoDoi(userId, emitter, nguon);
        }
        return emitter;
    }

    private void theoDoi(long userId, SseEmitter emitter, AutoCloseable nguon) {
        doRieng();
        var nhip = new AtomicReference<ScheduledFuture<?>>();
        Runnable donDep = () -> {
            nhaCho(userId, emitter);
            dongIm(nguon);
            nhip.get().cancel(false);
        };
        long nhipMs = sse.heartbeat().toMillis();
        // Người xem ngừng đọc thì lượt ghi cho họ đứng tới cả phút. Gửi ngay trên luồng lập lịch chung thì nhịp của
        // mọi người khác đứng theo, và trang của họ coi là đã đứt.
        nhip.set(scheduler.scheduleAtFixedRate(() -> Thread.startVirtualThread(() -> {
            if (!SseEmitters.ping(emitter)) {
                donDep.run();
            }
        }), nhipMs, nhipMs, TimeUnit.MILLISECONDS));
        emitter.onCompletion(donDep);
        emitter.onTimeout(() -> {
            donDep.run();
            emitter.complete();
        });
        emitter.onError(e -> donDep.run());
    }

    /** Spring đo request này tới lúc luồng đóng, nên phải tách khỏi số đo độ trễ API ({@code http.server.requests}). */
    private static void doRieng() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes yeuCau) {
            ServerHttpObservationFilter.findObservationContext(yeuCau.getRequest())
                    .ifPresent(soDo -> soDo.setName(OjMetrics.SSE_OPEN));
        }
    }

    private void giuCho(long userId, SseEmitter emitter) {
        dangMo.compute(userId, (id, dangCo) -> {
            Set<SseEmitter> cua = dangCo == null ? new HashSet<>() : dangCo;
            if (cua.size() >= sse.maxPerUser()) {
                throw new TooManyStreamsException(sse.maxPerUser());
            }
            cua.add(emitter);
            return cua;
        });
    }

    private void nhaCho(long userId, SseEmitter emitter) {
        dangMo.computeIfPresent(userId, (id, cua) -> {
            cua.remove(emitter);
            return cua.isEmpty() ? null : cua;
        });
    }

    public static void dongIm(AutoCloseable nguon) {
        try {
            nguon.close();
        } catch (Exception e) {
            log.warn("Không dọn được tài nguyên của một luồng SSE: {}", e.toString());
        }
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }
}
